package com.lenovo.refreshcontrol;

import android.content.ContentResolver;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;

import androidx.preference.CheckBoxPreference;
import androidx.preference.PreferenceScreen;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

/**
 * 屏幕刷新率设置页偏好 Fragment（SettingsLib Expressive 原生控件，风格对齐系统设置 /
 * DolbySettings / LedControl）。
 *
 * <p>结构：分组「刷新率」+ 4 个 CheckBoxPreference 单选卡片行：自动（默认）/ 144Hz / 120Hz / 60Hz。
 *
 * <p>状态不存 SharedPreferences，直接以 Settings.System 的两个键为准：
 * <ul>
 *   <li>{@code min_refresh_rate}：用户期望的最小刷新率（DisplayModeDirector 作为 render 最小帧率投票）；</li>
 *   <li>{@code peak_refresh_rate}：用户期望的峰值刷新率（DisplayModeDirector 作为 render / physical
 *       峰值投票；未设置时回落到设备默认峰值）。</li>
 * </ul>
 * 本页「锁定」档位把两键写成同一整数频率（min == peak == 144/120/60）：DisplayModeDirector 计算
 * 出的期望帧率区间收缩为单点，SurfaceFlinger 只能选对应刷新率的显示模式（无应用显式帧率投票时
 * 空闲也不降档）；「自动」则 delete 两键，恢复系统默认（动态刷新率，空闲可降到 30Hz）。
 *
 * <p>写入经 -- 特权 -- WRITE_SECURE_SETTINGS 完成；SettingsProvider 在写入/删除成功前同步递增
 * 该键的 generation（notifyForSettingsChange），因此本进程随后读回即为新值，无需延迟重读。
 * 写入后 DisplayModeDirector 的 SettingsObserver 立即重新投票并下发新的
 * DesiredDisplayModeSpecs，SurfaceFlinger 即时切换，无需重启；键值持久化在 settings 数据库，
 * 重启后仍然生效。
 *
 * <p>读回与选中规则（onResume 及每次写入后刷新）：
 * <ul>
 *   <li>两键任一未设置（自动档为两键都删除；只设了一个也视为非锁定）→ 选中「自动」；</li>
 *   <li>两键都设置且 |min - peak| ≤ 0.5，并且与 144 / 120 / 60 之一相差 ≤ 0.5 → 选中对应档位
 *       （容差兼容外部直接写入模式精确频率 144.00002 / 120.00001 / 60.000004）；</li>
 *   <li>其余情况（两键不匹配，或锁定在其它值如 90Hz）→ 选中「自动」；点「自动」即删除两键还原。</li>
 * </ul>
 *
 * <p>单选交互：CheckBoxPreference 的 onPreferenceChange 在「由未选中变选中」时被调用
 * （newValue=true）；点当前已选中项得到 newValue=false，直接 return false 保持选中。写入失败
 * （SecurityException / putFloat 返回 false）时 return false，界面不改变选中项。
 */
public class RefreshSettingsFragment extends SettingsBasePreferenceFragment {

    private static final String TAG = "RefreshSettings";

    /** Settings.System 中屏幕刷新率相关键（@hide，需 platform_apis）。 */
    private static final String KEY_MIN_REFRESH_RATE = Settings.System.MIN_REFRESH_RATE;
    private static final String KEY_PEAK_REFRESH_RATE = Settings.System.PEAK_REFRESH_RATE;

    private static final String PREF_AUTO = "refresh_auto";
    private static final String PREF_144 = "refresh_144";
    private static final String PREF_120 = "refresh_120";
    private static final String PREF_60 = "refresh_60";

    /** 档位语义：AUTO=删除两键；其余为「锁定到该整数频率」（min == peak）。 */
    private static final int MODE_AUTO = 0;

    /** 档位值：144 / 120 / 60（Hz，整数）；index 0 = 自动。 */
    private static final int[] MODES = {MODE_AUTO, 144, 120, 60};

    /** 与 MODES 一一对应的偏好 key。 */
    private static final String[] PREF_KEYS = {PREF_AUTO, PREF_144, PREF_120, PREF_60};

    /**
     * 读回容差：实际显示模式峰值频率为 144.00002 / 120.00001 / 60.000004 Hz，外部工具也可能直接写入
     * 这些精确值或整数值；±0.5Hz 内视为同一档位，两键相差 ≤ 0.5Hz 视为锁定一致。
     */
    private static final float RATE_TOLERANCE = 0.5f;

    private final CheckBoxPreference[] mPrefs = new CheckBoxPreference[PREF_KEYS.length];

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.refresh_settings, null);
        final PreferenceScreen screen = getPreferenceScreen();
        if (screen == null) {
            return;
        }
        for (int i = 0; i < PREF_KEYS.length; i++) {
            final CheckBoxPreference pref = screen.findPreference(PREF_KEYS[i]);
            mPrefs[i] = pref;
            if (pref == null) {
                continue;
            }
            pref.setPersistent(false);
            final int mode = MODES[i];
            pref.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!(Boolean) newValue) {
                    // 再次点击当前已选中的项：保持选中，不做改动
                    return false;
                }
                if (!applyMode(mode)) {
                    // 写入失败：保持原选中项，不把界面切到未生效的档位
                    return false;
                }
                // 以写入后的 Settings.System 实际值为准刷新选中项（此时 generation 已同步递增）
                refreshUi();
                return true;
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        // 每次进入页面（含从其它应用/设置返回）都读回当前设置值，保证选中项与实际一致
        refreshUi();
    }

    /**
     * 读取当前 Settings.System 值并同步 4 个单选行的选中状态。
     * 读回异常时按「自动」处理（与未设置一致），不做任何写入。
     */
    private void refreshUi() {
        final int mode = readMode(requireContext().getContentResolver());
        for (int i = 0; i < mPrefs.length; i++) {
            if (mPrefs[i] != null) {
                mPrefs[i].setChecked(MODES[i] == mode);
            }
        }
    }

    /**
     * 从 Settings.System 的 min_refresh_rate / peak_refresh_rate 计算当前档位。
     *
     * @return 144 / 120 / 60 之一，或 {@link #MODE_AUTO}（未设置 / 不匹配 / 其它值）
     */
    private static int readMode(ContentResolver cr) {
        final String minValue = Settings.System.getString(cr, KEY_MIN_REFRESH_RATE);
        final String peakValue = Settings.System.getString(cr, KEY_PEAK_REFRESH_RATE);
        if (minValue == null || peakValue == null) {
            return MODE_AUTO;
        }
        final float minRate;
        final float peakRate;
        try {
            minRate = Float.parseFloat(minValue.trim());
            peakRate = Float.parseFloat(peakValue.trim());
        } catch (NumberFormatException e) {
            return MODE_AUTO;
        }
        if (!Float.isFinite(minRate) || !Float.isFinite(peakRate)) {
            return MODE_AUTO;
        }
        if (Math.abs(minRate - peakRate) > RATE_TOLERANCE) {
            return MODE_AUTO;
        }
        for (int i = 1; i < MODES.length; i++) {
            if (Math.abs(minRate - MODES[i]) <= RATE_TOLERANCE) {
                return MODES[i];
            }
        }
        return MODE_AUTO;
    }

    /**
     * 把档位写入 Settings.System。
     *
     * <p>自动：删除 min_refresh_rate 与 peak_refresh_rate（恢复系统默认行为）；
     * 锁定：把两键都写成对应整数频率（先写 peak 再写 min，min == peak 即单点区间）。
     * 实际执行者为 SettingsProvider（特权应用允许修改/删除这些非公开键）。
     *
     * @return true 表示写入/删除请求成功；false 表示失败（调用方应保持界面不变）
     */
    private boolean applyMode(int mode) {
        final ContentResolver cr = requireContext().getContentResolver();
        try {
            if (mode == MODE_AUTO) {
                cr.delete(Settings.System.getUriFor(KEY_MIN_REFRESH_RATE), null, null);
                cr.delete(Settings.System.getUriFor(KEY_PEAK_REFRESH_RATE), null, null);
                return true;
            }
            final float rate = (float) mode;
            final boolean peakOk = Settings.System.putFloat(cr, KEY_PEAK_REFRESH_RATE, rate);
            final boolean minOk = Settings.System.putFloat(cr, KEY_MIN_REFRESH_RATE, rate);
            if (!peakOk || !minOk) {
                Log.w(TAG, "applyMode(" + mode + ") failed: peakOk=" + peakOk + " minOk=" + minOk);
                return false;
            }
            return true;
        } catch (SecurityException | IllegalArgumentException e) {
            // 权限不足（非特权/未授予 WRITE_SECURE_SETTINGS）或 SettingsProvider 拒绝删除/写入
            Log.w(TAG, "applyMode(" + mode + ") rejected", e);
            return false;
        }
    }
}
