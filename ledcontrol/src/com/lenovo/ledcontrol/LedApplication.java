package com.lenovo.ledcontrol;

import android.app.Application;
import android.app.NotificationManager;
import android.util.Log;

/**
 * 应用入口：进程启动时自动恢复 LED 引擎（替代前台服务）。
 *
 * <p>本应用在 manifest 中声明 {@code android:persistent="true"}（系统特权应用，安装于
 * /system_ext/priv-app）。系统会在开机解锁后主动拉起进程，进程存活期间不会被常规的低内存
 * 回收杀掉；{@link #onCreate()} 里直接 {@code startService} 启动 {@link LedEffectService}，
 * 因 persistent 应用在 {@code ActivityManagerService.appServicesRestrictedInBackgroundLOSP}
 * 中直接返回 {@code APP_START_MODE_NORMAL}，后台启动限制不适用（无需前台服务/常驻通知）。
 *
 * <p>覆盖场景：开机（persistent 进程 + BOOT_COMPLETED 接收器）、应用升级
 * （MY_PACKAGE_REPLACED 接收器 / 进程重启）、被异常杀死后再次拉起（如用户打开设置页）。
 * 仅当主开关为开启状态时才启动引擎；主开关关闭时不占用任何常驻资源。
 *
 * <p>兼容清理：v2.0 曾使用前台服务并创建通知渠道 {@code led_effect_engine}；v2.1 起不再使用通知，
 * 升级安装时在此删除遗留渠道（删除自身渠道无需 POST_NOTIFICATIONS 权限），避免「通知设置」里残留。
 */
public final class LedApplication extends Application {
    private static final String TAG = "LedApplication";
    /** v2.0 前台服务通知渠道 id；v2.1 已移除通知，仅用于升级清理。 */
    private static final String LEGACY_CHANNEL_ID = "led_effect_engine";

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.deleteNotificationChannel(LEGACY_CHANNEL_ID);
            }
        } catch (Throwable t) {
            Log.w(TAG, "legacy notification channel cleanup failed", t);
        }
        try {
            LedConfig cfg = LedConfig.load(this);
            if (cfg.masterEnabled) {
                Log.i(TAG, "process start: master switch on, starting LED engine");
                LedEffectService.requestStart(this);
            } else {
                Log.i(TAG, "process start: master switch off, engine not started");
            }
        } catch (Throwable t) {
            Log.w(TAG, "auto-start LED engine failed", t);
        }
    }
}
