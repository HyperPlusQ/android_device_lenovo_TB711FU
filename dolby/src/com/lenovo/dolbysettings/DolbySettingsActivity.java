package com.lenovo.dolbysettings;

import android.os.Bundle;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.ExpressiveDesignEnabledProvider;

/**
 * 杜比音效设置页 Activity。
 *
 * <p>沿用 LineageParts「旋转设置」页的原生实现方式：{@link CollapsingToolbarBaseActivity}
 * 提供返回按钮 + 标题栏（Expressive 样式，与参考截图一致），内容由 {@link DolbySettingsFragment}
 * 以 SettingsLib 原生偏好控件渲染（MainSwitchPreference / CheckBoxPreference /
 * SliderPreference / PreferenceCategory），卡片圆角与配色由 SettingsLib 的
 * {@code SettingsPreferenceGroupAdapter} 自动完成。
 *
 * <p>实现 {@link ExpressiveDesignEnabledProvider} 并返回 true，确保在 Lineage 的
 * SettingsTheme 配置下也启用 Expressive 主题（与「旋转设置」页一致）。
 *
 * <p>调试：{@code adb shell am start -n com.lenovo.dolbysettings/.DolbySettingsActivity
 * --ez dump true --activity-clear-task} 会在 onResume 后把当前状态与 DAP 回读参数打到
 * logcat（tag {@code DolbyKeeper}）。
 */
public class DolbySettingsActivity extends CollapsingToolbarBaseActivity
        implements ExpressiveDesignEnabledProvider {

    /** Intent extra：为 true 时 onResume 后 dump 当前状态与 DAP 参数到 logcat。 */
    public static final String EXTRA_DUMP = "dump";

    @Override
    public boolean isExpressiveDesignEnabled() {
        return true;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.dolby_activity);
        setTitle(R.string.page_title);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.main_content, new DolbySettingsFragment())
                    .commit();
        }
    }
}
