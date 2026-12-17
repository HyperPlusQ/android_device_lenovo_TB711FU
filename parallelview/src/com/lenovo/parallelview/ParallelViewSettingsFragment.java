package com.lenovo.parallelview;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 平行视窗设置页 Fragment（SettingsLib Expressive 原生控件，风格对齐系统设置 / RefreshControl）。
 *
 * <p>页面结构（见 {@code res/xml/parallel_view_settings.xml}）：
 * <ul>
 *   <li>顶部说明：默认全部应用为「应用原生」，修改后重新打开应用生效；</li>
 *   <li>「显示模式」分组：应用原生 / 强制横屏 / 平行视窗三行只读说明；</li>
 *   <li>「应用列表」分组：可启动应用（icon + 应用名 + 当前模式摘要），点击一行弹出三选一
 *       Material 3 单选对话框（默认选中当前模式），选中后写回 Settings.Secure 并刷新该行摘要；</li>
 *   <li>底部「全部恢复原生」：确认后清空所有应用的单独设置。</li>
 * </ul>
 *
 * <p>状态不存 SharedPreferences，直接以 Settings.Secure 的 {@code parallel_view_modes} 为准
 * （格式 {@code pkg=mode;pkg=mode;}，见 {@link ParallelViewStore}）。应用列表在后台线程查询
 * （{@code queryIntentActivities} 仅带 MAIN/LAUNCHER 意图，不使用 QUERY_ALL_PACKAGES），
 * 首次加载后缓存；每次 onResume 重新读取 Settings 并刷新各行摘要（兼容外部/框架侧修改）。
 */
public class ParallelViewSettingsFragment extends SettingsBasePreferenceFragment {

    private static final String TAG = "ParallelViewSettings";

    private static final String PREF_CATEGORY_APPS = "category_apps";
    private static final String PREF_LOADING = "parallel_view_loading";
    private static final String PREF_EMPTY = "parallel_view_empty";
    private static final String PREF_RESET = "parallel_view_reset";
    private static final String PREF_APP_PREFIX = "app_";

    /** 对话框选项顺序：应用原生（1）/ 强制横屏（2）/ 平行视窗（3）。 */
    private static final int[] MODES = {
            ParallelViewStore.MODE_NATIVE,
            ParallelViewStore.MODE_FORCE_LANDSCAPE,
            ParallelViewStore.MODE_PARALLEL_VIEW,
    };

    /** 当前覆盖项（包名 -> 2/3）；默认 1 的包不在此表内。 */
    private final Map<String, Integer> mOverrides = new LinkedHashMap<>();
    private final Map<String, Preference> mAppPrefs = new LinkedHashMap<>();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    private ExecutorService mExecutor;
    private int mLoadSeq;
    /** 已加载的可启动应用；空列表时下次 onResume 重试查询。 */
    private List<AppEntry> mApps;
    private PreferenceCategory mAppsCategory;
    private Preference mLoadingPreference;
    private Preference mEmptyPreference;
    private Preference mResetPreference;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mExecutor = Executors.newSingleThreadExecutor();
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.parallel_view_settings, null);
        final PreferenceScreen screen = getPreferenceScreen();
        if (screen == null) {
            return;
        }
        mAppsCategory = screen.findPreference(PREF_CATEGORY_APPS);
        mLoadingPreference = screen.findPreference(PREF_LOADING);
        mEmptyPreference = screen.findPreference(PREF_EMPTY);
        mResetPreference = screen.findPreference(PREF_RESET);
        if (mEmptyPreference != null) {
            mEmptyPreference.setVisible(false);
        }
        if (mResetPreference != null) {
            mResetPreference.setOnPreferenceClickListener(preference -> {
                showResetDialog();
                return true;
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    @Override
    public void onDestroy() {
        mLoadSeq++;
        mMainHandler.removeCallbacksAndMessages(null);
        if (mExecutor != null) {
            mExecutor.shutdownNow();
            mExecutor = null;
        }
        super.onDestroy();
    }

    // ---------------------------------------------------------------------------------------
    // 数据加载 / 行刷新
    // ---------------------------------------------------------------------------------------

    private void reload() {
        final Context context = getContext();
        if (context == null) {
            return;
        }
        final ContentResolver resolver = context.getContentResolver();
        mOverrides.clear();
        mOverrides.putAll(ParallelViewStore.load(resolver));

        if (mApps != null && !mApps.isEmpty()) {
            // 应用列表已缓存：只按 Settings 最新值刷新摘要。
            if (mLoadingPreference != null) {
                mLoadingPreference.setVisible(false);
            }
            if (mEmptyPreference != null) {
                mEmptyPreference.setVisible(false);
            }
            updateRowSummaries();
            return;
        }

        // 首次加载（或上次没查到任何应用）：后台线程查询可启动应用。
        if (mLoadingPreference != null) {
            mLoadingPreference.setVisible(true);
        }
        if (mEmptyPreference != null) {
            mEmptyPreference.setVisible(false);
        }
        final int seq = ++mLoadSeq;
        final Context appContext = context.getApplicationContext();
        final ExecutorService executor = mExecutor;
        if (executor == null || executor.isShutdown()) {
            return;
        }
        executor.execute(() -> {
            final List<AppEntry> apps = loadApps(appContext);
            mMainHandler.post(() -> {
                if (!isAdded() || seq != mLoadSeq) {
                    return;
                }
                mApps = apps;
                rebuildRows();
            });
        });
    }

    private void rebuildRows() {
        if (mAppsCategory == null) {
            return;
        }
        for (Preference pref : mAppPrefs.values()) {
            mAppsCategory.removePreference(pref);
        }
        mAppPrefs.clear();
        if (mLoadingPreference != null) {
            mLoadingPreference.setVisible(false);
        }
        final boolean empty = mApps == null || mApps.isEmpty();
        if (mEmptyPreference != null) {
            mEmptyPreference.setVisible(empty);
        }
        if (empty) {
            return;
        }
        final Context context = getContext();
        if (context == null) {
            return;
        }
        for (AppEntry app : mApps) {
            final Preference pref = new Preference(context);
            pref.setKey(PREF_APP_PREFIX + app.packageName);
            pref.setPersistent(false);
            pref.setTitle(app.label);
            if (app.icon != null) {
                pref.setIcon(app.icon);
            }
            pref.setSummary(modeLabel(modeOf(app.packageName)));
            pref.setOnPreferenceClickListener(preference -> {
                showModeDialog(app);
                return true;
            });
            mAppsCategory.addPreference(pref);
            mAppPrefs.put(app.packageName, pref);
        }
    }

    private void updateRowSummaries() {
        for (Map.Entry<String, Preference> entry : mAppPrefs.entrySet()) {
            entry.getValue().setSummary(modeLabel(modeOf(entry.getKey())));
        }
    }

    /** 查询带 LAUNCHER 入口的可启动应用，按应用名排序（每包只保留一项）。 */
    private static List<AppEntry> loadApps(@NonNull Context context) {
        final List<AppEntry> apps = new ArrayList<>();
        final PackageManager pm = context.getPackageManager();
        if (pm == null) {
            return apps;
        }
        final List<ResolveInfo> infos;
        try {
            infos = pm.queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        } catch (RuntimeException e) {
            Log.w(TAG, "queryIntentActivities failed", e);
            return apps;
        }
        if (infos == null) {
            return apps;
        }
        final Map<String, AppEntry> byPackage = new LinkedHashMap<>();
        for (ResolveInfo info : infos) {
            if (info == null || info.activityInfo == null) {
                continue;
            }
            final String pkg = info.activityInfo.packageName;
            if (TextUtils.isEmpty(pkg) || pkg.equals(context.getPackageName())
                    || byPackage.containsKey(pkg)) {
                continue;
            }
            CharSequence labelChars = null;
            try {
                labelChars = info.loadLabel(pm);
            } catch (RuntimeException e) {
                // 用包名兜底
            }
            String label = labelChars == null ? "" : labelChars.toString().trim();
            if (label.isEmpty()) {
                label = pkg;
            }
            Drawable icon = null;
            try {
                icon = info.loadIcon(pm);
            } catch (RuntimeException e) {
                // 无图标时仍显示该行
            }
            byPackage.put(pkg, new AppEntry(pkg, label, icon));
        }
        apps.addAll(byPackage.values());
        final Collator collator = Collator.getInstance();
        Collections.sort(apps, (a, b) -> {
            final int result = collator.compare(a.label, b.label);
            return result != 0 ? result : a.label.compareToIgnoreCase(b.label);
        });
        return apps;
    }

    // ---------------------------------------------------------------------------------------
    // 模式读写 / 对话框
    // ---------------------------------------------------------------------------------------

    private int modeOf(@NonNull String packageName) {
        final Integer value = mOverrides.get(packageName);
        if (value == null) {
            return ParallelViewStore.MODE_NATIVE;
        }
        final int mode = value;
        if (mode < ParallelViewStore.MODE_NATIVE || mode > ParallelViewStore.MODE_PARALLEL_VIEW) {
            return ParallelViewStore.MODE_NATIVE;
        }
        return mode;
    }

    private String modeLabel(int mode) {
        switch (mode) {
            case ParallelViewStore.MODE_FORCE_LANDSCAPE:
                return getString(R.string.mode_force_landscape_title);
            case ParallelViewStore.MODE_PARALLEL_VIEW:
                return getString(R.string.mode_parallel_view_title);
            case ParallelViewStore.MODE_NATIVE:
            default:
                return getString(R.string.mode_native_title);
        }
    }

    /**
     * 对话框主题上下文：页面主题是 SettingsLib Expressive（平台主题链，只定义平台属性，不含
     * Material 属性），MaterialAlertDialogBuilder 直接使用页面 Context 在解析 Material 属性时会出问题；
     * 用 Material 3 Expressive 主题包一层 ContextThemeWrapper 并套用动态取色 overlay，
     * 让对话框随系统深浅色 / 动态取色，与页面观感一致（与 LedControl 相同做法）。
     */
    private Context dialogContext() {
        final Context themed = new ContextThemeWrapper(
                requireContext(), R.style.ParallelViewDialogTheme);
        return DynamicColors.wrapContextIfAvailable(themed);
    }

    private void showModeDialog(@NonNull AppEntry app) {
        if (!isAdded() || getContext() == null) {
            return;
        }
        final int current = modeOf(app.packageName);
        final String[] labels = new String[MODES.length];
        int checked = 0;
        for (int i = 0; i < MODES.length; i++) {
            labels[i] = modeLabel(MODES[i]);
            if (MODES[i] == current) {
                checked = i;
            }
        }
        new MaterialAlertDialogBuilder(dialogContext())
                .setTitle(app.label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    if (which >= 0 && which < MODES.length) {
                        applyMode(app.packageName, MODES[which]);
                    }
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** 写入单个应用的显示模式；成功后刷新该行（及全部行）摘要，失败则回读实际值并提示。 */
    private void applyMode(@NonNull String packageName, int mode) {
        final Context context = getContext();
        if (context == null) {
            return;
        }
        final ContentResolver resolver = context.getContentResolver();
        if (mode == ParallelViewStore.MODE_NATIVE) {
            mOverrides.remove(packageName);
        } else {
            mOverrides.put(packageName, mode);
        }
        if (!ParallelViewStore.save(resolver, mOverrides)) {
            reloadOverridesFromSettings(resolver);
            Toast.makeText(context, R.string.save_failed, Toast.LENGTH_SHORT).show();
        }
        updateRowSummaries();
    }

    private void showResetDialog() {
        if (!isAdded() || getContext() == null) {
            return;
        }
        new MaterialAlertDialogBuilder(dialogContext())
                .setTitle(R.string.reset_all_title)
                .setMessage(R.string.reset_all_message)
                .setPositiveButton(R.string.reset_all_confirm, (dialog, which) -> resetAll())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** 清空所有应用的单独设置（写空串），刷新各行摘要为「应用原生」。 */
    private void resetAll() {
        final Context context = getContext();
        if (context == null) {
            return;
        }
        final ContentResolver resolver = context.getContentResolver();
        mOverrides.clear();
        if (!ParallelViewStore.save(resolver, mOverrides)) {
            reloadOverridesFromSettings(resolver);
            Toast.makeText(context, R.string.save_failed, Toast.LENGTH_SHORT).show();
        }
        updateRowSummaries();
    }

    private void reloadOverridesFromSettings(@NonNull ContentResolver resolver) {
        mOverrides.clear();
        mOverrides.putAll(ParallelViewStore.load(resolver));
    }

    /** 应用列表条目：包名 + 显示名 + 图标。 */
    private static final class AppEntry {
        final String packageName;
        final String label;
        final Drawable icon;

        AppEntry(String packageName, String label, Drawable icon) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
        }
    }
}
