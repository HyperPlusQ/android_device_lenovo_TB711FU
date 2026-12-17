package com.lenovo.paralleltest;

import android.os.Bundle;
import android.view.View;

/** 详情页：动态信息 + 返回。 */
public class DetailActivity extends BaseInfoActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi(
                "DetailActivity",
                "详情页 · 平行视窗测试",
                new String[] {
                        "返回",
                },
                new View.OnClickListener[] {
                        v -> finish(),
                },
                true);
    }
}
