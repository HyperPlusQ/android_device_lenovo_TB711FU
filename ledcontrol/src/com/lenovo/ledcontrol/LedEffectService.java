package com.lenovo.ledcontrol;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

/**
 * LED 灯效引擎的常驻后台服务（普通 started service，非前台服务、无常驻通知）。
 *
 * <p>为什么不需要前台服务：本应用是 persistent 系统特权应用（manifest
 * {@code android:persistent="true"}，位于 /system_ext/priv-app），进程由系统保活；
 * 且系统对 persistent 应用不施加后台启动限制。因此这里只保留一个普通 Service 来承载
 * 「引擎运行态」：onStartCommand → {@link LedEffectEngine#onServiceStarted()}（注册触发器
 * 监听并立即同步一次灯效）；onDestroy → {@link LedEffectEngine#onServiceStopped()}
 * （注销监听、关闭灯效）。
 *
 * <p>生命周期：{@link LedApplication}（进程启动）、{@link LedBootReceiver}
 * （开机 / 应用更新）、设置界面（用户打开主开关）调用 {@link #requestStart}；
 * 关闭主开关时 {@link LedEffectEngine#setConfig} 调用 {@link #requestStop}。
 * 返回 {@link #START_STICKY}，若服务被异常回收会自动重建。
 */
public final class LedEffectService extends Service {
    private static final String TAG = "LedEffectService";

    private LedEffectEngine mEngine;

    /** 请求启动引擎服务（幂等；已运行则仅触发一次重新协调）。 */
    static void requestStart(Context context) {
        if (context == null) {
            return;
        }
        try {
            context.startService(new Intent(context, LedEffectService.class));
        } catch (Throwable t) {
            Log.w(TAG, "requestStart failed", t);
        }
    }

    /** 请求停止引擎服务（onDestroy 会关闭灯效并注销所有监听）。 */
    static void requestStop(Context context) {
        if (context == null) {
            return;
        }
        try {
            context.stopService(new Intent(context, LedEffectService.class));
        } catch (Throwable t) {
            Log.w(TAG, "requestStop failed", t);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mEngine = LedEffectEngine.get(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (mEngine != null) {
            mEngine.onServiceStarted();
        }
        // 被系统回收后自动重建（null intent）；配置与触发状态从 SharedPreferences/运行时重新获取
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (mEngine != null) {
            mEngine.onServiceStopped();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
