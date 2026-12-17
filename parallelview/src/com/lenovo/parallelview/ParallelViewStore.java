package com.lenovo.parallelview;

import android.content.ContentResolver;
import android.provider.Settings;
import android.util.Log;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 平行视窗每个应用的显示模式存储（Settings.Secure 的 {@code parallel_view_modes} 键）。
 *
 * <p>值格式：{@code pkg=mode;pkg=mode;}（分号分隔、无空格；没有记录的包视为 1）。
 * mode：{@link #MODE_NATIVE}=1 应用原生（默认，不写入 map）、{@link #MODE_FORCE_LANDSCAPE}=2
 * 强制横屏、{@link #MODE_PARALLEL_VIEW}=3 平行视窗。framework 侧读取同一个键与格式。
 *
 * <p>解析容错：空 token、缺少 {@code =}、包名为空、mode 非数字或不在 1..3 内、以及重复包名
 * （后者覆盖前者）都安全处理；未知 mode 直接忽略。序列化时按包名排序，只输出 2/3 档，
 * 全部为默认时写空串。
 */
final class ParallelViewStore {

    private static final String TAG = "ParallelViewStore";

    /** Settings.Secure 键：与 framework 约定一致，勿改。 */
    static final String SETTING_KEY = "parallel_view_modes";

    /** 显示模式：1=应用原生（默认）、2=强制横屏、3=平行视窗。 */
    static final int MODE_NATIVE = 1;
    static final int MODE_FORCE_LANDSCAPE = 2;
    static final int MODE_PARALLEL_VIEW = 3;

    private ParallelViewStore() {
    }

    /** 从 Settings.Secure 读取并解析；读取失败按空表处理（全部应用原生）。 */
    static Map<String, Integer> load(ContentResolver resolver) {
        final String raw;
        try {
            raw = Settings.Secure.getString(resolver, SETTING_KEY);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to read " + SETTING_KEY, e);
            return new LinkedHashMap<>();
        }
        return parse(raw);
    }

    /** 解析 {@code pkg=mode;...}，返回只包含非默认（2/3）项的 map（保持读入顺序）。 */
    static Map<String, Integer> parse(String raw) {
        final Map<String, Integer> result = new LinkedHashMap<>();
        if (raw == null) {
            return result;
        }
        for (String token : raw.split(";")) {
            final String item = token.trim();
            if (item.isEmpty()) {
                continue;
            }
            final int eq = item.indexOf('=');
            if (eq <= 0 || eq == item.length() - 1) {
                continue;
            }
            final String pkg = item.substring(0, eq).trim();
            if (pkg.isEmpty() || pkg.contains("=")) {
                continue;
            }
            final String modeText = item.substring(eq + 1).trim();
            final int mode;
            try {
                mode = Integer.parseInt(modeText);
            } catch (NumberFormatException e) {
                continue;
            }
            if (mode < MODE_NATIVE || mode > MODE_PARALLEL_VIEW) {
                // 未知 mode：忽略
                continue;
            }
            if (mode == MODE_NATIVE) {
                // 1 即默认值，不保留覆盖项
                result.remove(pkg);
            } else {
                result.put(pkg, mode);
            }
        }
        return result;
    }

    /** 序列化为 {@code pkg=mode;}：按包名排序、无空格、只输出 2/3 档；无覆盖时为空串。 */
    static String serialize(Map<String, Integer> modes) {
        if (modes == null || modes.isEmpty()) {
            return "";
        }
        final StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> entry : new TreeMap<>(modes).entrySet()) {
            final String pkg = entry.getKey();
            final Integer modeObj = entry.getValue();
            if (pkg == null || pkg.isEmpty() || pkg.contains(";") || pkg.contains("=")) {
                continue;
            }
            final int mode = modeObj == null ? MODE_NATIVE : modeObj;
            if (mode < MODE_FORCE_LANDSCAPE || mode > MODE_PARALLEL_VIEW) {
                continue;
            }
            sb.append(pkg).append('=').append(mode).append(';');
        }
        return sb.toString();
    }

    /** 写入 Settings.Secure；返回是否成功（异常按失败处理）。 */
    static boolean save(ContentResolver resolver, Map<String, Integer> modes) {
        final String value = serialize(modes);
        try {
            return Settings.Secure.putString(resolver, SETTING_KEY, value);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to write " + SETTING_KEY, e);
            return false;
        }
    }
}
