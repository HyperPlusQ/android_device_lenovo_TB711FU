package com.lenovo.paralleltest;

import android.os.Bundle;
import android.view.View;

/**
 * 竖屏锁定页：manifest 中声明 android:screenOrientation="portrait"。
 * 用于验证「强制横屏 / 平行视窗」策略下显式锁定 portrait 的 Activity 是否仍能竖屏显示。
 */
public class PortraitLockActivity extends BaseInfoActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi(
                "PortraitLockActivity",
                "manifest 锁定 portrait（android:screenOrientation=\"portrait\"）",
                new String[] {
                        "返回",
                },
                new View.OnClickListener[] {
                        v -> finish(),
                },
                true);
    }
}
