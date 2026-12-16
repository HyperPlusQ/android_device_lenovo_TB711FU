package com.lenovo.dolbysettings;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 开机/重装/解锁后再次恢复杜比状态（持久化应用 Application.onCreate 失败时的兜底；
 * audioserver 未就绪时 {@link DolbyKeeper#restoreAsync} 会重试约 20 秒）。
 */
public class DolbyBootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_USER_UNLOCKED.equals(action)) {
            DolbyKeeper.restoreAsync(context.getApplicationContext());
        }
    }
}
