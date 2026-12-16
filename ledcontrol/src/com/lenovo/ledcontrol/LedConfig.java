package com.lenovo.ledcontrol;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.LedEffectManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 配置模型：主开关 + 6 个 LED 触发器（手动 / 音乐 / 应用状态 / 通知 / 充电 / 常亮）。
 * 每个触发器包含公共参数（样式、颜色、亮度、方向、速度）与专属参数
 * （音乐联动模式、通知点亮时长、目标应用包名）。
 *
 * <p>持久化到 SharedPreferences（每个触发器一个 JSON 字符串），升级/损坏时自动回退到默认值。
 */
public final class LedConfig {
    private static final String PREFS = "led_control";
    private static final String KEY_MASTER = "master_enabled";
    private static final String KEY_TRIGGER_PREFIX = "trigger_";

    public static final String KEY_MANUAL = "manual";
    public static final String KEY_MUSIC = "music";
    public static final String KEY_APP = "app";
    public static final String KEY_NOTIFICATION = "notification";
    public static final String KEY_CHARGING = "charging";
    public static final String KEY_ALWAYS_ON = "always_on";

    /** 触发器顺序即优先级（高 → 低）。 */
    public static final String[] TRIGGER_KEYS = {
            KEY_MANUAL, KEY_MUSIC, KEY_APP, KEY_NOTIFICATION, KEY_CHARGING, KEY_ALWAYS_ON
    };

    /**
     * HAL 支持、但 stock 含义未知的样式编号（audit-led.md：合法区间 101..204，写寄存器成功）：
     * 201 对 direction 敏感，204 对 speed 敏感，111 对二者不敏感。
     * 直接用数值透传给桥接（不依赖桥接内部常量命名）；样式名/颜色/亮度等参数照常下发。
     */
    public static final int HAL_STYLE_201 = 201;
    public static final int HAL_STYLE_204 = 204;
    public static final int HAL_STYLE_111 = 111;

    /** UI 可选灯效样式（与 R.array.style_names 顺序严格对齐）。 */
    public static final int[] UI_STYLES = {
            LedEffectManager.STYLE_STEADY_ON,        // 常亮
            LedEffectManager.STYLE_BREATHE,          // 呼吸
            LedEffectManager.STYLE_FLOWING,          // 流光
            LedEffectManager.STYLE_COLOR_CHANGE,     // 颜色渐变
            LedEffectManager.STYLE_COLOR_PULSE,      // 呼吸变色
            LedEffectManager.STYLE_SPIRAL_RAINBOW,   // 彩虹螺旋
            LedEffectManager.STYLE_FLASH,            // 闪烁
            LedEffectManager.STYLE_DYNAMIC,          // 动态
            LedEffectManager.STYLE_RHYTHM,           // 音乐律动
            LedEffectManager.STYLE_RHYTHM_TWO,       // 音乐律动 II
            LedEffectManager.STYLE_CHARGE_PERCENTAGE,// 充电进度
            HAL_STYLE_201,                           // HAL 扩展：方向敏感（audit-led.md）
            HAL_STYLE_204,                           // HAL 扩展：速度敏感（audit-led.md）
            HAL_STYLE_111,                           // HAL 扩展：保留样式（audit-led.md）
    };

    /** UI 可选亮度档位（与 R.array.brightness_names 顺序严格对齐；仅这 4 档会实际改变硬件寄存器）。 */
    public static final int[] UI_BRIGHTNESS = {
            LedEffectManager.BRIGHTNESS_DIM,
            LedEffectManager.BRIGHTNESS_LOW,
            LedEffectManager.BRIGHTNESS_MED,
            LedEffectManager.BRIGHTNESS_HIGH,
    };

    /** UI 可选方向（与 R.array.direction_names 对齐；仅 101/201 等样式对方向敏感）。 */
    public static final int[] UI_DIRECTIONS = { 0, 1, 2 };

    /** UI 可选音乐联动模式（与 R.array.audio_mode_names 对齐）。 */
    public static final int[] UI_AUDIO_MODES = { 0, 1 }; // 0=跟随媒体音量(0..20)，1=耳机模式(20)

    /** UI 可选通知点亮时长（秒，与 R.array.notif_timeout_names 对齐）。 */
    public static final int[] UI_NOTIF_TIMEOUTS = { 5, 8, 10, 15, 30, 60 };

    public boolean masterEnabled = true;
    public final List<Trigger> triggers = new ArrayList<>();

    public LedConfig() {
        triggers.add(new Trigger(KEY_MANUAL, LedEffectManager.STYLE_STEADY_ON, 120, "#FF0000"));
        triggers.add(new Trigger(KEY_MUSIC, LedEffectManager.STYLE_RHYTHM, 120, "#FF00FF"));
        triggers.add(new Trigger(KEY_APP, LedEffectManager.STYLE_STEADY_ON, 120, "#00FF00"));
        triggers.add(new Trigger(KEY_NOTIFICATION, LedEffectManager.STYLE_FLASH, 120, "#00FF00"));
        triggers.add(new Trigger(KEY_CHARGING, LedEffectManager.STYLE_CHARGE_PERCENTAGE, 120, "#00FF00"));
        triggers.add(new Trigger(KEY_ALWAYS_ON, LedEffectManager.STYLE_STEADY_ON, 80, "#FF0000"));
    }

    public Trigger get(String key) {
        for (Trigger t : triggers) {
            if (t.key.equals(key)) {
                return t;
            }
        }
        return null;
    }

    public void sanitize() {
        for (Trigger t : triggers) {
            t.sanitize();
        }
    }

    // ---------------------------------------------------------------- 持久化

    public static LedConfig load(Context context) {
        SharedPreferences sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        LedConfig cfg = new LedConfig();
        cfg.masterEnabled = sp.getBoolean(KEY_MASTER, true);
        for (int i = 0; i < cfg.triggers.size(); i++) {
            Trigger def = cfg.triggers.get(i);
            String raw = sp.getString(KEY_TRIGGER_PREFIX + def.key, null);
            if (raw == null || raw.isEmpty()) {
                continue;
            }
            try {
                Trigger loaded = Trigger.fromJson(def, new JSONObject(raw));
                cfg.triggers.set(i, loaded);
            } catch (JSONException e) {
                // 配置损坏：保留默认值
            }
        }
        cfg.sanitize();
        return cfg;
    }

    public void save(Context context) {
        SharedPreferences sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = sp.edit();
        ed.putBoolean(KEY_MASTER, masterEnabled);
        for (Trigger t : triggers) {
            ed.putString(KEY_TRIGGER_PREFIX + t.key, t.toJson().toString());
        }
        ed.apply();
    }

    // ---------------------------------------------------------------- 工具方法

    public static int styleIndex(int style) {
        return indexOf(UI_STYLES, style);
    }

    public static int brightnessIndex(int brightness) {
        return indexOf(UI_BRIGHTNESS, brightness);
    }

    public static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) {
                return i;
            }
        }
        return -1;
    }

    /** 音乐律动类样式（107/117）才接受 audioConfig 音频联动参数。 */
    public static boolean isMusicStyle(int style) {
        return style == LedEffectManager.STYLE_RHYTHM || style == LedEffectManager.STYLE_RHYTHM_TWO;
    }

    /**
     * 归一化颜色为 {@code #RRGGBB}（大写）。接受 #RRGGBB / RRGGBB / 0xRRGGBB；
     * 非法输入返回 null。（桥接层同样接受十进制，但统一用十六进制最直观。）
     */
    public static String normalizeColor(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (s.startsWith("#")) {
            s = s.substring(1);
        } else if (s.startsWith("0x") || s.startsWith("0X")) {
            s = s.substring(2);
        }
        if (s.length() != 6) {
            return null;
        }
        for (int i = 0; i < 6; i++) {
            char c = s.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) {
                return null;
            }
        }
        return "#" + s.toUpperCase(Locale.US);
    }

    // ---------------------------------------------------------------- 触发器

    public static final class Trigger {
        public final String key;
        final int defaultStyle;
        final int defaultBrightness;
        final String defaultColor;

        public boolean enabled = false;
        public int style;
        public final ArrayList<String> colors = new ArrayList<>();
        public int brightness;
        public int direction = 0;
        public int speed = 0;
        /** 0 = 跟随媒体音量(0..20)，1 = 耳机模式(20)；仅 107/117 生效。 */
        public int audioMode = 0;
        /** 通知消失后仍保持点亮的秒数（通知触发器）。 */
        public int notifTimeoutSec = 8;
        /** 目标应用包名（应用状态触发器）；空串表示未选择。 */
        public String appPackage = "";

        Trigger(String key, int defaultStyle, int defaultBrightness, String defaultColor) {
            this.key = key;
            this.defaultStyle = defaultStyle;
            this.defaultBrightness = defaultBrightness;
            this.defaultColor = defaultColor;
            this.style = defaultStyle;
            this.brightness = defaultBrightness;
            this.colors.add(defaultColor);
        }

        void sanitize() {
            if (styleIndex(style) < 0) {
                style = defaultStyle;
            }
            ArrayList<String> clean = new ArrayList<>();
            for (String c : colors) {
                String n = normalizeColor(c);
                if (n != null && !clean.contains(n)) {
                    clean.add(n);
                    if (clean.size() >= LedEffectManager.MAX_COLORS) {
                        break;
                    }
                }
            }
            colors.clear();
            colors.addAll(clean);
            if (colors.isEmpty()) {
                colors.add(defaultColor);
            }
            if (brightnessIndex(brightness) < 0) {
                brightness = defaultBrightness;
            }
            if (direction < 0 || direction > 2) {
                direction = 0;
            }
            if (speed < 0 || speed > 10) {
                speed = 0;
            }
            if (audioMode != 0 && audioMode != 1) {
                audioMode = 0;
            }
            if (indexOf(UI_NOTIF_TIMEOUTS, notifTimeoutSec) < 0) {
                notifTimeoutSec = 8;
            }
            if (appPackage == null) {
                appPackage = "";
            }
            appPackage = appPackage.trim();
            if (appPackage.indexOf('/') >= 0 || appPackage.indexOf(' ') >= 0) {
                appPackage = "";
            }
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("enabled", enabled);
                o.put("style", style);
                JSONArray arr = new JSONArray();
                for (String c : colors) {
                    arr.put(c);
                }
                o.put("colors", arr);
                o.put("brightness", brightness);
                o.put("direction", direction);
                o.put("speed", speed);
                o.put("audioMode", audioMode);
                o.put("notifTimeoutSec", notifTimeoutSec);
                o.put("appPackage", appPackage);
            } catch (JSONException ignored) {
                // 不会发生：key 均为常量、value 均为基础类型
            }
            return o;
        }

        static Trigger fromJson(Trigger def, JSONObject o) {
            Trigger t = new Trigger(def.key, def.defaultStyle, def.defaultBrightness, def.defaultColor);
            t.enabled = o.optBoolean("enabled", def.enabled);
            t.style = o.optInt("style", def.defaultStyle);
            t.brightness = o.optInt("brightness", def.defaultBrightness);
            t.direction = o.optInt("direction", 0);
            t.speed = o.optInt("speed", 0);
            t.audioMode = o.optInt("audioMode", 0);
            t.notifTimeoutSec = o.optInt("notifTimeoutSec", 8);
            t.appPackage = o.optString("appPackage", "");
            JSONArray arr = o.optJSONArray("colors");
            if (arr != null) {
                t.colors.clear();
                for (int i = 0; i < arr.length(); i++) {
                    t.colors.add(arr.optString(i, ""));
                }
            }
            return t;
        }
    }
}
