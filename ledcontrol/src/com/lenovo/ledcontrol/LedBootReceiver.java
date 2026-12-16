package com.lenovo.ledcontrol;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * 开机 / 应用更新后自动恢复 LED 引擎（普通后台服务，非前台服务、无常驻通知）。
 *
 * <p>本应用是 persistent 系统特权应用：进程由系统在开机解锁后拉起（{@link LedApplication}
 * 中也会按主开关自动 startService）。本接收器兜底处理：
 * <ul>
 *   <li>BOOT_COMPLETED：开机完成后再确认一次引擎已启动（startService 幂等）；</li>
 *   <li>MY_PACKAGE_REPLACED：应用升级替换后恢复引擎（升级会杀掉旧进程）。</li>
 * </ul>
 * 仅当主开关为开启状态时才拉起服务；主开关关闭时不占用任何常驻资源。
 */
public final class LedBootReceiver extends BroadcastReceiver {
    private static final String TAG = "LedBootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        try {
            LedConfig cfg = LedConfig.load(context);
            if (cfg.masterEnabled) {
                Log.i(TAG, "boot/update received (" + action + "), starting LED engine");
                LedEffectService.requestStart(context);
            } else {
                Log.i(TAG, "boot/update received (" + action + "), master switch off; not starting engine");
            }
        } catch (Throwable t) {
            Log.w(TAG, "boot receiver failed", t);
        }
    }
}
