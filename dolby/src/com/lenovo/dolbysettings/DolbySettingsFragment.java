package com.lenovo.dolbysettings;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.preference.CheckBoxPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.android.settingslib.widget.MainSwitchPreference;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;
import com.android.settingslib.widget.SliderPreference;

import java.util.Arrays;

/**
 * 杜比音效设置页偏好 Fragment（SettingsLib Expressive 原生控件，对齐「旋转设置」参考页）。
 *
 * <p>结构：总开关（MainSwitchPreference，高亮卡片）→ 场景模式（CheckBoxPreference 单选行）→
 * 仅当选中「自定义」时显示：输出设备（扬声器 / 耳机，编辑组，默认跟随当前输出路由）/
 * 均衡器（5 段 SliderPreference，两组共享）/ 智能均衡（4 选 1）/ 音效增强（音效强度、对白增强
 * 两个 SliderPreference + 恢复默认）。
 *
 * <p>v4：自定义参数中 智能均衡/音效强度/对白增强 按输出设备分别保存（扬声器组 / 耳机组），
 * 均衡器两组共享；切换「输出设备」只切换正在编辑/显示的分组（不影响实际输出），两组参数在
 * 应用时始终一起写入 DAP；当前输出路由由 {@link DolbyKeeper} 通过 AudioManager 监听，
 * 路由变化时刷新「当前输出」标记与默认编辑组（未显式选择时跟随路由）。
 *
 * <p>状态由 {@link DolbyState} 持久化，每次变更经 {@link DolbyKeeper} 应用到进程内的 DAP 效果；
 * 页面 onResume 时重新加载并确保效果已创建/已应用（失败时按 1.5s 间隔重试约 10 次）。
 */
public class DolbySettingsFragment extends SettingsBasePreferenceFragment {

    private static final String TAG = "DolbySettings";

    private static final String KEY_MASTER = "dolby_switch";
    private static final String KEY_CAT_OUTPUT = "cat_output";
    private static final String KEY_CAT_EQ = "cat_eq";
    private static final String KEY_CAT_IEQ = "cat_ieq";
    private static final String KEY_CAT_EFFECTS = "cat_effects";
    private static final String KEY_STRENGTH = "strength";
    private static final String KEY_DE = "de_level";
    private static final String KEY_RESET = "reset_custom";

    private static final String[] MODE_KEYS = {
            "mode_dynamic", "mode_movie", "mode_music", "mode_game", "mode_custom"
    };
    private static final String[] OUTPUT_KEYS = {"out_speaker", "out_headphone"};
    private static final String[] GEQ_KEYS = {
            "geq_0", "geq_1", "geq_2", "geq_3", "geq_4"
    };
    private static final String[] IEQ_KEYS = {"ieq_0", "ieq_1", "ieq_2", "ieq_3"};

    private static final int DUMP_DELAY_MS = 800;
    private static final int RETRY_DELAY_MS = 1500;
    private static final int MAX_RETRY = 10;

    private DolbyState mState;

    private MainSwitchPreference mMaster;
    private final CheckBoxPreference[] mModePrefs = new CheckBoxPreference[DolbyState.MODE_COUNT];
    private final CheckBoxPreference[] mOutPrefs = new CheckBoxPreference[DolbyState.GROUP_COUNT];
    private final SliderPreference[] mGeqPrefs = new SliderPreference[DolbyState.GEQ_BANDS];
    private final CheckBoxPreference[] mIeqPrefs = new CheckBoxPreference[DolbyState.IEQ_COUNT];
    private SliderPreference mStrengthPref;
    private SliderPreference mDePref;
    private Preference mResetPref;
    private PreferenceCategory mCatOutput;
    private PreferenceCategory mCatEq;
    private PreferenceCategory mCatIeq;
    private PreferenceCategory mCatEffects;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private boolean mResumed;
    /**
     * 高级调节区当前是否可见。初值必须为 true：XML 里四个高级分类默认是可见的，
     * 首次 refreshUi（非自定义模式）要触发一次隐藏；若初值为 false 会因「状态未变化」跳过隐藏。
     */
    private boolean mAdvancedVisible = true;
    private boolean mDumpRequested;
    private int mRetryCount;

    /** 路由 / 游戏音频状态变化（主线程）：刷新「输出设备」与「当前输出」显示。 */
    private final DolbyKeeper.EnvListener mEnvListener = new DolbyKeeper.EnvListener() {
        @Override
        public void onEnvChanged() {
            if (mResumed && mState != null) {
                refreshUi();
            }
        }
    };

    /** 音效暂不可用（audioserver 未就绪等）时重试 ensure + 刷新 UI。 */
    private final Runnable mRetryRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mResumed) {
                return;
            }
            DolbyKeeper.ensure(requireContext().getApplicationContext());
            final DolbyEffectClient client = DolbyKeeper.client();
            if ((client.isOpen() && client.hasControl()) || mRetryCount >= MAX_RETRY) {
                refreshUi();
                return;
            }
            mRetryCount++;
            mHandler.postDelayed(this, RETRY_DELAY_MS);
        }
    };

    /** 调试 dump：先打持久化状态，再读回 DAP 当前生效参数（tag DolbyKeeper）。 */
    private final Runnable mDumpRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mResumed || !mDumpRequested) {
                return;
            }
            mDumpRequested = false;
            final Context app = requireContext().getApplicationContext();
            DolbyKeeper.ensure(app);
            final DolbyState s = DolbyState.load(app);
            Log.i("DolbyKeeper", "state: enabled=" + s.enabled + " mode=" + s.mode
                    + " editGroup=" + s.editGroup + " route=" + DolbyKeeper.routeName()
                    + " gameAudio=" + (DolbyKeeper.gameAudioActive() ? 1 : 0)
                    + " geq=" + Arrays.toString(s.geq)
                    + " ieq=" + Arrays.toString(s.ieq)
                    + " deLevel=" + Arrays.toString(s.deLevel)
                    + " strength=" + Arrays.toString(s.strength));
            DolbyKeeper.dump();
        }
    };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.dolby_settings, null);

        final PreferenceScreen screen = getPreferenceScreen();
        if (screen == null) {
            return;
        }

        mMaster = screen.findPreference(KEY_MASTER);
        mCatOutput = screen.findPreference(KEY_CAT_OUTPUT);
        mCatEq = screen.findPreference(KEY_CAT_EQ);
        mCatIeq = screen.findPreference(KEY_CAT_IEQ);
        mCatEffects = screen.findPreference(KEY_CAT_EFFECTS);
        mStrengthPref = screen.findPreference(KEY_STRENGTH);
        mDePref = screen.findPreference(KEY_DE);
        mResetPref = screen.findPreference(KEY_RESET);

        if (mMaster != null) {
            mMaster.setOnPreferenceChangeListener((preference, newValue) -> {
                mState.enabled = (Boolean) newValue;
                commit();
                return true;
            });
        }

        for (int i = 0; i < DolbyState.MODE_COUNT; i++) {
            final int mode = i;
            final CheckBoxPreference pref = screen.findPreference(MODE_KEYS[i]);
            mModePrefs[i] = pref;
            if (pref == null) {
                continue;
            }
            pref.setPersistent(false);
            pref.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!(Boolean) newValue) {
                    // 再次点击当前已选中的模式：保持选中，不做改动
                    return false;
                }
                if (mState.mode != mode) {
                    mState.mode = mode;
                    commit();
                }
                return true;
            });
        }

        // 输出设备编辑组：默认选中当前输出路由组；点选与当前路由相同的组 → 恢复「跟随路由」；
        // 点选另一组 → 显式编辑该组（只影响界面显示/保存目标，应用时两组始终一起写入）。
        for (int g = 0; g < DolbyState.GROUP_COUNT; g++) {
            final int group = g;
            final CheckBoxPreference pref = screen.findPreference(OUTPUT_KEYS[g]);
            mOutPrefs[g] = pref;
            if (pref == null) {
                continue;
            }
            pref.setPersistent(false);
            pref.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!(Boolean) newValue) {
                    // 再次点击当前编辑组：保持选中
                    return false;
                }
                final int newEdit = group == DolbyKeeper.routeGroup()
                        ? DolbyState.EDIT_FOLLOW_ROUTE : group;
                if (mState.editGroup != newEdit) {
                    mState.editGroup = newEdit;
                    commit();
                }
                return true;
            });
        }

        for (int i = 0; i < DolbyState.GEQ_BANDS; i++) {
            final int band = i;
            final SliderPreference pref = screen.findPreference(GEQ_KEYS[i]);
            mGeqPrefs[i] = pref;
            if (pref == null) {
                continue;
            }
            pref.setPersistent(false);
            pref.setMin(DolbyState.GEQ_MIN);
            pref.setMax(DolbyState.GEQ_MAX);
            pref.setSliderIncrement(1);
            pref.setTickVisible(true);
            pref.setShowSliderValue(true);
            pref.setHapticFeedbackMode(SliderPreference.HAPTIC_FEEDBACK_MODE_ON_TICKS);
            pref.setLabelFormater(value -> formatDb(Math.round(value)));
            pref.setOnPreferenceChangeListener((preference, newValue) -> {
                // 均衡器由扬声器与耳机共用（DAP 的 GEQ 只有 profile 级 generic 路径）
                mState.geq[band] = DolbyState.clamp((Integer) newValue,
                        DolbyState.GEQ_MIN, DolbyState.GEQ_MAX);
                commit();
                return true;
            });
        }

        for (int i = 0; i < DolbyState.IEQ_COUNT; i++) {
            final int preset = i;
            final CheckBoxPreference pref = screen.findPreference(IEQ_KEYS[i]);
            mIeqPrefs[i] = pref;
            if (pref == null) {
                continue;
            }
            pref.setPersistent(false);
            pref.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!(Boolean) newValue) {
                    return false;
                }
                final int group = effectiveGroup();
                if (mState.ieq[group] != preset) {
                    mState.ieq[group] = preset;
                    commit();
                }
                return true;
            });
        }

        if (mStrengthPref != null) {
            mStrengthPref.setPersistent(false);
            mStrengthPref.setMin(0);
            mStrengthPref.setMax(100);
            mStrengthPref.setSliderIncrement(5);
            mStrengthPref.setTickVisible(true);
            mStrengthPref.setShowSliderValue(true);
            mStrengthPref.setHapticFeedbackMode(SliderPreference.HAPTIC_FEEDBACK_MODE_ON_ENDS);
            mStrengthPref.setLabelFormater(value -> formatPercent(Math.round(value)));
            mStrengthPref.setOnPreferenceChangeListener((preference, newValue) -> {
                final int group = effectiveGroup();
                mState.strength[group] = DolbyState.clamp((Integer) newValue, 0, 100);
                commit();
                return true;
            });
        }

        if (mDePref != null) {
            mDePref.setPersistent(false);
            mDePref.setMin(0);
            mDePref.setMax(DolbyState.DE_MAX);
            mDePref.setSliderIncrement(1);
            mDePref.setTickVisible(true);
            mDePref.setShowSliderValue(true);
            mDePref.setHapticFeedbackMode(SliderPreference.HAPTIC_FEEDBACK_MODE_ON_TICKS);
            mDePref.setLabelFormater(value -> formatDe(Math.round(value)));
            mDePref.setOnPreferenceChangeListener((preference, newValue) -> {
                final int group = effectiveGroup();
                mState.deLevel[group] = DolbyState.clamp((Integer) newValue, 0, DolbyState.DE_MAX);
                commit();
                return true;
            });
        }

        if (mResetPref != null) {
            mResetPref.setOnPreferenceClickListener(preference -> {
                mState.resetCustom();
                commit();
                return true;
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        mResumed = true;
        final Context app = requireContext().getApplicationContext();
        mState = DolbyState.load(app);
        DolbyKeeper.ensure(app);
        refreshUi();

        mHandler.removeCallbacks(mRetryRunnable);
        mRetryCount = 0;
        final DolbyEffectClient client = DolbyKeeper.client();
        if (!client.isOpen() || !client.hasControl()) {
            mHandler.postDelayed(mRetryRunnable, RETRY_DELAY_MS);
        }

        DolbyKeeper.addEnvListener(mEnvListener);

        mHandler.removeCallbacks(mDumpRunnable);
        mDumpRequested = getActivity() != null && getActivity().getIntent() != null
                && getActivity().getIntent().getBooleanExtra(DolbySettingsActivity.EXTRA_DUMP, false);
        if (mDumpRequested) {
            mHandler.postDelayed(mDumpRunnable, DUMP_DELAY_MS);
        }
    }

    @Override
    public void onPause() {
        mResumed = false;
        DolbyKeeper.removeEnvListener(mEnvListener);
        mHandler.removeCallbacks(mRetryRunnable);
        mHandler.removeCallbacks(mDumpRunnable);
        mDumpRequested = false;
        super.onPause();
    }

    /** 当前界面正在编辑的输出组：显式选定则用之，否则跟随当前输出路由。 */
    private int effectiveGroup() {
        final int edit = mState == null ? DolbyState.EDIT_FOLLOW_ROUTE : mState.editGroup;
        return edit >= 0 ? edit : DolbyKeeper.routeGroup();
    }

    /** 保存状态 → 应用到 DAP 效果 → 刷新 UI（总开关 / 模式 / 高级项）。 */
    private void commit() {
        final Context app = requireContext().getApplicationContext();
        mState.save(app);
        DolbyKeeper.applyState(app, mState);
        refreshUi();
    }

    /** 按当前状态刷新所有偏好：可用性、选中态、滑杆值/摘要、高级区域可见性、「当前输出」标记。 */
    private void refreshUi() {
        if (mMaster == null || mState == null) {
            return;
        }
        final DolbyEffectClient client = DolbyKeeper.client();
        final boolean available = client.isOpen() && client.hasControl();
        final boolean active = available && mState.enabled;
        final int mode = mState.mode;
        final int group = effectiveGroup();
        final int route = DolbyKeeper.routeGroup();

        mMaster.setChecked(mState.enabled);
        if (available) {
            mMaster.setSummary(mState.enabled
                    ? getString(R.string.master_summary_on, getString(modeTitleRes(mode)))
                    : getString(R.string.master_summary_off));
        } else {
            mMaster.setSummary(R.string.master_summary_unavailable);
        }

        for (int i = 0; i < DolbyState.MODE_COUNT; i++) {
            if (mModePrefs[i] != null) {
                mModePrefs[i].setChecked(i == mode);
                mModePrefs[i].setEnabled(active);
            }
        }

        applyAdvancedVisibility(mode == DolbyState.MODE_CUSTOM);

        // 输出设备：选中 = 正在编辑的组；摘要里的「当前输出」标记 = 实际输出路由。
        for (int g = 0; g < DolbyState.GROUP_COUNT; g++) {
            final CheckBoxPreference p = mOutPrefs[g];
            if (p == null) {
                continue;
            }
            p.setChecked(g == group);
            p.setEnabled(active);
            final boolean current = g == route;
            if (g == DolbyState.GROUP_SPEAKER) {
                p.setSummary(current ? R.string.out_speaker_summary_current
                        : R.string.out_speaker_summary);
            } else {
                p.setSummary(current ? R.string.out_headphone_summary_current
                        : R.string.out_headphone_summary);
            }
        }

        for (int i = 0; i < DolbyState.GEQ_BANDS; i++) {
            final SliderPreference p = mGeqPrefs[i];
            if (p != null) {
                p.setEnabled(active);
                p.setValue(mState.geq[i]);
                p.setSummary(formatDb(mState.geq[i]));
            }
        }
        for (int i = 0; i < DolbyState.IEQ_COUNT; i++) {
            final CheckBoxPreference p = mIeqPrefs[i];
            if (p != null) {
                p.setChecked(i == mState.ieq[group]);
                p.setEnabled(active);
            }
        }
        if (mStrengthPref != null) {
            mStrengthPref.setEnabled(active);
            mStrengthPref.setValue(mState.strength[group]);
            mStrengthPref.setSummary(formatPercent(mState.strength[group]));
        }
        if (mDePref != null) {
            mDePref.setEnabled(active);
            mDePref.setValue(mState.deLevel[group]);
            mDePref.setSummary(formatDe(mState.deLevel[group]));
        }
        if (mResetPref != null) {
            mResetPref.setEnabled(active);
        }
    }

    /** 高级调节（输出设备 / 均衡器 / 智能均衡 / 音效增强）只在「自定义」模式显示。 */
    private void applyAdvancedVisibility(boolean custom) {
        if (mCatOutput == null || mCatEq == null || mCatIeq == null || mCatEffects == null) {
            return;
        }
        if (mAdvancedVisible == custom) {
            return;
        }
        mAdvancedVisible = custom;
        mCatOutput.setVisible(custom);
        mCatEq.setVisible(custom);
        mCatIeq.setVisible(custom);
        mCatEffects.setVisible(custom);
        // 可见性变化会改变条目数；确保 RecyclerView 重新计算（setVisible 的 notify 不一定触发）。
        if (getListView() != null && getListView().getAdapter() != null) {
            getListView().getAdapter().notifyDataSetChanged();
        }
    }

    private static int modeTitleRes(int mode) {
        switch (mode) {
            case DolbyState.MODE_MOVIE:
                return R.string.mode_movie_title;
            case DolbyState.MODE_MUSIC:
                return R.string.mode_music_title;
            case DolbyState.MODE_GAME:
                return R.string.mode_game_title;
            case DolbyState.MODE_CUSTOM:
                return R.string.mode_custom_title;
            case DolbyState.MODE_DYNAMIC:
            default:
                return R.string.mode_dynamic_title;
        }
    }

    private String formatDb(int db) {
        return db > 0 ? getString(R.string.value_db_plus, db) : getString(R.string.value_db, db);
    }

    private String formatPercent(int percent) {
        return getString(R.string.value_percent, percent);
    }

    /** 对白增强 0..10 → 显示「关闭」或 0%..100%（每级 10%）。 */
    private String formatDe(int level) {
        return level <= 0 ? getString(R.string.de_off)
                : getString(R.string.value_percent, level * 10);
    }
}
