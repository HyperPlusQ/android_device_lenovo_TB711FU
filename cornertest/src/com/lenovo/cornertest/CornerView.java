package com.lenovo.cornertest;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * 四个屏幕角各画：
 * <ul>
 *   <li>灰色「探测方块」（角部底色）：让物理屏幕的圆角轮廓在黑色边框/玻璃上显出来；</li>
 *   <li>红色填充：屏幕矩形去掉 rounded-rect(r) 后的角外区域 —— 只有 r 超过物理圆角 R 时，
 *       露在可见屏幕内的那一弯月牙才会显示为红色；</li>
 *   <li>白色 6px 圆弧：圆心 (r,r)、半径 r 的 1/4 圆（角部镜像坐标）。r == R 时与物理可见
 *       边缘重合；r > R 时落进屏幕内并在它与物理边缘之间露出红色。</li>
 * </ul>
 *
 * <p>坐标：以左上角为局部原点 (0,0)，屏幕内部朝 +x/+y；其余三角用 translate+scale(-1)
 * 镜像复用同一套绘制。
 */
public class CornerView extends View {
    /** 每个角灰色探测方块的边长（dp）。必须大于最大可调半径（40 dp）。 */
    private static final float PATCH_DP = 110f;
    private static final int COLOR_BG = 0xFF000000;
    private static final int COLOR_PATCH = 0xFF343434;
    private static final int COLOR_RED = 0xE6FF3B30;
    private static final int COLOR_ARC = 0xFFFFFFFF;
    /** 圆弧描边宽度（px，规格 4–6 px）。 */
    private static final float ARC_STROKE_PX = 6f;

    private final Paint patchPaint = new Paint();
    private final Paint redPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cornerPath = new Path();
    private final RectF oval = new RectF();
    private final float patchPx;
    private float rPx;

    public CornerView(Context context) {
        super(context);
        final float density = context.getResources().getDisplayMetrics().density;
        patchPx = PATCH_DP * density;

        patchPaint.setStyle(Paint.Style.FILL);
        patchPaint.setColor(COLOR_PATCH);

        redPaint.setStyle(Paint.Style.FILL);
        redPaint.setColor(COLOR_RED);

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setColor(COLOR_ARC);
        arcPaint.setStrokeWidth(ARC_STROKE_PX);
        arcPaint.setStrokeCap(Paint.Cap.BUTT);
        arcPaint.setStrokeJoin(Paint.Join.MITER);
    }

    /** 设置测试半径 r（px）。 */
    public void setRadiusPx(float px) {
        if (px < 0f) {
            px = 0f;
        }
        if (Math.abs(px - rPx) < 0.001f) {
            return;
        }
        rPx = px;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int w = getWidth();
        final int h = getHeight();
        canvas.drawColor(COLOR_BG);
        if (w <= 0 || h <= 0) {
            return;
        }

        // 灰色探测方块：物理面板点亮的部分是圆角矩形；屏幕外（边框/玻璃）没有像素 -> 纯黑。
        // 因此灰块被圆角"切掉"的轮廓就是物理屏幕角的真实形状。
        final float patch = Math.min(patchPx, Math.min(w, h) / 2f);
        canvas.drawRect(0f, 0f, patch, patch, patchPaint);
        canvas.drawRect(w - patch, 0f, w, patch, patchPaint);
        canvas.drawRect(0f, h - patch, patch, h, patchPaint);
        canvas.drawRect(w - patch, h - patch, w, h, patchPaint);

        final float r = rPx;
        if (r < 0.5f) {
            return;
        }

        // 左上角局部坐标下，rounded-rect(r) 之外的角部区域：
        // (0,0) -> (0,r) -> 圆心(r,r)/半径 r 的 1/4 弧（180°→270°）-> (r,0) -> 闭合。
        cornerPath.reset();
        cornerPath.moveTo(0f, 0f);
        cornerPath.lineTo(0f, r);
        oval.set(0f, 0f, 2f * r, 2f * r);
        cornerPath.arcTo(oval, 180f, 90f);
        cornerPath.lineTo(0f, 0f);
        cornerPath.close();

        for (int i = 0; i < 4; i++) {
            final boolean right = (i == 1 || i == 2);
            final boolean bottom = (i == 2 || i == 3);
            canvas.save();
            canvas.translate(right ? w : 0f, bottom ? h : 0f);
            canvas.scale(right ? -1f : 1f, bottom ? -1f : 1f);
            canvas.drawPath(cornerPath, redPaint);
            canvas.drawArc(oval, 180f, 90f, false, arcPaint);
            canvas.restore();
        }
    }
}
