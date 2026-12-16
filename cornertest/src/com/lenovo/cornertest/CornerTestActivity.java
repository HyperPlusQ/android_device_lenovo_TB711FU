package com.lenovo.cornertest;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * 圆角测试：在四个屏幕角画「半径 r 的 1/4 圆弧 + 角外红色区域」，让用户调 r 使弧线贴合
 * 物理屏幕圆角，从而目测出物理圆角半径 R（单位 dp/px）。
 *
 * <p>几何：物理可视区域是半径 R 的圆角矩形；r 以左上角 (0,0) 为原点、圆心 (r,r)、半径 r
 * 画弧。r == R 时弧线与物理可见边缘重合；r > R 时弧线落到屏幕内、二者之间露出红色月牙；
 * r < R 时弧线落在屏幕外（被边框遮住）不可见。
 *
 * <p>全屏沉浸 + 黑底 + 保持亮屏；横竖屏均可；- / + 步进 0.5 dp（0..40 dp），长按连发。
 */
public class CornerTestActivity extends Activity {
    private static final String TAG = "CornerTest";

    private static final float MIN_R_DP = 0f;
    private static final float MAX_R_DP = 40f;
    private static final float STEP_DP = 0.5f;
    private static final float DEFAULT_R_DP = 16f;

    private float rDp = DEFAULT_R_DP;
    private float density = 2.5f;
    private int densityDpi = 400;

    private CornerView cornerView;
    private TextView readoutView;
    private TextView screenView;

    private final Handler repeatHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        density = getResources().getDisplayMetrics().density;
        densityDpi = getResources().getDisplayMetrics().densityDpi;

        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.setStatusBarContrastEnforced(false);
        w.setNavigationBarContrastEnforced(false);
        // edge-to-edge：内容铺满整块屏幕（含 cutout 区域），隐藏系统栏后 View 尺寸=真实显示区域。
        w.setDecorFitsSystemWindows(false);
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        w.setAttributes(lp);

        setContentView(buildUi());
        hideSystemBars();
        updateUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemBars();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        hideSystemBars();
    }

    @Override
    protected void onDestroy() {
        repeatHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        cornerView = new CornerView(this);
        cornerView.setRadiusPx(rDp * density);
        root.addView(cornerView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(dp(18), dp(10), dp(18), dp(10));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xD90B0E12);
        panelBg.setCornerRadius(dp(18));
        panelBg.setStroke(dp(1), 0x335A6472);
        panel.setBackground(panelBg);

        readoutView = new TextView(this);
        readoutView.setTextColor(0xFFFFFFFF);
        readoutView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 42f);
        readoutView.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        readoutView.setGravity(Gravity.CENTER);
        readoutView.setIncludeFontPadding(false);
        panel.addView(readoutView);

        screenView = new TextView(this);
        screenView.setTextColor(0xFF9AA4B2);
        screenView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        screenView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(4);
        panel.addView(screenView, slp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(10);
        panel.addView(row, rlp);

        Button minus = makeButton("-", 44f, 122, 76);
        attachStep(minus, -STEP_DP);
        row.addView(minus);

        Button reset = makeButton(getString(R.string.reset_label), 19f, 112, 76);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rDp = DEFAULT_R_DP;
                updateUi();
            }
        });
        row.addView(reset);

        Button plus = makeButton("+", 44f, 122, 76);
        attachStep(plus, STEP_DP);
        row.addView(plus);

        TextView hint = new TextView(this);
        hint.setText(R.string.hint);
        hint.setTextColor(0xFFB8C0CC);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(dp(2), 1f);
        // 限制提示文字宽度，避免底部面板在竖屏时被撑到全屏宽、遮住底部两个角。
        hint.setMaxWidth(dp(560));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(8);
        panel.addView(hint, hlp);

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        plp.bottomMargin = dp(10);
        root.addView(panel, plp);

        cornerView.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                int w = right - left;
                int h = bottom - top;
                if (w > 0 && h > 0) {
                    screenView.setText(getString(R.string.screen_fmt, w, h, densityDpi));
                    Log.i(TAG, "CornerView size=" + w + "x" + h + " dpi=" + densityDpi
                            + " density=" + density);
                }
            }
        });
        return root;
    }

    private Button makeButton(String text, float textSizeSp, int widthDp, int heightDp) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setIncludeFontPadding(false);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setStateListAnimator(null);
        b.setBackground(makeButtonBackground());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(widthDp), dp(heightDp));
        lp.setMargins(dp(7), 0, dp(7), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private StateListDrawable makeButtonBackground() {
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[] {android.R.attr.state_pressed}, pill(0xFF4A5563, 0xFF8A96A6));
        sl.addState(new int[] {android.R.attr.state_focused}, pill(0xFF34404E, 0xFF8A96A6));
        sl.addState(new int[] {}, pill(0xFF262C34, 0xFF59636F));
        return sl;
    }

    private GradientDrawable pill(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(16));
        g.setStroke(dp(2), stroke);
        return g;
    }

    /** 单点按 = 一步；长按 = 先走一步，随后 70ms 连发（380ms 后开始）。 */
    private void attachStep(final Button b, final float delta) {
        final Runnable repeater = new Runnable() {
            @Override
            public void run() {
                step(delta);
                repeatHandler.postDelayed(this, 70);
            }
        };
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                step(delta);
            }
        });
        b.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                repeatHandler.removeCallbacks(repeater);
                step(delta);
                repeatHandler.postDelayed(repeater, 380);
                return true;
            }
        });
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    repeatHandler.removeCallbacks(repeater);
                }
                return false;
            }
        });
    }

    private void step(float delta) {
        rDp = Math.max(MIN_R_DP, Math.min(MAX_R_DP, rDp + delta));
        updateUi();
    }

    private void updateUi() {
        rDp = Math.round(rDp / STEP_DP) * STEP_DP;
        rDp = Math.max(MIN_R_DP, Math.min(MAX_R_DP, rDp));
        int px = Math.round(rDp * density);
        readoutView.setText(String.format(Locale.US, "R = %.1f dp / %d px", rDp, px));
        if (cornerView != null) {
            cornerView.setRadiusPx(rDp * density);
        }
    }

    private void hideSystemBars() {
        Window w = getWindow();
        final View decor = w.getDecorView();
        // 兼容旧路径（仍被多数版本尊重）+ 新 WindowInsetsController（Android 11+ 权威路径）。
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        WindowInsetsController c = decor.getWindowInsetsController();
        if (c != null) {
            c.setSystemBarsBehavior(
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(android.view.WindowInsets.Type.statusBars()
                    | android.view.WindowInsets.Type.navigationBars());
        }
    }

    private int dp(float dp) {
        return Math.round(dp * density);
    }
}
