package com.lenovo.dolbysettings;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * DAP 效果持有者：进程内单例持有唯一的 {@link DolbyEffectClient}，并负责把
 * {@link DolbyState} 应用到效果。
 *
 * <p>DAP 效果的生命周期跟随创建它的进程（进程退出/audioserver 重启后需重新创建），所以由
 * 常驻的 DolbyApplication 进程持有：开机 Application.onCreate 调 {@link #restoreAsync}，
 * 设置界面每次 onResume 调 {@link #ensure}，切换选项时调 {@link #applyState}。
 * 不做成 system_server 服务：音效的控制权限模型（MODIFY_AUDIO_SETTINGS normal 权限 +
 * platform_app 可 bind audioserver）允许特权 app 直接控制，无需 frameworks/base 改动。
 *
 * <p>v4（task-26）新增：
 * <ul>
 *   <li><b>游戏调音（tuning）</b>：场景模式为「游戏」或检测到游戏类应用正在播放音频
 *       （{@link AudioManager#registerAudioPlaybackCallback} +
 *       {@link AudioManager#getActivePlaybackConfigurations}，按
 *       {@link ApplicationInfo#CATEGORY_GAME} 判断）时，tuning 切到 {@code speaker_game}（port0）
 *       与 {@code headphone_game}（port3）；离开游戏 / 关闭杜比 / 其它场景恢复
 *       {@code default_internal_speaker}（→speaker_landscape）与 {@code default_headphone}
 *       （→headphone）。tuning 只在「切换」时生效（真机日志 DsContext / DlbDatabaseProvider 验证），
 *       且不会重置 104/105/107/108/110；profile 8 只随场景模式「游戏」切换
 *       （{@link DolbyState#profileForMode}），不叠加、无需清理。</li>
 *   <li><b>扬声器 / 耳机分组</b>：自定义模式下 104/105/107/108 写两组——扬声器组 → port0；
 *       耳机/蓝牙/USB 组 → port3（DAP 自动联动 4/5）+ port1（联动 2，HDMI/Miracast）；
 *       GEQ（110）只有 generic 2 参数路径生效，两组共享。当前输出路由由 AudioManager 设备回调
 *       监听（影响界面「当前输出」与重新应用；应用时始终同时写两组，DAP 按当前输出端口取值）。</li>
 * </ul>
 */
final class DolbyKeeper {

    private static final String TAG = "DolbyKeeper";

    /** 镜像到 Settings.Secure 的键：供系统设置「提示音和振动 → 杜比音效」入口摘要显示。 */
    private static final String SECURE_KEY_ENABLED = "dolby_effect_enabled";
    private static final String SECURE_KEY_MODE = "dolby_effect_mode";

    // 输出端口编号（DolbyAudioEffect.setSelectedTuningDevice 的 port 参数）。
    static final int PORT_SPEAKER = 0;
    static final int PORT_HDMI = 1;
    static final int PORT_HEADPHONE = 3;

    /**
     * 调音名（dax-default.xml 的 device_id / tuning 名；真机已验证各端口合法名与映射）：
     * default_internal_speaker → speaker_landscape；default_headphone → headphone；
     * 游戏调音 speaker_game / headphone_game；default_hdmi / default_miracast 对 hdmi/miracast 端口
     * 合法但静默（映射 unknown）。tuning 不可读回（无 getter），只通过 vendor 日志确认。
     */
    static final String TUNING_SPEAKER_DEFAULT = "default_internal_speaker";
    static final String TUNING_SPEAKER_GAME = "speaker_game";
    static final String TUNING_HEADPHONE_DEFAULT = "default_headphone";
    static final String TUNING_HEADPHONE_GAME = "headphone_game";

    private static final DolbyEffectClient CLIENT = new DolbyEffectClient();
    private static final Object LOCK = new Object();

    /** 环境变化（输出路由 / 游戏音频活跃状态）监听，供设置页刷新「输出设备」与「当前输出」。 */
    interface EnvListener {
        void onEnvChanged();
    }

    private static final Object ENV_LOCK = new Object();
    private static final CopyOnWriteArrayList<EnvListener> sEnvListeners = new CopyOnWriteArrayList<>();
    private static volatile Context sApp;
    private static volatile int sRouteGroup = DolbyState.GROUP_SPEAKER;
    private static volatile boolean sGameAudio;
    private static boolean sEnvRegistered;
    private static boolean sGameProbeWarned;

    /** 外接/非扬声器输出类型：出现任一即视为「耳机」组（写 port3/4/5 与 port1/2）。 */
    private static final int[] EXTERNAL_OUTPUT_TYPES = {
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_HDMI_ARC,
            AudioDeviceInfo.TYPE_HDMI_EARC,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_AUX_LINE,
            AudioDeviceInfo.TYPE_DOCK,
            AudioDeviceInfo.TYPE_DOCK_ANALOG,
    };

    private DolbyKeeper() {
    }

    /** 当前客户端（可能未打开；用 {@link DolbyEffectClient#isOpen()} 判断）。 */
    static DolbyEffectClient client() {
        return CLIENT;
    }

    /** 当前输出路由组（{@link DolbyState#GROUP_SPEAKER} / {@link DolbyState#GROUP_HEADPHONE}）。 */
    static int routeGroup() {
        return sRouteGroup;
    }

    /** 是否检测到游戏类应用正在播放音频（自动游戏调音信号）。 */
    static boolean gameAudioActive() {
        return sGameAudio;
    }

    static String routeName() {
        return sRouteGroup == DolbyState.GROUP_HEADPHONE ? "headphone" : "speaker";
    }

    static void addEnvListener(EnvListener l) {
        sEnvListeners.addIfAbsent(l);
    }

    static void removeEnvListener(EnvListener l) {
        sEnvListeners.remove(l);
    }

    /**
     * 注册环境监听（AudioManager 输出设备回调 + 播放状态回调），并刷新当前路由/游戏音频状态。
     * 幂等；由 Application.onCreate 与 {@link #ensure} 调用。
     */
    static void registerEnv(Context context) {
        final Context app = context.getApplicationContext();
        sApp = app;
        final int route = detectRouteGroup(app);
        final boolean game = detectGameAudio(app);
        synchronized (ENV_LOCK) {
            sRouteGroup = route;
            sGameAudio = game;
            if (sEnvRegistered) {
                return;
            }
            sEnvRegistered = true;
            try {
                final AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    final Handler h = new Handler(Looper.getMainLooper());
                    am.registerAudioDeviceCallback(new AudioDeviceCallback() {
                        @Override
                        public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
                            refreshEnv();
                        }

                        @Override
                        public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
                            refreshEnv();
                        }
                    }, h);
                    am.registerAudioPlaybackCallback(new AudioManager.AudioPlaybackCallback() {
                        @Override
                        public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) {
                            refreshEnv();
                        }
                    }, h);
                }
            } catch (Throwable t) {
                Log.w(TAG, "registerEnv failed", t);
            }
        }
    }

    /** 设备/播放状态变化（主线程回调）：路由或游戏音频状态变化时重新应用并通知界面。 */
    private static void refreshEnv() {
        final Context app = sApp;
        if (app == null) {
            return;
        }
        final int route = detectRouteGroup(app);
        final boolean game = detectGameAudio(app);
        final boolean changed;
        synchronized (ENV_LOCK) {
            changed = route != sRouteGroup || game != sGameAudio;
            sRouteGroup = route;
            sGameAudio = game;
        }
        if (!changed) {
            return;
        }
        Log.i(TAG, "env: route=" + routeName() + " game=" + (game ? 1 : 0));
        ensure(app);
        for (EnvListener l : sEnvListeners) {
            try {
                l.onEnvChanged();
            } catch (Throwable ignored) {
            }
        }
    }

    /** 当前输出路由：有任一外接输出（耳机/蓝牙/USB/HDMI 等）→ 耳机组，否则扬声器组。 */
    private static int detectRouteGroup(Context app) {
        try {
            final AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) {
                return DolbyState.GROUP_SPEAKER;
            }
            final AudioDeviceInfo[] outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            if (outputs != null) {
                for (AudioDeviceInfo d : outputs) {
                    final int type = d.getType();
                    for (int ext : EXTERNAL_OUTPUT_TYPES) {
                        if (type == ext) {
                            return DolbyState.GROUP_HEADPHONE;
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "detectRouteGroup failed", t);
        }
        return DolbyState.GROUP_SPEAKER;
    }

    /**
     * 游戏音频检测：是否有 CATEGORY_GAME 的应用正在播放音频（AudioManager 活跃播放配置）。
     * 无游戏时返回 false；隐藏 API 不可用等异常时静默降级（仅场景模式「游戏」触发调音）。
     */
    private static boolean detectGameAudio(Context app) {
        try {
            final AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            final PackageManager pm = app.getPackageManager();
            if (am == null || pm == null) {
                return false;
            }
            final List<AudioPlaybackConfiguration> configs = am.getActivePlaybackConfigurations();
            if (configs == null) {
                return false;
            }
            for (AudioPlaybackConfiguration c : configs) {
                if (c == null
                        || c.getPlayerState() != AudioPlaybackConfiguration.PLAYER_STATE_STARTED) {
                    continue;
                }
                final int uid = c.getClientUid();
                if (uid < 0) {
                    continue;
                }
                final String[] pkgs = pm.getPackagesForUid(uid);
                if (pkgs == null) {
                    continue;
                }
                for (String pkg : pkgs) {
                    try {
                        final ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                        if (ai != null && ai.category == ApplicationInfo.CATEGORY_GAME) {
                            return true;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable t) {
            if (!sGameProbeWarned) {
                sGameProbeWarned = true;
                Log.w(TAG, "detectGameAudio unavailable: " + t);
            }
        }
        return false;
    }

    /**
     * 确保效果已打开并应用持久化设置；失败（如音频服务尚未就绪）返回 null，可稍后重试。
     */
    static DolbyEffectClient ensure(Context context) {
        Context app = context.getApplicationContext();
        registerEnv(app);
        synchronized (LOCK) {
            final DolbyState state = DolbyState.load(app);
            mirrorToSettings(app, state);
            if (!CLIENT.isOpen()) {
                if (!CLIENT.open()) {
                    return null;
                }
            }
            applyLocked(app, state);
            return CLIENT;
        }
    }

    /** 应用给定设置（若效果尚未打开会先尝试打开）；失败返回 false（设置仍已保存在 SharedPreferences）。 */
    static boolean applyState(Context context, DolbyState state) {
        Context app = context.getApplicationContext();
        registerEnv(app);
        mirrorToSettings(app, state);
        synchronized (LOCK) {
            if (!CLIENT.isOpen()) {
                if (!CLIENT.open()) {
                    return false;
                }
            }
            return applyLocked(app, state);
        }
    }

    /** 异步恢复（开机/重装/解锁后）：audioserver 可能尚未就绪，最多重试约 20 秒。 */
    static void restoreAsync(Context context) {
        final Context app = context.getApplicationContext();
        Thread t = new Thread(() -> {
            for (int i = 0; i < 20; i++) {
                if (ensure(app) != null) {
                    if (i > 0) {
                        Log.i(TAG, "DAP restored after " + i + " retries");
                    }
                    return;
                }
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
            }
            Log.w(TAG, "DAP restore failed: effect unavailable");
        }, "dolby-restore");
        t.setDaemon(true);
        t.start();
    }

    private static boolean applyLocked(Context app, DolbyState state) {
        if (!CLIENT.isOpen()) {
            return false;
        }
        try {
            // 游戏调音：场景模式「游戏」或检测到游戏音频（自动）。顺序：tuning → 参数 → profile → dsOn；
            // 真机验证 dsOn=0 时 tuning 切换同样生效、且不重置 104/105/107/108/110。
            final boolean game = state.enabled
                    && (state.mode == DolbyState.MODE_GAME || sGameAudio);
            CLIENT.setTuning(PORT_SPEAKER, game ? TUNING_SPEAKER_GAME : TUNING_SPEAKER_DEFAULT);
            CLIENT.setTuning(PORT_HEADPHONE, game ? TUNING_HEADPHONE_GAME : TUNING_HEADPHONE_DEFAULT);

            if (!state.enabled) {
                CLIENT.setScalar(DolbyEffectClient.PARAM_DS_ON, 0);
                CLIENT.setEnabled(false);
                Log.i(TAG, "applied: off");
                return true;
            }
            final int profile = DolbyState.profileForMode(state.mode);
            if (state.mode == DolbyState.MODE_CUSTOM) {
                // 自定义：profile 0 上写共享 GEQ + 扬声器/耳机两组各自的 104/105/107/108
                CLIENT.setDap2(DolbyState.PROFILE_DYNAMIC, DolbyEffectClient.PARAM_GEQ_GAINS,
                        DolbyState.expandGeq(state.geq));
                applyGroupLocked(DolbyState.PROFILE_DYNAMIC, state, DolbyState.GROUP_SPEAKER);
                applyGroupLocked(DolbyState.PROFILE_DYNAMIC, state, DolbyState.GROUP_HEADPHONE);
                CLIENT.setScalar(DolbyEffectClient.PARAM_PROFILE, DolbyState.PROFILE_DYNAMIC);
            } else {
                if (state.mode == DolbyState.MODE_DYNAMIC) {
                    // 自定义模式改写过 profile 0 的调音参数：回到「动态」时恢复 dax-default 默认值
                    resetDynamicDefaultsLocked();
                }
                CLIENT.setScalar(DolbyEffectClient.PARAM_PROFILE, profile);
            }
            CLIENT.setScalar(DolbyEffectClient.PARAM_DS_ON, 1);
            CLIENT.setEnabled(true);
            Log.i(TAG, "applied: on, mode=" + state.mode + " profile=" + profile
                    + " game=" + (game ? 1 : 0) + " route=" + routeName());
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "apply failed", t);
            return false;
        }
    }

    /** 把某个输出组的 104/105/107/108 写到对应端口；耳机组额外写 port1（HDMI/Miracast）。 */
    private static void applyGroupLocked(int profile, DolbyState state, int group) {
        final int groupPort = group == DolbyState.GROUP_SPEAKER ? PORT_SPEAKER : PORT_HEADPHONE;
        final int ieq = DolbyState.clamp(state.ieq[group], 0, DolbyState.IEQ_COUNT - 1);
        final int deLevel = DolbyState.clamp(state.deLevel[group], 0, DolbyState.DE_MAX);
        final int ieqAmount = Math.round(state.strength[group] * 16f / 100f);
        final int deEnable = deLevel > 0 ? 1 : 0;
        writePortGroupLocked(profile, groupPort, ieq, deEnable, ieqAmount, deLevel);
        if (group == DolbyState.GROUP_HEADPHONE) {
            // 真机验证：写 port3 联动 4/5（headphone/bluetooth/usb），写 port1 联动 2（hdmi/miracast）。
            writePortGroupLocked(profile, PORT_HDMI, ieq, deEnable, ieqAmount, deLevel);
        }
    }

    private static void writePortGroupLocked(int profile, int port, int ieq, int deEnable,
            int ieqAmount, int deLevel) {
        CLIENT.setDap3(profile, port, DolbyEffectClient.PARAM_IEQ_PRESET, ieq);
        CLIENT.setDap3(profile, port, DolbyEffectClient.PARAM_DE_ENABLE, deEnable);
        CLIENT.setDap3(profile, port, DolbyEffectClient.PARAM_IEQ_AMOUNT, ieqAmount);
        CLIENT.setDap3(profile, port, DolbyEffectClient.PARAM_DE_AMOUNT, deLevel);
    }

    /**
     * 恢复 profile 0（动态）默认：共享 GEQ 归零；三组端口（0 / 3→4/5 / 1→2）104=0、105=1、
     * 107=5、108=5（真机回读验证的 profile 0 dax-default 默认值）。
     */
    private static void resetDynamicDefaultsLocked() {
        CLIENT.setDap2(DolbyState.PROFILE_DYNAMIC, DolbyEffectClient.PARAM_GEQ_GAINS,
                new int[DolbyEffectClient.GEQ_BAND_COUNT]);
        writePortGroupLocked(DolbyState.PROFILE_DYNAMIC, PORT_SPEAKER, 0, 1, 5, 5);
        writePortGroupLocked(DolbyState.PROFILE_DYNAMIC, PORT_HEADPHONE, 0, 1, 5, 5);
        writePortGroupLocked(DolbyState.PROFILE_DYNAMIC, PORT_HDMI, 0, 1, 5, 5);
    }

    /** 把「开关 + 模式」写入 Settings.Secure，供 Settings 的入口摘要读取（失败不影响音效）。 */
    private static void mirrorToSettings(Context app, DolbyState state) {
        try {
            final ContentResolver resolver = app.getContentResolver();
            Settings.Secure.putInt(resolver, SECURE_KEY_ENABLED, state.enabled ? 1 : 0);
            Settings.Secure.putInt(resolver, SECURE_KEY_MODE, state.mode);
        } catch (Throwable t) {
            Log.w(TAG, "mirrorToSettings failed", t);
        }
    }

    /**
     * 调试用：把当前生效的 DAP 参数读回并打到 logcat（tag {@code DolbyKeeper}）。
     * 由设置页在 intent 带 {@code --ez dump true} 时调用（如
     * {@code adb shell am start -n com.lenovo.dolbysettings/.DolbySettingsActivity --ez dump true}）；
     * 仅读不写，不影响状态。
     *
     * <p>输出两行：第一行沿用 v3 格式（dsOn/profile/numIeq/generic 参数）；第二行是 v4 增补：
     * 期望的 tuning 名、游戏/路由状态、port0/port1/port3 的 104/105/107/108 读回。
     */
    static void dump() {
        final DolbyEffectClient c = CLIENT;
        if (!c.isOpen()) {
            Log.i(TAG, "dump: effect not open");
            return;
        }
        try {
            final int dsOn = c.getScalar(DolbyEffectClient.PARAM_DS_ON);
            final int profile = c.getScalar(DolbyEffectClient.PARAM_PROFILE);
            final int numProfiles = c.getScalar(DolbyEffectClient.PARAM_NUM_PROFILES);
            final int numIeq = c.getScalar(DolbyEffectClient.PARAM_NUM_IEQ);
            final int[] geq = c.getDap2Array(profile, DolbyEffectClient.PARAM_GEQ_GAINS);
            final int ieq = c.getDap2(profile, DolbyEffectClient.PARAM_IEQ_PRESET);
            final int de = c.getDap2(profile, DolbyEffectClient.PARAM_DE_ENABLE);
            final int ieqAmt = c.getDap2(profile, DolbyEffectClient.PARAM_IEQ_AMOUNT);
            final int deAmt = c.getDap2(profile, DolbyEffectClient.PARAM_DE_AMOUNT);
            Log.i(TAG, "dump: hasControl=" + c.hasControl() + " dsOn=" + dsOn
                    + " profile=" + profile + "/" + numProfiles + " numIeq=" + numIeq
                    + " ieqPreset=" + ieq + " deEnable=" + de
                    + " ieqAmount=" + ieqAmt + " deAmount=" + deAmt
                    + " geq=" + Arrays.toString(geq));
            final DolbyState st = sApp != null ? DolbyState.load(sApp) : null;
            final boolean game = st != null && st.enabled
                    && (st.mode == DolbyState.MODE_GAME || sGameAudio);
            Log.i(TAG, "dump: game=" + (game ? 1 : 0) + " gameAudio=" + (sGameAudio ? 1 : 0)
                    + " route=" + routeName()
                    + " tuning=p0:" + (game ? TUNING_SPEAKER_GAME : TUNING_SPEAKER_DEFAULT)
                    + ",p3:" + (game ? TUNING_HEADPHONE_GAME : TUNING_HEADPHONE_DEFAULT)
                    + " p0[" + portDump(c, profile, PORT_SPEAKER) + "]"
                    + " p1[" + portDump(c, profile, PORT_HDMI) + "]"
                    + " p3[" + portDump(c, profile, PORT_HEADPHONE) + "]");
        } catch (Throwable t) {
            Log.w(TAG, "dump failed", t);
        }
    }

    private static String portDump(DolbyEffectClient c, int profile, int port) {
        return "ieq=" + c.getDap3(profile, port, DolbyEffectClient.PARAM_IEQ_PRESET)
                + ",deEn=" + c.getDap3(profile, port, DolbyEffectClient.PARAM_DE_ENABLE)
                + ",ieqAmt=" + c.getDap3(profile, port, DolbyEffectClient.PARAM_IEQ_AMOUNT)
                + ",deAmt=" + c.getDap3(profile, port, DolbyEffectClient.PARAM_DE_AMOUNT);
    }
}
