package com.lenovo.ledcontrol;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.LedEffectManager;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.widget.MainSwitchPreference;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * LED 灯效设置页偏好 Fragment（SettingsLib Expressive 原生控件，风格对齐系统设置/DolbySettings）。
 *
 * <p>结构：总开关（MainSwitchPreference 高亮卡）→ 触发器（6 个 SwitchPreferenceCompat 行）→
 * 权限（通知使用权行）。行点击打开编辑弹窗（MaterialAlertDialogBuilder + 原生 Material 控件：
 * ChipGroup 单选 / Slider / TextInputLayout / 颜色色块），右侧开关直接切换触发器启用状态。
 *
 * <p>状态与触发逻辑全部由既有核心类负责（{@link LedConfig} / {@link LedEffectEngine} /
 * {@link LedEffectService} / {@link LedNotificationListener} / {@link LedBootReceiver}），本类只做
 * UI 绑定；prefs 键、默认值、优先级（手动 &gt; 音乐 &gt; 应用 &gt; 通知 &gt; 充电 &gt; 常亮）与 v4 完全一致。
 * 所有偏好改动经 {@code mEngine.setConfig(mConfig)} 持久化并由引擎立即应用；
 * 引擎状态变化经 {@link LedEffectEngine.Listener} 回调刷新界面（主开关「运行中/启动中/已关闭」等）。
 */
public class LedSettingsFragment extends SettingsBasePreferenceFragment {

    private static final String TAG = "LedSettings";

    private static final String PREF_MASTER = "master_switch";
    private static final String PREF_NLS = "nls_pref";
    private static final String PREF_TRIGGER_PREFIX = "pref_";

    private static final int SPEED_MAX = 10;

    /** 颜色弹窗的调色板预设（与 v4 相同的 12 色常用色）。 */
    private static final String[] COLOR_PRESETS = {
            "#FF0000", "#FF5722", "#FF9800", "#FFEB3B", "#00E676", "#00BCD4",
            "#2196F3", "#3F51B5", "#9C27B0", "#E91E63", "#FFFFFF", "#000000"
    };

    private Context mApp;
    private LedEffectEngine mEngine;
    private LedConfig mConfig;
    private boolean mResumed;

    private MainSwitchPreference mMaster;
    private Preference mNlsPref;
    private final Map<String, SwitchPreferenceCompat> mTriggerPrefs = new LinkedHashMap<>();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    private final LedEffectEngine.Listener mEngineListener = new LedEffectEngine.Listener() {
        @Override
        public void onEngineStateChanged() {
            mMainHandler.post(() -> {
                if (mResumed && isAdded()) {
                    refreshUi();
                }
            });
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        mApp = requireContext().getApplicationContext();
        mEngine = LedEffectEngine.get(mApp);
        super.onCreate(savedInstanceState);
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.led_settings, null);
        final PreferenceScreen screen = getPreferenceScreen();
        if (screen == null) {
            return;
        }

        mMaster = screen.findPreference(PREF_MASTER);
        if (mMaster != null) {
            mMaster.setOnPreferenceChangeListener((preference, newValue) -> {
                final boolean enabled = (Boolean) newValue;
                if (mConfig == null) {
                    return false;
                }
                mConfig.masterEnabled = enabled;
                onConfigChanged();
                return true;
            });
        }

        mNlsPref = screen.findPreference(PREF_NLS);
        if (mNlsPref != null) {
            mNlsPref.setOnPreferenceClickListener(preference -> {
                openNlsSettings();
                return true;
            });
        }

        for (String key : LedConfig.TRIGGER_KEYS) {
            final SwitchPreferenceCompat pref = screen.findPreference(PREF_TRIGGER_PREFIX + key);
            if (pref == null) {
                continue;
            }
            mTriggerPrefs.put(key, pref);
            pref.setOnPreferenceChangeListener(
                    (preference, newValue) -> onTriggerToggled(key, (Boolean) newValue));
            // 行点击（非开关控件）→ 打开编辑弹窗；返回 true 消费点击，不再触发默认切换。
            pref.setOnPreferenceClickListener(preference -> {
                showEditDialog(key);
                return true;
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        mResumed = true;
        mEngine.addListener(mEngineListener);
        mConfig = LedConfig.load(mApp);
        mEngine.setConfig(mConfig);
        refreshUi();
    }

    @Override
    public void onPause() {
        mResumed = false;
        mEngine.removeListener(mEngineListener);
        super.onPause();
    }

    // ---------------------------------------------------------------------------------------
    // 状态 → UI
    // ---------------------------------------------------------------------------------------

    private void onConfigChanged() {
        if (mConfig == null) {
            return;
        }
        // LedEffectEngine.setConfig 内部会持久化（LedConfig.save）并立即应用新配置。
        mEngine.setConfig(mConfig);
        refreshUi();
    }

    private void refreshUi() {
        if (mConfig == null) {
            return;
        }
        if (mMaster != null) {
            mMaster.setChecked(mConfig.masterEnabled);
            if (!mConfig.masterEnabled) {
                mMaster.setSummary(R.string.master_summary_off);
            } else if (!mEngine.isServiceActive()) {
                mMaster.setSummary(R.string.master_summary_starting);
            } else {
                mMaster.setSummary(R.string.master_summary_on);
            }
        }
        for (Map.Entry<String, SwitchPreferenceCompat> entry : mTriggerPrefs.entrySet()) {
            final LedConfig.Trigger trigger = mConfig.get(entry.getKey());
            if (trigger == null) {
                continue;
            }
            final SwitchPreferenceCompat pref = entry.getValue();
            pref.setChecked(trigger.enabled);
            pref.setSummary(buildTriggerSummary(trigger));
        }
        if (mNlsPref != null) {
            mNlsPref.setSummary(isNlsEnabled()
                    ? R.string.nls_status_granted : R.string.nls_status_denied);
        }
        if (getListView() != null && getListView().getAdapter() != null) {
            getListView().getAdapter().notifyDataSetChanged();
        }
    }

    /**
     * 触发器行摘要（与 v4 相同的摘要格式，前置彩色圆点）：
     * 应用状态「应用名 · 效果」；通知「效果 · 保持时长」；音乐律动「效果 · 音频模式」；其余「效果」。
     * 其中效果由 {@link LedEffectEngine#describeEffect(LedConfig.Trigger)} 生成
     * 「样式 · 颜色… · 亮度」，引擎对样式/亮度下标做了越界保护。
     */
    private CharSequence buildTriggerSummary(LedConfig.Trigger trigger) {
        String effect = mEngine.describeEffect(trigger);
        if (effect == null) {
            effect = "";
        }
        final String body;
        if (LedConfig.KEY_APP.equals(trigger.key)) {
            final String who = trigger.appPackage == null || trigger.appPackage.isEmpty()
                    ? getString(R.string.app_not_selected) : appLabel(trigger.appPackage);
            body = who + " · " + effect;
        } else if (LedConfig.KEY_NOTIFICATION.equals(trigger.key)) {
            body = effect + " · " + notifTimeoutName(trigger.notifTimeoutSec);
        } else if (LedConfig.KEY_MUSIC.equals(trigger.key) && LedConfig.isMusicStyle(trigger.style)) {
            body = effect + " · " + audioModeName(trigger.audioMode);
        } else {
            body = effect;
        }
        return dotSummary(body, firstColor(trigger.colors));
    }

    private CharSequence dotSummary(String body, String colorHex) {
        final SpannableString text = new SpannableString("● " + body);
        text.setSpan(new ForegroundColorSpan(parseColor(colorHex)), 0, 1,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /**
     * 切换触发器启用状态。应用状态触发器在未选择目标应用时先引导选择应用；
     * 取消选择则保持关闭（返回 false，由 refreshUi 把开关恢复为未选中）。
     */
    private boolean onTriggerToggled(String key, boolean enabled) {
        if (mConfig == null) {
            return false;
        }
        final LedConfig.Trigger trigger = mConfig.get(key);
        if (trigger == null) {
            return false;
        }
        if (enabled && LedConfig.KEY_APP.equals(key) && trigger.appPackage.isEmpty()) {
            showAppPicker(trigger.appPackage, pkg -> {
                trigger.appPackage = pkg;
                trigger.enabled = true;
                onConfigChanged();
            }, this::refreshUi);
            return false;
        }
        trigger.enabled = enabled;
        onConfigChanged();
        return true;
    }

    // ---------------------------------------------------------------------------------------
    // 编辑弹窗（触发器的样式/颜色/亮度/方向/速度/音频/目标应用/通知时长）
    // ---------------------------------------------------------------------------------------

    /**
     * 对话框主题上下文：页面主题是 SettingsLib Expressive（平台主题链，只定义 android:colorPrimary 等
     * 平台属性，不含 Material 属性），而编辑/颜色/应用选择对话框复用了 MaterialCardView / FilterChip /
     * Slider / TextInputLayout / MaterialAlertDialogBuilder 并使用 ?attr/colorPrimary 等 Material 属性；
     * 直接用页面 Context inflate 会在解析 Material 属性时抛 UnsupportedOperationException。
     * 这里用 Material 3 Expressive 主题包一层 ContextThemeWrapper，并套用动态取色 overlay，
     * 让对话框随系统深浅色 / 动态取色，与页面观感一致。
     */
    private Context dialogContext() {
        final Context themed = new ContextThemeWrapper(requireContext(), R.style.LedDialogTheme);
        return DynamicColors.wrapContextIfAvailable(themed);
    }

    private void showEditDialog(String key) {
        if (mConfig == null || !isAdded()) {
            return;
        }
        final LedConfig.Trigger trigger = mConfig.get(key);
        if (trigger == null) {
            return;
        }
        final TriggerDraft draft = new TriggerDraft(trigger);
        final Context dc = dialogContext();
        final LayoutInflater inflater = LayoutInflater.from(dc);
        final View view = inflater.inflate(R.layout.dialog_edit_trigger, null);

        final ChipGroup styleGroup = view.findViewById(R.id.style_group);
        final ChipGroup brightnessGroup = view.findViewById(R.id.brightness_group);
        final ChipGroup directionGroup = view.findViewById(R.id.direction_group);
        final ChipGroup audioGroup = view.findViewById(R.id.audio_group);
        final ChipGroup timeoutGroup = view.findViewById(R.id.timeout_group);

        populateChipGroup(styleGroup, getResources().getStringArray(R.array.style_names),
                LedConfig.UI_STYLES, LedConfig.styleIndex(draft.style), index -> {
                    draft.style = LedConfig.UI_STYLES[index];
                    updateSections(view, draft, key);
                });
        populateChipGroup(brightnessGroup, getResources().getStringArray(R.array.brightness_names),
                LedConfig.UI_BRIGHTNESS, LedConfig.brightnessIndex(draft.brightness), index ->
                        draft.brightness = LedConfig.UI_BRIGHTNESS[index]);
        populateChipGroup(directionGroup, getResources().getStringArray(R.array.direction_names),
                LedConfig.UI_DIRECTIONS, LedConfig.indexOf(LedConfig.UI_DIRECTIONS, draft.direction),
                index -> draft.direction = LedConfig.UI_DIRECTIONS[index]);
        populateChipGroup(audioGroup, getResources().getStringArray(R.array.audio_mode_names),
                LedConfig.UI_AUDIO_MODES, LedConfig.indexOf(LedConfig.UI_AUDIO_MODES, draft.audioMode),
                index -> draft.audioMode = LedConfig.UI_AUDIO_MODES[index]);
        populateChipGroup(timeoutGroup, getResources().getStringArray(R.array.notif_timeout_names),
                LedConfig.UI_NOTIF_TIMEOUTS,
                LedConfig.indexOf(LedConfig.UI_NOTIF_TIMEOUTS, draft.notifTimeoutSec),
                index -> draft.notifTimeoutSec = LedConfig.UI_NOTIF_TIMEOUTS[index]);

        renderColorRow(view, draft);
        updateSections(view, draft, key);

        final TextView appValue = view.findViewById(R.id.app_value);
        final MaterialButton appPick = view.findViewById(R.id.app_pick);
        if (appValue != null) {
            appValue.setText(draft.appPackage.isEmpty()
                    ? getString(R.string.app_not_selected) : appLabel(draft.appPackage));
        }
        if (appPick != null) {
            appPick.setOnClickListener(v -> showAppPicker(draft.appPackage, pkg -> {
                draft.appPackage = pkg;
                if (appValue != null) {
                    appValue.setText(appLabel(pkg));
                }
            }, null));
        }

        final Slider speedSlider = view.findViewById(R.id.speed_slider);
        final TextView speedValue = view.findViewById(R.id.speed_value);
        draft.speed = Math.max(0, Math.min(SPEED_MAX, draft.speed));
        if (speedSlider != null) {
            speedSlider.setValueFrom(0f);
            speedSlider.setValueTo(SPEED_MAX);
            speedSlider.setStepSize(1f);
            speedSlider.setValue((float) draft.speed);
            speedSlider.addOnChangeListener((slider, value, fromUser) -> {
                draft.speed = (int) value;
                if (speedValue != null) {
                    speedValue.setText(getString(R.string.speed_value_fmt, draft.speed));
                }
            });
        }
        if (speedValue != null) {
            speedValue.setText(getString(R.string.speed_value_fmt, draft.speed));
        }

        final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(dc);
        builder.setTitle(triggerName(key));
        builder.setView(view);
        builder.setPositiveButton(R.string.save, (dialog, which) -> {
            draft.applyTo(trigger);
            onConfigChanged();
        });
        builder.setNegativeButton(R.string.cancel, null);
        builder.show();
    }

    /** 仅按触发器/样式显示「音频模式」「通知清除后保持」「目标应用」三个条件区块。 */
    private void updateSections(View dialogView, TriggerDraft draft, String key) {
        final boolean musicTrigger = LedConfig.KEY_MUSIC.equals(key);
        final boolean showAudio = musicTrigger && LedConfig.isMusicStyle(draft.style);
        final boolean showTimeout = LedConfig.KEY_NOTIFICATION.equals(key);
        final boolean showApp = LedConfig.KEY_APP.equals(key);
        setVisible(dialogView.findViewById(R.id.audio_section), showAudio);
        setVisible(dialogView.findViewById(R.id.timeout_section), showTimeout);
        setVisible(dialogView.findViewById(R.id.app_section), showApp);
    }

    private static void setVisible(View view, boolean visible) {
        if (view != null) {
            view.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private void populateChipGroup(ChipGroup group, String[] names, int[] values,
            int checkedIndex, IntConsumer onSelect) {
        if (group == null) {
            return;
        }
        group.removeAllViews();
        final LayoutInflater inflater = LayoutInflater.from(group.getContext());
        for (int i = 0; i < values.length; i++) {
            final int index = i;
            final Chip chip = (Chip) inflater.inflate(R.layout.item_chip, group, false);
            chip.setId(View.generateViewId());
            chip.setText(i < names.length ? names[i] : String.valueOf(values[i]));
            chip.setChecked(i == checkedIndex);
            chip.setOnClickListener(v -> {
                chip.setChecked(true);
                onSelect.accept(index);
            });
            group.addView(chip);
        }
        // 加入 ChipGroup 后再同步一次选中态，保证单选组的内部 checkedId 正确。
        if (checkedIndex >= 0 && checkedIndex < group.getChildCount()) {
            final View child = group.getChildAt(checkedIndex);
            if (child instanceof Chip) {
                ((Chip) child).setChecked(true);
            }
        }
    }

    private void renderColorRow(View dialogView, TriggerDraft draft) {
        final LinearLayout row = dialogView.findViewById(R.id.color_row);
        if (row == null) {
            return;
        }
        final LayoutInflater inflater = LayoutInflater.from(row.getContext());
        row.removeAllViews();
        for (int i = 0; i < draft.colors.size(); i++) {
            final int index = i;
            final MaterialCardView swatch = (MaterialCardView) inflater.inflate(
                    R.layout.item_color_swatch, row, false);
            swatch.setCardBackgroundColor(parseColor(draft.colors.get(i)));
            swatch.setContentDescription(draft.colors.get(i));
            swatch.setOnClickListener(v -> showColorDialog(index, draft,
                    () -> renderColorRow(dialogView, draft)));
            row.addView(swatch);
        }
        final MaterialButton add = (MaterialButton) inflater.inflate(
                R.layout.item_color_add, row, false);
        add.setOnClickListener(v -> showColorDialog(-1, draft,
                () -> renderColorRow(dialogView, draft)));
        row.addView(add);
    }

    // ---------------------------------------------------------------------------------------
    // 颜色弹窗（十六进制输入 + 校验 + 调色板 + 预览 + 增删/上限 9 色）
    // ---------------------------------------------------------------------------------------

    private void showColorDialog(int editIndex, TriggerDraft draft, Runnable onChange) {
        if (!isAdded()) {
            return;
        }
        final Context dc = dialogContext();
        final LayoutInflater inflater = LayoutInflater.from(dc);
        final View view = inflater.inflate(R.layout.dialog_color, null);
        final TextInputLayout inputLayout = view.findViewById(R.id.color_input_layout);
        final TextInputEditText input = view.findViewById(R.id.color_input);
        final MaterialCardView preview = view.findViewById(R.id.color_preview);
        final LinearLayout paletteRow = view.findViewById(R.id.color_palette_row);

        final String initial = editIndex >= 0 && editIndex < draft.colors.size()
                ? draft.colors.get(editIndex) : "#FFFFFF";
        input.setText(initial);
        input.setSelection(initial.length());
        preview.setCardBackgroundColor(parseColor(initial));

        if (paletteRow != null) {
            for (String preset : COLOR_PRESETS) {
                final MaterialCardView swatch = (MaterialCardView) inflater.inflate(
                        R.layout.item_color_swatch, paletteRow, false);
                swatch.setCardBackgroundColor(parseColor(preset));
                swatch.setContentDescription(preset);
                swatch.setOnClickListener(v -> {
                    input.setText(preset);
                    input.setSelection(preset.length());
                    if (inputLayout != null) {
                        inputLayout.setError(null);
                    }
                });
                paletteRow.addView(swatch);
            }
        }

        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                final String normalized = LedConfig.normalizeColor(
                        s == null ? "" : s.toString().trim());
                if (normalized != null) {
                    if (inputLayout != null) {
                        inputLayout.setError(null);
                    }
                    preview.setCardBackgroundColor(parseColor(normalized));
                }
            }
        });

        final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(dc);
        builder.setTitle(R.string.color_dialog_title);
        builder.setView(view);
        builder.setPositiveButton(R.string.ok, null);
        builder.setNegativeButton(R.string.cancel, null);
        final boolean canDelete = editIndex >= 0 && draft.colors.size() > 1;
        if (canDelete) {
            builder.setNeutralButton(R.string.color_dialog_delete, null);
        }
        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                final Editable text = input.getText();
                final String normalized = LedConfig.normalizeColor(
                        text == null ? "" : text.toString().trim());
                if (normalized == null) {
                    if (inputLayout != null) {
                        inputLayout.setError(getString(R.string.color_invalid));
                    }
                    return;
                }
                if (editIndex < 0 && draft.colors.size() >= LedEffectManager.MAX_COLORS) {
                    if (inputLayout != null) {
                        inputLayout.setError(getString(R.string.color_limit_reached));
                    }
                    return;
                }
                if (editIndex >= 0 && editIndex < draft.colors.size()) {
                    draft.colors.set(editIndex, normalized);
                } else {
                    draft.colors.add(normalized);
                }
                if (onChange != null) {
                    onChange.run();
                }
                dialog.dismiss();
            });
            if (canDelete) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                    if (editIndex >= 0 && editIndex < draft.colors.size()) {
                        draft.colors.remove(editIndex);
                    }
                    if (onChange != null) {
                        onChange.run();
                    }
                    dialog.dismiss();
                });
            }
        });
        dialog.show();
    }

    // ---------------------------------------------------------------------------------------
    // 应用选择器（应用状态触发器：启动器应用列表，单选）
    // ---------------------------------------------------------------------------------------

    private void showAppPicker(String currentPackage, Consumer<String> onPicked, Runnable onCancel) {
        if (!isAdded()) {
            return;
        }
        final PackageManager pm = mApp.getPackageManager();
        final Intent launcher = new Intent(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        final List<ResolveInfo> resolved = pm.queryIntentActivities(launcher, 0);
        final Map<String, String> labels = new LinkedHashMap<>();
        for (ResolveInfo info : resolved) {
            if (info == null || info.activityInfo == null || info.activityInfo.packageName == null) {
                continue;
            }
            final String pkg = info.activityInfo.packageName;
            if (pkg.equals(mApp.getPackageName()) || labels.containsKey(pkg)) {
                continue;
            }
            final CharSequence label = info.loadLabel(pm);
            labels.put(pkg, label == null ? pkg : label.toString());
        }
        final List<Map.Entry<String, String>> entries = new ArrayList<>(labels.entrySet());
        entries.sort((a, b) -> a.getValue().compareToIgnoreCase(b.getValue()));

        final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(dialogContext());
        builder.setTitle(R.string.app_pick_title);
        if (entries.isEmpty()) {
            builder.setMessage(R.string.app_pick_none);
            builder.setPositiveButton(R.string.ok, (dialog, which) -> {
                if (onCancel != null) {
                    onCancel.run();
                }
            });
            builder.show();
            return;
        }
        final String[] packages = new String[entries.size()];
        final String[] items = new String[entries.size()];
        int checked = -1;
        for (int i = 0; i < entries.size(); i++) {
            packages[i] = entries.get(i).getKey();
            items[i] = entries.get(i).getValue();
            if (packages[i].equals(currentPackage)) {
                checked = i;
            }
        }
        builder.setSingleChoiceItems(items, checked, (dialog, which) -> {
            if (onPicked != null) {
                onPicked.accept(packages[which]);
            }
            dialog.dismiss();
        });
        builder.setNegativeButton(R.string.cancel, (dialog, which) -> {
            if (onCancel != null) {
                onCancel.run();
            }
        });
        builder.setOnCancelListener(dialog -> {
            if (onCancel != null) {
                onCancel.run();
            }
        });
        builder.show();
    }

    // ---------------------------------------------------------------------------------------
    // 通知使用权 / 杂项 helper
    // ---------------------------------------------------------------------------------------

    private boolean isNlsEnabled() {
        final String enabled = Settings.Secure.getString(
                mApp.getContentResolver(), "enabled_notification_listeners");
        if (enabled == null || enabled.isEmpty()) {
            return false;
        }
        final String flat = new ComponentName(mApp, LedNotificationListener.class).flattenToString();
        return enabled.contains(flat);
    }

    private void openNlsSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (ActivityNotFoundException e2) {
                Toast.makeText(mApp, R.string.nls_open_failed, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private String triggerName(String key) {
        if (LedConfig.KEY_MANUAL.equals(key)) {
            return getString(R.string.trigger_manual_name);
        }
        if (LedConfig.KEY_MUSIC.equals(key)) {
            return getString(R.string.trigger_music_name);
        }
        if (LedConfig.KEY_APP.equals(key)) {
            return getString(R.string.trigger_app_name);
        }
        if (LedConfig.KEY_NOTIFICATION.equals(key)) {
            return getString(R.string.trigger_notification_name);
        }
        if (LedConfig.KEY_CHARGING.equals(key)) {
            return getString(R.string.trigger_charging_name);
        }
        return getString(R.string.trigger_alwayson_name);
    }

    private String audioModeName(int mode) {
        final String[] names = getResources().getStringArray(R.array.audio_mode_names);
        final int index = LedConfig.indexOf(LedConfig.UI_AUDIO_MODES, mode);
        return index >= 0 && index < names.length ? names[index] : String.valueOf(mode);
    }

    private String notifTimeoutName(int seconds) {
        final String[] names = getResources().getStringArray(R.array.notif_timeout_names);
        final int index = LedConfig.indexOf(LedConfig.UI_NOTIF_TIMEOUTS, seconds);
        return index >= 0 && index < names.length ? names[index] : String.valueOf(seconds);
    }

    private String appLabel(String packageName) {
        try {
            final PackageManager pm = mApp.getPackageManager();
            final ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
            final CharSequence label = pm.getApplicationLabel(info);
            return label == null ? packageName : label.toString();
        } catch (Exception e) {
            return packageName;
        }
    }

    private static String firstColor(List<String> colors) {
        return colors == null || colors.isEmpty() ? "#FFFFFF" : colors.get(0);
    }

    /** 把 #RRGGBB / 0xRRGGBB / RRGGBB 解析为不透明 ARGB；非法值返回中性灰（不会崩）。 */
    private static int parseColor(String raw) {
        String normalized = LedConfig.normalizeColor(raw == null ? "" : raw);
        if (normalized == null) {
            normalized = "#888888";
        }
        try {
            return Color.parseColor(normalized);
        } catch (IllegalArgumentException e) {
            return 0xFF888888;
        }
    }

    /** 编辑弹窗的可变草稿：保存前不改动已生效的 Trigger。 */
    private static final class TriggerDraft {
        int style;
        final ArrayList<String> colors = new ArrayList<>();
        int brightness;
        int direction;
        int speed;
        int audioMode;
        int notifTimeoutSec;
        String appPackage = "";

        TriggerDraft(LedConfig.Trigger trigger) {
            style = trigger.style;
            colors.addAll(trigger.colors);
            brightness = trigger.brightness;
            direction = trigger.direction;
            speed = trigger.speed;
            audioMode = trigger.audioMode;
            notifTimeoutSec = trigger.notifTimeoutSec;
            appPackage = trigger.appPackage == null ? "" : trigger.appPackage;
        }

        void applyTo(LedConfig.Trigger trigger) {
            trigger.style = style;
            trigger.colors.clear();
            trigger.colors.addAll(colors);
            trigger.brightness = brightness;
            trigger.direction = direction;
            trigger.speed = speed;
            trigger.audioMode = audioMode;
            trigger.notifTimeoutSec = notifTimeoutSec;
            trigger.appPackage = appPackage == null ? "" : appPackage;
        }
    }
}
