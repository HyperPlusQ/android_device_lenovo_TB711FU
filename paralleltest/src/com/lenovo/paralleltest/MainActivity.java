package com.lenovo.paralleltest;

import android.os.Bundle;
import android.view.View;

/** 入口页：四个按钮分别进入 Second / Third / Detail / PortraitLock。按钮在前，信息区在后。 */
public class MainActivity extends BaseInfoActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi(
                "平行视窗测试",
                "ParallelTest · 入口页（MainActivity）",
                new String[] {
                        "打开第二页(SecondActivity)",
                        "打开第三页(ThirdActivity)",
                        "打开详情页(DetailActivity)",
                        "打开竖屏锁定页(PortraitLockActivity)",
                },
                new View.OnClickListener[] {
                        v -> open(SecondActivity.class),
                        v -> open(ThirdActivity.class),
                        v -> open(DetailActivity.class),
                        v -> open(PortraitLockActivity.class),
                },
                false);
    }
}
