package com.lenovo.parallelview;

import android.os.Bundle;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.ExpressiveDesignEnabledProvider;

/**
 * 平行视窗设置页 Activity。
 *
 * <p>沿用 RefreshControl / LedControl / DolbySettings 的原生实现方式：
 * {@link CollapsingToolbarBaseActivity} 提供圆形返回按钮 + 标题栏（Expressive 样式），
 * 内容由 {@link ParallelViewSettingsFragment} 以 SettingsLib 原生偏好控件渲染
 * （PreferenceCategory + Preference 行 + Material 3 对话框）。
 *
 * <p>实现 {@link ExpressiveDesignEnabledProvider} 并返回 true，确保在 Lineage 的
 * SettingsTheme 配置下也启用 Expressive 主题（与「屏幕刷新率」页一致）；动态取色 / 浅深色 /
 * 中英文均跟随系统（Theme.SubSettingsBase.Expressive + values / values-zh-rCN）。
 */
public class ParallelViewSettingsActivity extends CollapsingToolbarBaseActivity
        implements ExpressiveDesignEnabledProvider {

    @Override
    public boolean isExpressiveDesignEnabled() {
        return true;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.parallel_view_activity);
        setTitle(R.string.app_name);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.parallel_view_content, new ParallelViewSettingsFragment())
                    .commit();
        }
    }
}
