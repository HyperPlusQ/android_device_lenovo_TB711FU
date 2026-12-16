package com.lenovo.ledcontrol;

import android.os.Bundle;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.ExpressiveDesignEnabledProvider;

/**
 * LED 灯效设置页 Activity。
 *
 * <p>沿用 LineageParts「旋转设置」/ DolbySettings 的原生实现方式：
 * {@link CollapsingToolbarBaseActivity} 提供圆形返回按钮 + 标题栏（Expressive 样式），
 * 内容由 {@link LedSettingsFragment} 以 SettingsLib 原生偏好控件渲染
 * （MainSwitchPreference 主开关卡 / SwitchPreferenceCompat 触发器行 / PreferenceCategory 分组），
 * 卡片圆角与配色由 SettingsLib 的 {@code SettingsPreferenceGroupAdapter} 自动完成。
 *
 * <p>实现 {@link ExpressiveDesignEnabledProvider} 并返回 true，确保在 Lineage 的
 * SettingsTheme 配置下也启用 Expressive 主题（与「旋转设置」页一致）。
 */
public class LedSettingsActivity extends CollapsingToolbarBaseActivity
        implements ExpressiveDesignEnabledProvider {

    @Override
    public boolean isExpressiveDesignEnabled() {
        return true;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.led_activity);
        setTitle(R.string.app_name);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.led_content, new LedSettingsFragment())
                    .commit();
        }
    }
}
