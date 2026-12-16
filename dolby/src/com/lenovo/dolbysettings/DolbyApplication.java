package com.lenovo.dolbysettings;

import android.app.Application;

/**
 * 常驻进程入口（manifest 中 android:persistent="true"）：启动时注册输出路由/游戏音频监听，
 * 并异步恢复杜比效果，使开机后无需打开设置页，杜比开关/场景/自定义参数就按上次保存的状态生效。
 */
public class DolbyApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        DolbyKeeper.registerEnv(this);
        DolbyKeeper.restoreAsync(this);
    }
}
