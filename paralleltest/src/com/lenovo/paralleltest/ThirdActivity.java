package com.lenovo.paralleltest;

import android.os.Bundle;
import android.view.View;

/** 第三页：动态信息 + 打开详情页 / 返回。 */
public class ThirdActivity extends BaseInfoActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi(
                "ThirdActivity",
                "第三页 · 平行视窗测试",
                new String[] {
                        "打开详情页(DetailActivity)",
                        "返回",
                },
                new View.OnClickListener[] {
                        v -> open(DetailActivity.class),
                        v -> finish(),
                },
                true);
    }
}
