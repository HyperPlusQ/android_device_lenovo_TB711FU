package com.lenovo.dolbysettings;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;

/**
 * 持久化的杜比设置（SharedPreferences "dolby_settings"）。
 *
 * <p>模式与 DAP profile 的映射（已按 dax-default.xml 与真机回读验证）：
 * 动态→0、电影→1、音乐→2、游戏→8；自定义→在 profile 0 上写入用户参数。
 *
 * <p>v4 起自定义参数按输出设备分组：{@link #GROUP_SPEAKER}（内置扬声器，DAP port 0）与
 * {@link #GROUP_HEADPHONE}（耳机/蓝牙/USB 及 HDMI/Miracast，DAP port 3/4/5 与 port 1/2）：
 * 智能均衡预设（104）、智能均衡强度（107）、对白增强开关/强度（105/108）各自独立保存；
 * 均衡器 GEQ（110）经真机验证不支持 per-port（port 版写入被忽略，只有 generic 2 参数路径
 * 生效）→ 两组共享，仍是 profile 0 的 GEQ。
 *
 * <p>「自定义」的 5 段 GEQ 每段写 4 个连续 DAP 频段（20 段：47Hz…19688Hz，见 {@link #expandGeq}），
 * 音效强度 0–100% 线性映射到 IEQ amount(107，上限 16)；对白增强 deLevel 0..10 直接映射到
 * DE amount(108)，deLevel=0 时同时把 DE enable(105) 置 0。
 *
 * <p>输出设备编辑组 {@link #editGroup}：-1 表示跟随当前输出路由（默认）；0/1 表示用户在界面上
 * 显式选定了要编辑的组（只影响界面显示与保存目标，不影响应用：应用时两组与共享 GEQ 始终一起
 * 写入 DAP，DAP 按当前输出端口取对应组的值）。旧版本（v3）只有单组 ieq/de_level/strength：
 * 迁移为「扬声器组 = 旧值，耳机组 = 默认」。
 */
final class DolbyState {

    static final int MODE_DYNAMIC = 0;
    static final int MODE_MOVIE = 1;
    static final int MODE_MUSIC = 2;
    static final int MODE_GAME = 3;
    static final int MODE_CUSTOM = 4;
    static final int MODE_COUNT = 5;

    static final int PROFILE_DYNAMIC = 0;
    static final int PROFILE_MOVIE = 1;
    static final int PROFILE_MUSIC = 2;
    static final int PROFILE_GAME = 8;

    static final int IEQ_COUNT = 4;
    static final int GEQ_BANDS = 5;
    static final int GEQ_MIN = -6;
    static final int GEQ_MAX = 6;

    /** 输出设备分组：扬声器（内置）与耳机（含蓝牙/USB/HDMI 等外接输出）。 */
    static final int GROUP_SPEAKER = 0;
    static final int GROUP_HEADPHONE = 1;
    static final int GROUP_COUNT = 2;

    /** 界面编辑组：跟随当前输出路由。 */
    static final int EDIT_FOLLOW_ROUTE = -1;

    /** 对白增强等级 0..10（0=关闭，5=默认 50%，10=100%）。 */
    static final int DE_MAX = 10;
    static final int DE_DEFAULT = 5;
    static final int STRENGTH_DEFAULT = 50;

    private static final String PREFS = "dolby_settings";

    boolean enabled = true;
    int mode = MODE_DYNAMIC;
    /** 5 段 GEQ（dB，-6..+6），扬声器与耳机共享。 */
    final int[] geq = new int[GEQ_BANDS];
    /** 每组智能均衡预设：0 无 / 1 明亮 / 2 均衡 / 3 温和。 */
    final int[] ieq = new int[GROUP_COUNT];
    /** 每组对白增强等级 0..10。 */
    final int[] deLevel = new int[GROUP_COUNT];
    /** 每组音效强度 0..100。 */
    final int[] strength = new int[GROUP_COUNT];
    /** 界面正在编辑的输出组：-1 跟随当前路由，{@link #GROUP_SPEAKER} / {@link #GROUP_HEADPHONE} 显式指定。 */
    int editGroup = EDIT_FOLLOW_ROUTE;

    private DolbyState() {
    }

    static int profileForMode(int mode) {
        switch (mode) {
            case MODE_MOVIE:
                return PROFILE_MOVIE;
            case MODE_MUSIC:
                return PROFILE_MUSIC;
            case MODE_GAME:
                return PROFILE_GAME;
            case MODE_DYNAMIC:
            case MODE_CUSTOM:
            default:
                return PROFILE_DYNAMIC;
        }
    }

    static DolbyState load(Context context) {
        SharedPreferences sp = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        DolbyState s = new DolbyState();
        s.enabled = sp.getBoolean("enabled", true);
        s.mode = clamp(sp.getInt("mode", MODE_DYNAMIC), 0, MODE_COUNT - 1);
        for (int i = 0; i < GEQ_BANDS; i++) {
            s.geq[i] = clamp(sp.getInt("geq_" + i, 0), GEQ_MIN, GEQ_MAX);
        }
        // 旧版本（v3 及更早）只有单组 ieq / de_level / strength：扬声器组沿用旧值，耳机组用默认值。
        final int legacyIeq = sp.getInt("ieq", 0);
        final int legacyDe = sp.getInt("de_level", sp.getBoolean("de", true) ? DE_DEFAULT : 0);
        final int legacyStrength = sp.getInt("strength", STRENGTH_DEFAULT);
        s.ieq[GROUP_SPEAKER] = clamp(sp.getInt("ieq_0", legacyIeq), 0, IEQ_COUNT - 1);
        s.ieq[GROUP_HEADPHONE] = clamp(sp.getInt("ieq_1", 0), 0, IEQ_COUNT - 1);
        s.deLevel[GROUP_SPEAKER] = clamp(sp.getInt("de_level_0", legacyDe), 0, DE_MAX);
        s.deLevel[GROUP_HEADPHONE] = clamp(sp.getInt("de_level_1", DE_DEFAULT), 0, DE_MAX);
        s.strength[GROUP_SPEAKER] = clamp(sp.getInt("strength_0", legacyStrength), 0, 100);
        s.strength[GROUP_HEADPHONE] = clamp(sp.getInt("strength_1", STRENGTH_DEFAULT), 0, 100);
        s.editGroup = clamp(sp.getInt("edit_group", EDIT_FOLLOW_ROUTE),
                EDIT_FOLLOW_ROUTE, GROUP_COUNT - 1);
        return s;
    }

    void save(Context context) {
        SharedPreferences.Editor e = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        e.putBoolean("enabled", enabled);
        e.putInt("mode", mode);
        for (int i = 0; i < GEQ_BANDS; i++) {
            e.putInt("geq_" + i, geq[i]);
        }
        for (int g = 0; g < GROUP_COUNT; g++) {
            e.putInt("ieq_" + g, ieq[g]);
            e.putInt("de_level_" + g, deLevel[g]);
            e.putInt("strength_" + g, strength[g]);
        }
        e.putInt("edit_group", editGroup);
        // 旧单组键已迁移到扬声器组（ieq_0 / de_level_0 / strength_0），清理之。
        e.remove("ieq");
        e.remove("de_level");
        e.remove("de");
        e.remove("strength");
        e.apply();
    }

    /** 「恢复默认」：均衡器（共享）与扬声器、耳机两组的智能均衡/音效强度/对白增强全部还原默认。 */
    void resetCustom() {
        Arrays.fill(geq, 0);
        for (int g = 0; g < GROUP_COUNT; g++) {
            ieq[g] = 0;
            deLevel[g] = DE_DEFAULT;
            strength[g] = STRENGTH_DEFAULT;
        }
    }

    /** 5 段（每段 ±6 dB）→ DAP 20 段增益：每段重复 4 次（对应 4 个连续频段）。 */
    static int[] expandGeq(int[] bands) {
        int[] out = new int[DolbyEffectClient.GEQ_BAND_COUNT];
        for (int i = 0; i < out.length; i++) {
            int band = i / 4;
            out[i] = bands != null && band < bands.length ? clamp(bands[band], GEQ_MIN, GEQ_MAX) : 0;
        }
        return out;
    }

    static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
