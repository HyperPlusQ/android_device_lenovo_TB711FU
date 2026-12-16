package com.lenovo.ledcontrol;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * 通知触发器入口：把系统通知事件转交 {@link LedEffectEngine}。
 *
 * <p>只负责监听与转发；是否点亮、用哪种效果由引擎按配置与优先级决定。
 * 需用户在系统“通知使用权”中授权本应用（设置界面提供跳转入口）。
 */
public final class LedNotificationListener extends NotificationListenerService {

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        LedEffectEngine.get(this).onListenerConnected();
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        LedEffectEngine.get(this).onListenerDisconnected();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) {
            return;
        }
        LedEffectEngine.get(this).onNotificationPosted(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null) {
            return;
        }
        LedEffectEngine.get(this).onNotificationRemoved(sbn);
    }
}
