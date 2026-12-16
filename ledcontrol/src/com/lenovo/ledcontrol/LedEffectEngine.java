package com.lenovo.ledcontrol;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.Notification;
import android.app.TaskStackListener;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.LedEffectManager;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * LED 触发器引擎（进程内单例）。
 *
 * <p>职责：
 * <ul>
 *   <li>维护运行时环境：媒体播放状态（AudioManager）、充电状态（ACTION_BATTERY_CHANGED）、
 *       前台应用（TaskStackListener + ActivityTaskManager.getTasks）、活动通知（NLS 回调）。</li>
 *   <li>按优先级 手动 &gt; 音乐 &gt; 应用状态 &gt; 通知 &gt; 充电 &gt; 常亮 选出当前触发器；</li>
 *   <li>把触发器的效果通过 {@link LedEffectManager} 下发到系统桥接（先 stop 旧效果，再 start 新效果；
 *       音乐律动类样式随后下发 audioConfig）；</li>
 *   <li>对切换做去抖与快照去重，避免频繁重启灯效。</li>
 * </ul>
 *
 * <p>所有对外的回调/更新都在主线程执行；NLS 与 TaskStackListener 的 binder 线程回调会先 post 到主线程。
 * 灯光状态只由 {@link LedEffectService} 的生命周期驱动：服务启动 → 开始监听并立即同步一次；服务停止 → 停止监听并关闭灯效。
 */
public final class LedEffectEngine {
    private static final String TAG = "LedEffectEngine";

    /** 引擎状态变化（配置、运行时环境、已下发效果、服务状态）时回调，始终在主线程。 */
    public interface Listener {
        void onEngineStateChanged();
    }

    private static final String PERM_REAL_GET_TASKS = "android.permission.REAL_GET_TASKS";

    /** 触发/环境变化后合并到一次 reconcile 的延迟。 */
    private static final long RECONCILE_DELAY_MS = 220;
    /** 音乐开始后的确认延迟（过滤短暂提示音）。 */
    private static final long MUSIC_START_DELAY_MS = 250;
    /** 音乐停止后的确认延迟（切歌/暂停抖动）。 */
    private static final long MUSIC_STOP_DELAY_MS = 700;
    /** 前台应用变化的合并延迟。 */
    private static final long FG_REFRESH_DELAY_MS = 80;
    /** 通知过期清理间隔。 */
    private static final long NOTIF_PRUNE_INTERVAL_MS = 500;

    private static LedEffectEngine sInstance;

    public static synchronized LedEffectEngine get(Context context) {
        if (sInstance == null) {
            sInstance = new LedEffectEngine(context.getApplicationContext());
        }
        return sInstance;
    }

    private final Context mApp;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final LedEffectManager mLed;
    private final ArrayList<Listener> mListeners = new ArrayList<>();

    private LedConfig mConfig;

    // ---- 服务/监听状态
    private boolean mServiceActive;
    private boolean mMonitorsStarted;

    // ---- 运行时环境
    private AudioManager mAudioManager;
    private boolean mMusicPlaying;
    private boolean mMusicPending;
    private String mForegroundPackage;
    private boolean mAppMonitorOk;
    private boolean mCharging;
    private boolean mNlsConnected;
    private final HashMap<String, Long> mNotifications = new HashMap<>();
    private boolean mPruneScheduled;

    // ---- 已下发到 HAL 的效果快照
    private boolean mEffectStarted;
    private String mAppliedSignature = "";
    private String mAppliedTrigger = "";
    private String mAppliedDesc = "";

    // ---- 去抖句柄
    private boolean mReconcileScheduled;

    private LedEffectEngine(Context app) {
        mApp = app;
        LedEffectManager led = null;
        try {
            led = new LedEffectManager(app);
        } catch (Throwable e) {
            // 桥接未就绪/隐藏 API 被拦时保持可降级：所有调用都按"HAL 不可用"处理
            Log.w(TAG, "LedEffectManager unavailable", e);
        }
        mLed = led;
        mConfig = LedConfig.load(app);
    }

    // ================================================================ 监听器

    public void addListener(Listener l) {
        if (l != null && !mListeners.contains(l)) {
            mListeners.add(l);
        }
    }

    public void removeListener(Listener l) {
        mListeners.remove(l);
    }

    private void notifyState() {
        if (mListeners.isEmpty()) {
            return;
        }
        ArrayList<Listener> copy = new ArrayList<>(mListeners);
        for (Listener l : copy) {
            try {
                l.onEngineStateChanged();
            } catch (Throwable t) {
                Log.w(TAG, "engine listener failed", t);
            }
        }
    }

    // ================================================================ 配置

    public LedConfig getConfig() {
        return mConfig;
    }

    /**
     * 应用新配置：持久化 → 主开关开则确保服务运行并重新协调；关则停服务并立即关闭灯效。
     * 由 UI 在任意配置变更或 onResume 时调用。
     */
    public void setConfig(LedConfig cfg) {
        if (cfg == null) {
            return;
        }
        mConfig = cfg;
        mConfig.sanitize();
        mConfig.save(mApp);
        if (mConfig.masterEnabled) {
            if (!mServiceActive) {
                LedEffectService.requestStart(mApp);
            } else {
                requestReconcile();
            }
        } else {
            if (mServiceActive) {
                LedEffectService.requestStop(mApp);
            }
            stopEffect();
        }
        notifyState();
    }

    // ================================================================ 服务生命周期

    /** 由 {@link LedEffectService#onStartCommand} 调用（主线程）。 */
    public void onServiceStarted() {
        if (mServiceActive) {
            requestReconcile();
            return;
        }
        mServiceActive = true;
        mConfig = LedConfig.load(mApp);
        mConfig.sanitize();
        startMonitors();
        reconcileNow();
        notifyState();
    }

    /** 由 {@link LedEffectService#onDestroy} 调用（主线程）。 */
    public void onServiceStopped() {
        if (!mServiceActive) {
            return;
        }
        mServiceActive = false;
        stopMonitors();
        stopEffect();
        notifyState();
    }

    // ================================================================ 运行时环境监听

    private void startMonitors() {
        if (mMonitorsStarted) {
            return;
        }
        mMonitorsStarted = true;

        // 1) 音乐：AudioPlaybackCallback（回调里重查 isMusicActive，避免依赖被匿名化的 AudioAttributes）
        try {
            mAudioManager = (AudioManager) mApp.getSystemService(Context.AUDIO_SERVICE);
            if (mAudioManager != null) {
                mAudioManager.registerAudioPlaybackCallback(mAudioCallback, mMain);
                boolean active = false;
                try {
                    active = mAudioManager.isMusicActive();
                } catch (Throwable ignore) {
                    // 忽略：按未播放处理
                }
                mMusicPending = active;
                mMusicPlaying = active;
            }
        } catch (Throwable t) {
            Log.w(TAG, "music monitor unavailable", t);
        }

        // 2) 充电：ACTION_BATTERY_CHANGED 以黏性广播返回当前状态
        try {
            Intent sticky = mApp.registerReceiver(mBatteryReceiver,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (sticky != null) {
                applyBattery(sticky, false);
            }
        } catch (Throwable t) {
            Log.w(TAG, "battery monitor unavailable", t);
        }

        // 3) 前台应用：TaskStackListener（需要 MANAGE_ACTIVITY_TASKS + REAL_GET_TASKS）
        startTaskMonitor();
    }

    private void stopMonitors() {
        if (!mMonitorsStarted) {
            return;
        }
        mMonitorsStarted = false;
        mMain.removeCallbacks(mMusicRunnable);
        mMain.removeCallbacks(mForegroundRunnable);
        mMain.removeCallbacks(mReconcileRunnable);
        mReconcileScheduled = false;
        mMain.removeCallbacks(mPruneRunnable);
        mPruneScheduled = false;
        try {
            if (mAudioManager != null) {
                mAudioManager.unregisterAudioPlaybackCallback(mAudioCallback);
            }
        } catch (Throwable ignore) {
            // 忽略
        }
        mAudioManager = null;
        try {
            mApp.unregisterReceiver(mBatteryReceiver);
        } catch (Throwable ignore) {
            // 忽略
        }
        try {
            ActivityTaskManager.getInstance().unregisterTaskStackListener(mTaskListener);
        } catch (Throwable ignore) {
            // 忽略
        }
        mMusicPlaying = false;
        mMusicPending = false;
        mForegroundPackage = null;
        mAppMonitorOk = false;
        mCharging = false;
        mNotifications.clear();
    }

    // ---------------------------------------------------------------- 音乐

    private final AudioManager.AudioPlaybackCallback mAudioCallback =
            new AudioManager.AudioPlaybackCallback() {
                @Override
                public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) {
                    boolean active;
                    try {
                        active = mAudioManager != null && mAudioManager.isMusicActive();
                    } catch (Throwable t) {
                        active = false;
                    }
                    onMusicActiveChanged(active);
                }
            };

    private void onMusicActiveChanged(boolean active) {
        if (!mMonitorsStarted || active == mMusicPending) {
            return;
        }
        mMusicPending = active;
        mMain.removeCallbacks(mMusicRunnable);
        if (mMusicPlaying == active) {
            return;
        }
        mMain.postDelayed(mMusicRunnable, active ? MUSIC_START_DELAY_MS : MUSIC_STOP_DELAY_MS);
    }

    private final Runnable mMusicRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mMonitorsStarted || mMusicPlaying == mMusicPending) {
                return;
            }
            mMusicPlaying = mMusicPending;
            notifyState();
            requestReconcile();
        }
    };

    // ---------------------------------------------------------------- 充电

    private final BroadcastReceiver mBatteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                return;
            }
            applyBattery(intent, true);
        }
    };

    private void applyBattery(Intent intent, boolean live) {
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        int plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        boolean charging = plugged != 0
                && (status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL);
        if (charging == mCharging) {
            return;
        }
        mCharging = charging;
        notifyState();
        if (live) {
            requestReconcile();
        }
    }

    // ---------------------------------------------------------------- 前台应用

    private final TaskStackListener mTaskListener = new TaskStackListener() {
        @Override
        public void onTaskStackChanged() {
            scheduleForegroundRefresh();
        }

        @Override
        public void onTaskFocusChanged(int taskId, boolean focused) {
            if (focused) {
                scheduleForegroundRefresh();
            }
        }
    };

    private final Runnable mForegroundRunnable = new Runnable() {
        @Override
        public void run() {
            refreshForegroundNow();
        }
    };

    private void scheduleForegroundRefresh() {
        mMain.removeCallbacks(mForegroundRunnable);
        mMain.postDelayed(mForegroundRunnable, FG_REFRESH_DELAY_MS);
    }

    private void startTaskMonitor() {
        mAppMonitorOk = false;
        try {
            if (mApp.checkSelfPermission(PERM_REAL_GET_TASKS) != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "REAL_GET_TASKS not granted; app-state trigger disabled");
                return;
            }
            ActivityTaskManager atm = ActivityTaskManager.getInstance();
            if (atm == null) {
                Log.w(TAG, "ActivityTaskManager unavailable; app-state trigger disabled");
                return;
            }
            atm.registerTaskStackListener(mTaskListener);
            mAppMonitorOk = true;
            refreshForegroundNow();
        } catch (Throwable t) {
            mAppMonitorOk = false;
            Log.w(TAG, "task listener unavailable; app-state trigger disabled", t);
        }
    }

    /** 读取当前前台任务栈顶 Activity 的包名（主线程）。 */
    private void refreshForegroundNow() {
        if (!mMonitorsStarted) {
            return;
        }
        String pkg = null;
        try {
            ActivityTaskManager atm = ActivityTaskManager.getInstance();
            if (atm != null) {
                List<ActivityManager.RunningTaskInfo> tasks = atm.getTasks(1);
                if (tasks != null && !tasks.isEmpty()) {
                    ActivityManager.RunningTaskInfo info = tasks.get(0);
                    ComponentName cn = info.topActivity != null ? info.topActivity : info.baseActivity;
                    if (cn != null) {
                        pkg = cn.getPackageName();
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "getTasks failed", t);
        }
        boolean same = pkg == null ? mForegroundPackage == null : pkg.equals(mForegroundPackage);
        if (same) {
            return;
        }
        mForegroundPackage = pkg;
        notifyState();
        requestReconcile();
    }

    // ---------------------------------------------------------------- 通知（NLS 回调 → 主线程）

    public void onListenerConnected() {
        mMain.post(new Runnable() {
            @Override
            public void run() {
                mNlsConnected = true;
                notifyState();
            }
        });
    }

    public void onListenerDisconnected() {
        mMain.post(new Runnable() {
            @Override
            public void run() {
                mNlsConnected = false;
                mNotifications.clear();
                notifyState();
                if (mMonitorsStarted) {
                    requestReconcile();
                }
            }
        });
    }

    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) {
            return;
        }
        String pkg = sbn.getPackageName();
        if (pkg == null || pkg.equals(mApp.getPackageName())) {
            return;
        }
        Notification n = sbn.getNotification();
        if (n != null) {
            if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) {
                return; // 常驻通知（前台服务/进度等）不触发
            }
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
                return; // 通知组摘要不重复触发
            }
        }
        final String key = notificationKey(sbn);
        mMain.post(new Runnable() {
            @Override
            public void run() {
                addNotification(key);
            }
        });
    }

    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null) {
            return;
        }
        final String key = notificationKey(sbn);
        mMain.post(new Runnable() {
            @Override
            public void run() {
                boolean removed = mNotifications.remove(key) != null;
                if (removed) {
                    notifyState();
                    if (mMonitorsStarted) {
                        requestReconcile();
                    }
                }
            }
        });
    }

    private String notificationKey(StatusBarNotification sbn) {
        String key = sbn.getKey();
        if (key != null && !key.isEmpty()) {
            return key;
        }
        return sbn.getPackageName() + "/" + sbn.getId() + "/" + sbn.getTag();
    }

    private void addNotification(String key) {
        int timeout = 8;
        LedConfig.Trigger t = mConfig == null ? null : mConfig.get(LedConfig.KEY_NOTIFICATION);
        if (t != null) {
            timeout = t.notifTimeoutSec;
        }
        timeout = Math.max(1, Math.min(300, timeout));
        mNotifications.put(key, SystemClock.uptimeMillis() + timeout * 1000L);
        schedulePrune();
        notifyState();
        if (mMonitorsStarted) {
            requestReconcile();
        }
    }

    private void schedulePrune() {
        if (mPruneScheduled || mNotifications.isEmpty()) {
            return;
        }
        mPruneScheduled = true;
        mMain.postDelayed(mPruneRunnable, NOTIF_PRUNE_INTERVAL_MS);
    }

    private final Runnable mPruneRunnable = new Runnable() {
        @Override
        public void run() {
            mPruneScheduled = false;
            boolean changed = pruneNotifications();
            if (changed) {
                notifyState();
                if (mMonitorsStarted) {
                    requestReconcile();
                }
            }
            schedulePrune();
        }
    };

    private boolean pruneNotifications() {
        long now = SystemClock.uptimeMillis();
        boolean changed = false;
        Iterator<Map.Entry<String, Long>> it = mNotifications.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Long> e = it.next();
            if (e.getValue() <= now) {
                it.remove();
                changed = true;
            }
        }
        return changed;
    }

    // ================================================================ 触发器选择与下发（主线程）

    private void requestReconcile() {
        if (!mServiceActive || mReconcileScheduled) {
            return;
        }
        mReconcileScheduled = true;
        mMain.postDelayed(mReconcileRunnable, RECONCILE_DELAY_MS);
    }

    private final Runnable mReconcileRunnable = new Runnable() {
        @Override
        public void run() {
            mReconcileScheduled = false;
            reconcileNow();
        }
    };

    private void reconcileNow() {
        if (!mServiceActive) {
            return;
        }
        LedConfig.Trigger active = pickActiveTrigger();
        if (active == null) {
            stopEffect();
        } else {
            applyTrigger(active);
        }
    }

    /** 按固定优先级选取当前生效触发器；返回 null 表示无（待机）。 */
    private LedConfig.Trigger pickActiveTrigger() {
        if (mConfig == null || !mConfig.masterEnabled) {
            return null;
        }
        LedConfig.Trigger t = mConfig.get(LedConfig.KEY_MANUAL);
        if (t != null && t.enabled) {
            return t;
        }
        t = mConfig.get(LedConfig.KEY_MUSIC);
        if (t != null && t.enabled && mMusicPlaying) {
            return t;
        }
        t = mConfig.get(LedConfig.KEY_APP);
        if (t != null && t.enabled && mForegroundPackage != null
                && !t.appPackage.isEmpty() && t.appPackage.equals(mForegroundPackage)) {
            return t;
        }
        t = mConfig.get(LedConfig.KEY_NOTIFICATION);
        if (t != null && t.enabled && hasActiveNotification()) {
            return t;
        }
        t = mConfig.get(LedConfig.KEY_CHARGING);
        if (t != null && t.enabled && mCharging) {
            return t;
        }
        t = mConfig.get(LedConfig.KEY_ALWAYS_ON);
        if (t != null && t.enabled) {
            return t;
        }
        return null;
    }

    private void applyTrigger(LedConfig.Trigger t) {
        String[] colors = t.colors.toArray(new String[0]);
        int brightness = clamp(t.brightness, 0, 255);
        int direction = clamp(t.direction, 0, 2);
        int speed = clamp(t.speed, 0, 10);
        int[] audioPara = buildAudioPara(t);
        String desc = describeEffect(t);
        String signature = t.style + "|" + join(colors, ",") + "|" + brightness + "|"
                + direction + "|" + speed + "|"
                + (audioPara == null ? "-" : join(audioPara, ","));

        if (mEffectStarted && signature.equals(mAppliedSignature)) {
            // 灯效已一致：只更新描述，不重启灯效
            if (!t.key.equals(mAppliedTrigger) || !desc.equals(mAppliedDesc)) {
                mAppliedTrigger = t.key;
                mAppliedDesc = desc;
                notifyState();
            }
            return;
        }

        // 切换：先停止旧效果，再启动新效果
        if (mEffectStarted) {
            try {
                mLed.stop();
            } catch (Throwable e) {
                Log.w(TAG, "stop before start failed", e);
            }
        }
        boolean ok = false;
        try {
            ok = mLed.start(t.style, colors, brightness, direction, speed);
        } catch (Throwable e) {
            Log.w(TAG, "start failed", e);
        }
        if (ok && audioPara != null) {
            // 音频联动必须在 start 之后；仅 107/117 生效
            try {
                mLed.audioConfig(audioPara);
            } catch (Throwable e) {
                Log.w(TAG, "audioConfig failed", e);
            }
        }

        if (ok) {
            mEffectStarted = true;
            mAppliedSignature = signature;
            mAppliedTrigger = t.key;
            mAppliedDesc = desc;
        } else {
            mEffectStarted = false;
            mAppliedSignature = "";
            mAppliedTrigger = "";
            mAppliedDesc = "";
            Log.w(TAG, "LED start rejected: style=" + t.style + " colors=" + colors.length
                    + " brightness=" + brightness);
        }
        notifyState();
    }

    private void stopEffect() {
        boolean wasStarted = mEffectStarted;
        boolean hadTrigger = !mAppliedTrigger.isEmpty() || !mAppliedDesc.isEmpty();
        mEffectStarted = false;
        mAppliedSignature = "";
        mAppliedTrigger = "";
        mAppliedDesc = "";
        if (wasStarted || hadTrigger) {
            try {
                mLed.stop();
            } catch (Throwable e) {
                Log.w(TAG, "stop failed", e);
            }
            notifyState();
        }
    }

    /** 音乐律动类样式：耳机模式 {20}；否则按媒体音量映射到 0..20（{volume}）。 */
    private int[] buildAudioPara(LedConfig.Trigger t) {
        if (!LedConfig.isMusicStyle(t.style)) {
            return null;
        }
        if (t.audioMode == 1) {
            return new int[] { LedEffectManager.AUDIO_HEADSET };
        }
        int vol = 0;
        int max = 15;
        try {
            if (mAudioManager == null) {
                mAudioManager = (AudioManager) mApp.getSystemService(Context.AUDIO_SERVICE);
            }
            if (mAudioManager != null) {
                vol = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                max = mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            }
        } catch (Throwable e) {
            Log.w(TAG, "read media volume failed", e);
        }
        if (max <= 0) {
            max = 15;
        }
        int para = Math.round(vol * 20f / max);
        return new int[] { clamp(para, 0, 20) };
    }

    /** 生成灯效描述：`样式 · 颜色… · 亮度`（与 R.array.style_names / brightness_names 对齐）。 */
    public String describeEffect(LedConfig.Trigger t) {
        if (t == null) {
            return "";
        }
        String[] styleNames = mApp.getResources().getStringArray(R.array.style_names);
        String[] brightNames = mApp.getResources().getStringArray(R.array.brightness_names);
        int si = LedConfig.styleIndex(t.style);
        int bi = LedConfig.brightnessIndex(t.brightness);
        String styleName = (si >= 0 && si < styleNames.length)
                ? styleNames[si] : String.valueOf(t.style);
        String brightName = (bi >= 0 && bi < brightNames.length)
                ? brightNames[bi] : String.valueOf(t.brightness);
        return mApp.getString(R.string.effect_desc_fmt, styleName,
                join(t.colors, " "), brightName);
    }

    // ================================================================ 状态查询（供 UI/通知使用）

    public boolean isServiceActive() {
        return mServiceActive;
    }

    public boolean isHalAvailable() {
        if (mLed == null) {
            return false;
        }
        try {
            return mLed.isAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean isMusicPlaying() {
        return mMusicPlaying;
    }

    public String getForegroundPackage() {
        return mForegroundPackage;
    }

    public boolean isAppMonitorOk() {
        return mAppMonitorOk;
    }

    public boolean isCharging() {
        return mCharging;
    }

    public boolean hasActiveNotification() {
        pruneNotifications();
        return !mNotifications.isEmpty();
    }

    public boolean isNlsConnected() {
        return mNlsConnected;
    }

    /** 当前生效触发器 key；null 表示待机。 */
    public String getActiveTriggerKey() {
        return mAppliedTrigger.isEmpty() ? null : mAppliedTrigger;
    }

    /** 当前生效效果描述；空串表示无效果。 */
    public String getAppliedDescription() {
        return mAppliedDesc;
    }

    public boolean isEffectStarted() {
        return mEffectStarted;
    }

    // ================================================================ 小工具

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static String join(String[] values, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(sep);
            }
            sb.append(values[i]);
        }
        return sb.toString();
    }

    private static String join(List<String> values, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(sep);
            }
            sb.append(values.get(i));
        }
        return sb.toString();
    }

    private static String join(int[] values, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(sep);
            }
            sb.append(values[i]);
        }
        return sb.toString();
    }
}
