package com.bibiagent.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Slim visual drag/tap handle on the left/right player edges for half/full switching. */
final class PlayerEdgeHandleView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private boolean inFullscreen;

    PlayerEdgeHandleView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("上下拖动或点击切换半屏与全屏");
    }

    void setInFullscreen(boolean value) {
        if (this.inFullscreen != value) {
            this.inFullscreen = value;
            setContentDescription(value ? "上下拖动或点击回到半屏" : "上下拖动或点击进入全屏");
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;
        float radius = width / 2f;
        rect.set(0.5f, 0.5f, width - 0.5f, height - 0.5f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x8A111827);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(0.8f)));
        paint.setColor(0x40FFFFFF);
        canvas.drawRoundRect(rect, radius, radius, paint);

        float cx = width / 2f;
        float stroke = Math.max(dp(1.8f), 2f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        float half = Math.min(width * 0.26f, dp(4.5f));
        float arrow = dp(4.5f);
        float top = dp(10f);
        float bottom = height - dp(10f);
        paint.setColor(0xD9FFFFFF);
        path.reset();
        path.moveTo(cx - half, top + arrow);
        path.lineTo(cx, top);
        path.lineTo(cx + half, top + arrow);
        path.moveTo(cx - half, bottom - arrow);
        path.lineTo(cx, bottom);
        path.lineTo(cx + half, bottom - arrow);
        canvas.drawPath(path, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(NativeTheme.navBlue(getContext()));
        float midTop = height / 2f - dp(6f);
        float midBottom = height / 2f + dp(6f);
        rect.set(cx - dp(1.2f), midTop, cx + dp(1.2f), midBottom);
        canvas.drawRoundRect(rect, dp(1.2f), dp(1.2f), paint);
        float dotY = inFullscreen ? midTop - dp(3f) : midBottom + dp(3f);
        canvas.drawCircle(cx, dotY, dp(1.8f), paint);
    }

    private float dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }
}
