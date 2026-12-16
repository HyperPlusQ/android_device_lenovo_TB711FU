package com.lenovo.dolbysettings;

import android.media.audiofx.AudioEffect;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Dolby DAP（Dolby Atmos Processing）音频效果控制客户端。
 *
 * <p>本设备（Legion Y900 / TB711FU，stock MTK 音频 HAL + stock vendor 杜比库）的杜比效果由
 * vendor 的 {@code libswdapaidl.so} 实现，作为 AudioFlinger 全局效果（session 0）挂在
 * primary / deep_buffer 输出线程上；本类通过隐藏 API
 * {@link AudioEffect#AudioEffect(UUID, UUID, int, int)} 以 type/uuid 直接创建它，并用
 * {@code setParameter/getParameter} 走 DAP 控制协议读写参数。全部编码与语义已在 T4 真机
 * 逐一验证（见 dev-notes/audit-dolby.md）：
 *
 * <ul>
 *   <li>标量参数：get = {@code getParameter(param + 5, buf12)}（buf 前 4 字节 LE(param)，返回值取 i32(buf,0)）；
 *       set = {@code setParameter(5, LE[param, 1, value])}。param：dsOn=0x00000000，profile=0x0A000000，
 *       numProfiles=0x03000000，numIeq=0x04000000。</li>
 *   <li>DAP 参数：get = {@code getParameter((param<<16)+(profile<<8)+0x01000005, buf)}，
 *       set = {@code setParameter(5, LE[0x01000000, N+1, profile, param, values...])}；
 *       （带端口版本：key 低字节 0x02000005、set 头 0x02000000 且插入 port）。</li>
 *   <li>参数号见 {@link #PARAM_*}；GEQ 为 20 段（4 个连续频段一组，见 {@link DolbyState#expandGeq}）。</li>
 *   <li>调音（tuning）：{@code setParameter(4, LE[port] + UTF8(name))}（{@link #setTuning}）；
 *       per-port 参数（104/105/107/108）：key 低字节 0x02000005、set 头 0x02000000 且插入 port
 *       （{@link #getDap3} / {@link #setDap3}）。</li>
 * </ul>
 *
 * <p>需要 {@code android.permission.MODIFY_AUDIO_SETTINGS}（normal 权限；createEffect 对
 * AUDIO_SESSION_OUTPUT_MIX 的检查）与 {@code hasControl()} 为 true（本应用是唯一控制者）。
 * 非线程安全：由 {@link DolbyKeeper} 加锁调用。
 */
final class DolbyEffectClient {

    private static final String TAG = "DolbyEffect";

    /** DAP 效果在 audio_effects_config.xml 中声明的 UUID / type（vendor 实际导出的 type）。 */
    static final UUID DAP_UUID = UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa");
    static final UUID DAP_TYPE = UUID.fromString("fa81dbde-588b-11ed-9b6a-0242ac120002");

    /** 标量参数（DolbyAudioEffect.getBoolParam/getIntParam 的 param 字）。 */
    static final int PARAM_DS_ON = 0x00000000;
    static final int PARAM_PROFILE = 0x0A000000;
    static final int PARAM_NUM_PROFILES = 0x03000000;
    static final int PARAM_NUM_IEQ = 0x04000000;

    /** DAP 参数号（DsParams）。 */
    static final int PARAM_IEQ_PRESET = 104;   // 0=无 1=明亮 2=均衡 3=温和
    static final int PARAM_DE_ENABLE = 105;    // 对话增强开关 0/1
    static final int PARAM_IEQ_AMOUNT = 107;   // 智能均衡强度（默认 5，上限 16）
    static final int PARAM_DE_AMOUNT = 108;    // 对话增强强度（默认 5，上限 10）
    static final int PARAM_GEQ_GAINS = 110;    // 20 段 GEQ 增益（每组 4 段同一值）
    static final int GEQ_BAND_COUNT = 20;

    private static final int CMD_SET = 5;
    /** 选调音设备（DolbyAudioEffect.setSelectedTuningDevice）：setParameter(4, LE[port]+name)。 */
    private static final int CMD_TUNING = 4;

    private AudioEffect mEffect;
    private boolean mOpen;

    /** 创建（或复用）DAP 全局效果；成功且取得控制权返回 true。 */
    synchronized boolean open() {
        if (mOpen && mEffect != null && mEffect.hasControl()) {
            return true;
        }
        releaseLocked();
        try {
            // session 0 = AUDIO_SESSION_OUTPUT_MIX：全局效果，挂在音乐输出（deep_buffer/primary）线程
            AudioEffect effect = new AudioEffect(DAP_TYPE, DAP_UUID, -1, 0);
            if (!effect.hasControl()) {
                Log.w(TAG, "DAP effect created but not in control; releasing");
                try {
                    effect.release();
                } catch (Throwable ignored) {
                }
                return false;
            }
            mEffect = effect;
            mOpen = true;
            Log.i(TAG, "DAP effect opened (in control)");
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "DAP effect open failed", t);
            mEffect = null;
            mOpen = false;
            return false;
        }
    }

    synchronized void release() {
        releaseLocked();
    }

    private void releaseLocked() {
        if (mEffect != null) {
            try {
                mEffect.release();
            } catch (Throwable ignored) {
            }
        }
        mEffect = null;
        mOpen = false;
    }

    synchronized boolean isOpen() {
        return mOpen && mEffect != null;
    }

    synchronized boolean hasControl() {
        try {
            return mOpen && mEffect != null && mEffect.hasControl();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 打开/关闭整个效果（AudioFlinger 侧 enabled 状态）。 */
    synchronized void setEnabled(boolean enabled) {
        if (mEffect == null) {
            return;
        }
        try {
            mEffect.setEnabled(enabled);
        } catch (Throwable t) {
            Log.w(TAG, "setEnabled(" + enabled + ") failed", t);
        }
    }

    // ------------------------------------------------------------------ 标量参数

    /** 读标量参数；失败返回 {@link Integer#MIN_VALUE}。 */
    synchronized int getScalar(int param) {
        if (mEffect == null) {
            return Integer.MIN_VALUE;
        }
        try {
            byte[] buf = new byte[12];
            putInt(buf, 0, param);
            int r = mEffect.getParameter(param + 5, buf);
            if (r < 0) {
                Log.w(TAG, "getScalar(" + Integer.toHexString(param) + ") ret=" + r);
                return Integer.MIN_VALUE;
            }
            return getInt(buf, 0);
        } catch (Throwable t) {
            Log.w(TAG, "getScalar(" + Integer.toHexString(param) + ") failed", t);
            return Integer.MIN_VALUE;
        }
    }

    /** 写标量参数。 */
    synchronized boolean setScalar(int param, int value) {
        if (mEffect == null) {
            return false;
        }
        try {
            byte[] cmd = new byte[12];
            putInt(cmd, 0, param);
            putInt(cmd, 4, 1);
            putInt(cmd, 8, value);
            int r = mEffect.setParameter(CMD_SET, cmd);
            return r >= 0;
        } catch (Throwable t) {
            Log.w(TAG, "setScalar(" + Integer.toHexString(param) + "," + value + ") failed", t);
            return false;
        }
    }

    // ------------------------------------------------------------------ DAP 参数

    /** 读 DAP 参数（单值）；失败返回 {@link Integer#MIN_VALUE}。 */
    synchronized int getDap2(int profile, int param) {
        int[] v = getDap2Array(profile, param);
        return v == null || v.length == 0 ? Integer.MIN_VALUE : v[0];
    }

    /** 读 DAP 参数（GEQ 时为 20 个值）；失败返回 null。 */
    synchronized int[] getDap2Array(int profile, int param) {
        if (mEffect == null) {
            return null;
        }
        try {
            int len = param == PARAM_GEQ_GAINS ? GEQ_BAND_COUNT : 1;
            byte[] buf = new byte[(len + 2) * 4];
            int key = (param << 16) + ((profile & 0xFF) << 8) + 0x01000005;
            int r = mEffect.getParameter(key, buf);
            if (r < 0) {
                Log.w(TAG, "getDap2(" + profile + "," + param + ") ret=" + r);
                return null;
            }
            int[] out = new int[len];
            for (int i = 0; i < len; i++) {
                out[i] = getInt(buf, i * 4);
            }
            return out;
        } catch (Throwable t) {
            Log.w(TAG, "getDap2(" + profile + "," + param + ") failed", t);
            return null;
        }
    }

    /** 写 DAP 参数（单值）。 */
    synchronized boolean setDap2(int profile, int param, int value) {
        return setDap2(profile, param, new int[]{value});
    }

    /** 写 DAP 参数（GEQ 20 个值）。 */
    synchronized boolean setDap2(int profile, int param, int[] values) {
        if (mEffect == null || values == null || values.length == 0) {
            return false;
        }
        try {
            int n = values.length;
            byte[] cmd = new byte[(n + 4) * 4];
            putInt(cmd, 0, 0x01000000);
            putInt(cmd, 4, n + 1);
            putInt(cmd, 8, profile);
            putInt(cmd, 12, param);
            for (int i = 0; i < n; i++) {
                putInt(cmd, 16 + i * 4, values[i]);
            }
            int r = mEffect.setParameter(CMD_SET, cmd);
            return r >= 0;
        } catch (Throwable t) {
            Log.w(TAG, "setDap2(" + profile + "," + param + ") failed", t);
            return false;
        }
    }

    // ------------------------------------------------------------------ 调音 / 带端口参数

    /**
     * 选当前输出端口生效的调音设备（等价于隐藏 API DolbyAudioEffect.setSelectedTuningDevice）。
     *
     * <p>编码（T4 实测）：{@code setParameter(4, LE32(port) + UTF8(name))}。port 取
     * 0=internal_speaker、1=hdmi、2=miracast、3=headphone、4=bluetooth、5=usb；name 为
     * dax-default.xml 里该端口 endpoint 下的 device_id（如 default_internal_speaker、
     * speaker_game、default_headphone、headphone_game）。非法 port 抛 IllegalArgumentException；
     * 非法 name 返回 true 但 vendor 侧忽略并打错误日志（fire-and-forget，需读日志/读回确认）。
     * 该调用在 dsOn=0 时同样生效（实测）。
     */
    synchronized boolean setTuning(int port, String name) {
        if (mEffect == null || name == null) {
            return false;
        }
        try {
            byte[] nb = name.getBytes(StandardCharsets.UTF_8);
            byte[] cmd = new byte[4 + nb.length];
            putInt(cmd, 0, port);
            System.arraycopy(nb, 0, cmd, 4, nb.length);
            int r = mEffect.setParameter(CMD_TUNING, cmd);
            Log.i(TAG, "setTuning(port=" + port + ", name=" + name + ") ret=" + r);
            return r >= 0;
        } catch (Throwable t) {
            Log.w(TAG, "setTuning(port=" + port + ", name=" + name + ") failed", t);
            return false;
        }
    }

    /** 读带端口的 DAP 参数（单值）；失败返回 {@link Integer#MIN_VALUE}。 */
    synchronized int getDap3(int profile, int port, int param) {
        if (mEffect == null) {
            return Integer.MIN_VALUE;
        }
        try {
            byte[] buf = new byte[12];
            int key = (param << 16)
                    + (((profile & 0xFF) << 12) | ((port & 0xFF) << 8)) + 0x02000005;
            int r = mEffect.getParameter(key, buf);
            if (r < 0) {
                Log.w(TAG, "getDap3(" + profile + "," + port + "," + param + ") ret=" + r);
                return Integer.MIN_VALUE;
            }
            return getInt(buf, 0);
        } catch (Throwable t) {
            Log.w(TAG, "getDap3(" + profile + "," + port + "," + param + ") failed", t);
            return Integer.MIN_VALUE;
        }
    }

    /** 写带端口的 DAP 参数（单值；GEQ 不支持带端口，只走 {@link #setDap2}）。 */
    synchronized boolean setDap3(int profile, int port, int param, int value) {
        if (mEffect == null) {
            return false;
        }
        try {
            byte[] cmd = new byte[24];
            putInt(cmd, 0, 0x02000000);
            putInt(cmd, 4, 2);
            putInt(cmd, 8, profile);
            putInt(cmd, 12, port);
            putInt(cmd, 16, param);
            putInt(cmd, 20, value);
            int r = mEffect.setParameter(CMD_SET, cmd);
            return r >= 0;
        } catch (Throwable t) {
            Log.w(TAG, "setDap3(" + profile + "," + port + "," + param + ") failed", t);
            return false;
        }
    }

    // ------------------------------------------------------------------ 字节工具（小端）

    private static void putInt(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >> 8) & 0xFF);
        b[off + 2] = (byte) ((v >> 16) & 0xFF);
        b[off + 3] = (byte) ((v >> 24) & 0xFF);
    }

    private static int getInt(byte[] b, int off) {
        return (b[off] & 0xFF)
                | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }
}
