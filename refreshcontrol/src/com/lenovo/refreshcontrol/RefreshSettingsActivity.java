package com.lenovo.refreshcontrol;

import android.os.Bundle;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.ExpressiveDesignEnabledProvider;

/**
 * 屏幕刷新率设置页 Activity。
 *
 * <p>沿用 LineageParts「旋转设置」/ DolbySettings / LedControl 的原生实现方式：
 * {@link CollapsingToolbarBaseActivity} 提供圆形返回按钮 + 标题栏（Expressive 样式），
 * 内容由 {@link RefreshSettingsFragment} 以 SettingsLib 原生偏好控件渲染
 * （PreferenceCategory + CheckBoxPreference 单选卡片），卡片圆角与配色由 SettingsLib 的
 * {@code SettingsPreferenceGroupAdapter} 自动完成。
 *
 * <p>实现 {@link ExpressiveDesignEnabledProvider} 并返回 true，确保在 Lineage 的
 * SettingsTheme 配置下也启用 Expressive 主题（与「旋转设置」页一致）；动态取色 / 浅深色 /
 * 中英文均跟随系统（Theme.SubSettingsBase.Expressive + values / values-zh-rCN）。
 */
public class RefreshSettingsActivity extends CollapsingToolbarBaseActivity
        implements ExpressiveDesignEnabledProvider {

    @Override
    public boolean isExpressiveDesignEnabled() {
        return true;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.refresh_activity);
        setTitle(R.string.app_name);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.refresh_content, new RefreshSettingsFragment())
                    .commit();
        }
    }
}
