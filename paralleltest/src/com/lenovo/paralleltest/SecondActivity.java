package com.lenovo.paralleltest;

import android.os.Bundle;
import android.view.View;

/** 第二页：动态信息 + 打开第三页 / 返回。 */
public class SecondActivity extends BaseInfoActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi(
                "SecondActivity",
                "第二页 · 平行视窗测试",
                new String[] {
                        "打开第三页(ThirdActivity)",
                        "返回",
                },
                new View.OnClickListener[] {
                        v -> open(ThirdActivity.class),
                        v -> finish(),
                },
                true);
    }
}
