package com.lenovo.paralleltest;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 平行视窗/强制横屏测试页面的公共基类：大字标题 + 动态信息区 + 竖排按钮。
 *
 * <p>纯平台 API（无 AndroidX），程序化创建视图；所有数据都在 {@link #updateInfo(String)}
 * 中实时读取：
 * <ul>
 *   <li>Configuration.orientation（ORIENTATION_PORTRAIT / ORIENTATION_LANDSCAPE）</li>
 *   <li>Display.getRotation()（ROTATION_0 / 90 / 180 / 270）</li>
 *   <li>getResources().getDisplayMetrics() 的 widthPixels x heightPixels</li>
 *   <li>窗口 bounds（getCurrentWindowMetrics，平行视窗分栏/强制横屏后与整屏不同的真实窗口尺寸）</li>
 *   <li>Configuration 的 screenWidthDp x screenHeightDp、显示 ID、多窗口状态、包名</li>
 * </ul>
 *
 * <p>刷新时机：onCreate（构建 UI 后）与 onConfigurationChanged（manifest 未声明 configChanges，
 * 正常情况下方向/尺寸变化会重建 Activity，走 onCreate；保留 onConfigurationChanged 仅作兜底）。
 */
public abstract class BaseInfoActivity extends Activity {

    private TextView mInfoView;
    private final SimpleDateFormat mTimeFormat =
            new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 子类在 super.onCreate 之后调用 buildUi(...) 构建页面。
    }

    /**
     * 构建整页 UI。
     *
     * @param title         大字标题（页面名）
     * @param subtitle      副标题（页面说明）
     * @param buttonLabels  按钮文字
     * @param listeners     与 buttonLabels 一一对应的点击监听
     * @param infoFirst     true：信息区在按钮之前；false：按钮在前，信息区在后
     */
    protected final void buildUi(String title, String subtitle,
            String[] buttonLabels, View.OnClickListener[] listeners, boolean infoFirst) {
        final int pad = dp(20);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(titleView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (subtitle != null && subtitle.length() > 0) {
            TextView subtitleView = new TextView(this);
            subtitleView.setText(subtitle);
            subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            subtitleView.setGravity(Gravity.CENTER_HORIZONTAL);
            subtitleView.setPadding(0, dp(4), 0, 0);
            root.addView(subtitleView, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        mInfoView = new TextView(this);
        mInfoView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        mInfoView.setTypeface(Typeface.MONOSPACE);
        mInfoView.setLineSpacing(dp(3), 1.0f);
        mInfoView.setPadding(dp(16), dp(14), dp(16), dp(14));
        // 半透明圆角底：浅色/深色主题下都能把信息块与背景区分开。
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(0x14808080);
        mInfoView.setBackground(bg);

        if (infoFirst) {
            addInfoView(root);
            addButtons(root, buttonLabels, listeners);
        } else {
            addButtons(root, buttonLabels, listeners);
            addInfoView(root);
        }

        setContentView(scroll);
        updateInfo("onCreate");
    }

    private void addInfoView(LinearLayout root) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        lp.bottomMargin = dp(10);
        root.addView(mInfoView, lp);
    }

    private void addButtons(LinearLayout root, String[] labels, View.OnClickListener[] listeners) {
        if (labels == null) {
            return;
        }
        for (int i = 0; i < labels.length; i++) {
            Button button = new Button(this);
            button.setText(labels[i]);
            button.setAllCaps(false);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            button.setMinHeight(dp(60));
            button.setPadding(dp(16), dp(12), dp(16), dp(12));
            if (listeners != null && i < listeners.length && listeners[i] != null) {
                button.setOnClickListener(listeners[i]);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(8);
            root.addView(button, lp);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // manifest 未声明 configChanges，正常不会回调（方向/尺寸变化时 Activity 重建，走 onCreate）。
        // 保留仅为兜底：若将来加了 configChanges，无需重建也能刷新信息区。
        updateInfo("onConfigurationChanged");
    }

    protected void open(Class<? extends Activity> target) {
        startActivity(new Intent(this, target));
    }

    protected void openAndFinish(Class<? extends Activity> target) {
        startActivity(new Intent(this, target));
        finish();
    }

    /** 刷新动态信息区。 */
    protected void updateInfo(String event) {
        if (mInfoView == null) {
            return;
        }
        final Configuration cfg = getResources().getConfiguration();
        final DisplayMetrics dm = getResources().getDisplayMetrics();
        final Display display = getDisplay();

        final String orientation;
        switch (cfg.orientation) {
            case Configuration.ORIENTATION_PORTRAIT:
                orientation = "ORIENTATION_PORTRAIT";
                break;
            case Configuration.ORIENTATION_LANDSCAPE:
                orientation = "ORIENTATION_LANDSCAPE";
                break;
            default:
                orientation = "ORIENTATION_UNDEFINED";
                break;
        }

        final String rotation;
        final String displayId;
        if (display != null) {
            switch (display.getRotation()) {
                case Surface.ROTATION_0:
                    rotation = "ROTATION_0 (0°)";
                    break;
                case Surface.ROTATION_90:
                    rotation = "ROTATION_90 (90°)";
                    break;
                case Surface.ROTATION_180:
                    rotation = "ROTATION_180 (180°)";
                    break;
                case Surface.ROTATION_270:
                    rotation = "ROTATION_270 (270°)";
                    break;
                default:
                    rotation = "ROTATION_" + display.getRotation() + " (?)";
                    break;
            }
            displayId = String.valueOf(display.getDisplayId());
        } else {
            rotation = "display=null";
            displayId = "display=null";
        }

        String windowBounds;
        try {
            Rect b = getWindowManager().getCurrentWindowMetrics().getBounds();
            windowBounds = b.width() + " x " + b.height() + " px";
        } catch (Throwable t) {
            windowBounds = "n/a (" + t.getClass().getSimpleName() + ")";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("页面: ").append(getClass().getSimpleName()).append('\n');
        sb.append("更新: ").append(mTimeFormat.format(new Date()))
                .append("（").append(event).append("）\n");
        sb.append('\n');
        sb.append("方向 orientation: ").append(orientation)
                .append(" (").append(cfg.orientation).append(")\n");
        sb.append("旋转 rotation: ").append(rotation).append('\n');
        sb.append("屏幕宽高 px: ").append(dm.widthPixels).append(" x ").append(dm.heightPixels)
                .append('\n');
        sb.append("配置 dp: ").append(cfg.screenWidthDp).append(" x ").append(cfg.screenHeightDp)
                .append('\n');
        sb.append("窗口 bounds: ").append(windowBounds).append('\n');
        sb.append("显示 ID: ").append(displayId).append('\n');
        sb.append("多窗口: ").append(isInMultiWindowMode()).append('\n');
        sb.append("包名: ").append(getPackageName());
        mInfoView.setText(sb.toString());
    }

    protected int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
