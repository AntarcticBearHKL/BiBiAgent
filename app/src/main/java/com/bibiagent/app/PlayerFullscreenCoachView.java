package com.bibiagent.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Fullscreen gesture coaching drawn directly over the whole player:
 *  - PHASE_GENERAL: long-press 2x, bottom-left side-lying button, bottom-right exit/collapse button;
 *  - PHASE_LANDSCAPE_SWIPE: landscape left edge brightness / right edge volume vertical swipe.
 * No dialog card: transparent spotlight holes + floating labels on a full-screen mask.
 */
final class PlayerFullscreenCoachView extends View {
    static final int PHASE_GENERAL = 1;
    static final int PHASE_LANDSCAPE_SWIPE = 2;

    interface Listener {
        void onDone(PlayerFullscreenCoachView view);
    }

    private final int phase;
    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final RectF bubbleRect = new RectF();
    private final RectF closeRect = new RectF();
    private ValueAnimator animator;
    private float animPhase;
    private boolean dismissed;
    private boolean closePressed;

    PlayerFullscreenCoachView(Context context, int phase, Listener listener) {
        super(context);
        this.phase = phase == PHASE_LANDSCAPE_SWIPE ? PHASE_LANDSCAPE_SWIPE : PHASE_GENERAL;
        this.listener = listener;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTextAlign(Paint.Align.CENTER);
        clearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        setClickable(true);
        setFocusable(true);
    }

    int getPhase() {
        return phase;
    }

    void dismiss() {
        if (dismissed) return;
        dismissed = true;
        if (listener != null) listener.onDone(this);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(2200L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                animPhase = (Float) animation.getAnimatedValue();
                invalidate();
            }
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (dismissed) return true;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            closePressed = closeRect.contains(event.getX(), event.getY());
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            boolean hit = closePressed && closeRect.contains(event.getX(), event.getY());
            closePressed = false;
            if (hit) {
                Haptics.tap(this);
                dismiss();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            closePressed = false;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;
        if (phase == PHASE_LANDSCAPE_SWIPE) {
            drawLandscapeSwipePhase(canvas, width, height);
        } else {
            drawGeneralPhase(canvas, width, height);
        }
    }

    private void drawGeneralPhase(Canvas canvas, int width, int height) {
        Context ctx = getContext();
        int accent = NativeTheme.navBlue(ctx);
        float cx = width / 2f;
        float cy = height * 0.42f;
        float touchRadius = dp(48f);
        float buttonRadius = dp(32f);
        float leftX = dp(32f);
        float rightX = width - dp(32f);
        float bottomY = height - dp(32f);
        boolean landscape = width > height;

        int layer = canvas.saveLayer(0f, 0f, width, height, null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xC20A0D14);
        canvas.drawRect(0f, 0f, width, height, paint);
        canvas.drawCircle(cx, cy, touchRadius, clearPaint);
        canvas.drawCircle(leftX, bottomY, buttonRadius, clearPaint);
        canvas.drawCircle(rightX, bottomY, buttonRadius, clearPaint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_OVER));
        paint.setColor(0x00000000);
        canvas.drawRect(0f, 0f, 0f, 0f, paint);
        paint.setXfermode(null);
        canvas.restoreToCount(layer);

        float pulse = 0.5f + 0.5f * (float) Math.sin(animPhase * Math.PI * 2f);
        // Center long-press target.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.2f));
        paint.setColor(withAlpha(accent, 0x70 + Math.round(0x80 * pulse)));
        canvas.drawCircle(cx, cy, touchRadius + dp(4f) * pulse, paint);
        paint.setStrokeWidth(dp(2f));
        canvas.drawCircle(cx, cy, touchRadius, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xF2FFFFFF);
        canvas.drawCircle(cx, cy, dp(15f), paint);
        paint.setColor(withAlpha(accent, 0xE0));
        canvas.drawCircle(cx, cy, dp(5f), paint);

        // Bottom-left button ring.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.2f));
        paint.setColor(withAlpha(accent, 0x88 + Math.round(0x60 * pulse)));
        canvas.drawCircle(leftX, bottomY, buttonRadius + dp(3f), paint);
        paint.setColor(withAlpha(accent, 0xCC));
        canvas.drawCircle(rightX, bottomY, buttonRadius + dp(3f), paint);

        // Floating labels.
        float centerBubbleW = drawBubble(canvas, "长按画面 · 2× 加速", "按住视频加速，松开恢复原速",
            cx, cy + touchRadius + dp(14f), width);
        lineToTarget(canvas, cx, cy + touchRadius + dp(14f), cx, cy + touchRadius, accent);
        float sideBubbleTop = bottomY - buttonRadius - dp(60f);
        drawBubble(canvas, "左下角 · 侧躺模式", "点击开关侧躺，画面跟随手机旋转",
            leftX + dp(30f), sideBubbleTop, width);
        drawBubble(canvas, landscape ? "右下角 · 缩小到半屏" : "右下角 · 退出全屏",
            "点击返回半屏播放", rightX - dp(30f), sideBubbleTop, width);

        boolean hasNext = landscape;
        drawDismissPill(canvas, width, height, hasNext ? "下一步" : "知道了", accent);
        textPaint.setTypeface(null);
    }

    private void drawLandscapeSwipePhase(Canvas canvas, int width, int height) {
        Context ctx = getContext();
        int accent = NativeTheme.navBlue(ctx);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xB80A0D14);
        canvas.drawRect(0f, 0f, width, height, paint);

        float panelTop = dp(14f);
        float panelBottom = height - dp(74f);
        float panelRadius = dp(18f);
        float leftRight = Math.min(width * 0.31f, dp(280f));
        float leftLeft = dp(6f);
        float rightRight = width - dp(6f);

        drawSwipePanel(canvas, leftLeft, panelTop, leftLeft + leftRight, panelBottom, panelRadius,
            true, accent, width, height);
        drawSwipePanel(canvas, rightRight - leftRight, panelTop, rightRight, panelBottom, panelRadius,
            false, accent, width, height);

        drawDismissPill(canvas, width, height, "知道了", accent);
        textPaint.setTypeface(null);
    }

    private void drawSwipePanel(Canvas canvas, float left, float top, float right, float bottom,
                                float radius, boolean brightness, int accent, int screenW, int screenH) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x402F7BE0);
        rect.set(left, top, right, bottom);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.6f));
        paint.setColor(withAlpha(accent, 0xCC));
        canvas.drawRoundRect(rect, radius, radius, paint);

        float cx = (left + right) / 2f;
        float bubbleTop = top + dp(12f);
        drawBubble(canvas, brightness ? "左侧上下滑" : "右侧上下滑",
            brightness ? "调节屏幕亮度" : "调节媒体音量", cx, bubbleTop, screenW);

        float iconCy = bubbleTop + dp(92f);
        if (brightness) {
            drawSun(canvas, cx, iconCy, dp(16f), 0xF2FFFFFF);
        } else {
            drawSpeaker(canvas, cx, iconCy, dp(15f), 0xF2FFFFFF);
        }

        float arrowTop = iconCy + dp(34f);
        float arrowBottom = Math.max(arrowTop + dp(60f), bottom - dp(34f));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(4f));
        paint.setColor(0x55FFFFFF);
        canvas.drawLine(cx, arrowTop + dp(10f), cx, arrowBottom - dp(10f), paint);

        float pulse = 0.5f + 0.5f * (float) Math.sin(animPhase * Math.PI * 2f);
        paint.setStrokeWidth(dp(2.4f));
        paint.setColor(accent);
        float chevron = dp(8f);
        path.reset();
        path.moveTo(cx - chevron, arrowTop + chevron);
        path.lineTo(cx, arrowTop);
        path.lineTo(cx + chevron, arrowTop + chevron);
        path.moveTo(cx - chevron, arrowBottom - chevron);
        path.lineTo(cx, arrowBottom);
        path.lineTo(cx + chevron, arrowBottom - chevron);
        canvas.drawPath(path, paint);

        // Animated finger sliding up and down along the edge lane.
        float fingerY = arrowTop + dp(16f) + (arrowBottom - arrowTop - dp(32f)) * pulse;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x44FFFFFF);
        canvas.drawCircle(cx, fingerY, dp(13f), paint);
        paint.setColor(0xF2FFFFFF);
        canvas.drawCircle(cx, fingerY, dp(9f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2f));
        paint.setColor(accent);
        canvas.drawCircle(cx, fingerY, dp(9f), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent);
        canvas.drawCircle(cx, fingerY, dp(3f), paint);
    }

    private float drawBubble(Canvas canvas, String title, String subtitle, float centerX, float top, int screenW) {
        float titleSize = sp(14.5f);
        float subSize = sp(11.5f);
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(titleSize);
        float titleW = textPaint.measureText(title);
        textPaint.setTypeface(NativeTheme.bodyTypeface());
        textPaint.setTextSize(subSize);
        float subW = subtitle == null || subtitle.isEmpty() ? 0f : textPaint.measureText(subtitle);
        float width = Math.max(titleW, subW) + dp(28f);
        float maxWidth = screenW - dp(22f);
        if (width > maxWidth) width = maxWidth;
        float height = subtitle == null || subtitle.isEmpty() ? dp(36f) : dp(48f);
        float left = centerX - width / 2f;
        left = Math.max(dp(11f), Math.min(left, screenW - dp(11f) - width));
        bubbleRect.set(left, top, left + width, top + height);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xEA111827);
        canvas.drawRoundRect(bubbleRect, dp(14f), dp(14f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1f));
        paint.setColor(0x552F7BE0);
        canvas.drawRoundRect(bubbleRect, dp(14f), dp(14f), paint);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(titleSize);
        float titleBaseline = subtitle == null || subtitle.isEmpty()
            ? bubbleRect.centerY() - (textPaint.getFontMetrics().ascent + textPaint.getFontMetrics().descent) / 2f
            : bubbleRect.top + dp(21f);
        canvas.drawText(title, bubbleRect.centerX(), titleBaseline, textPaint);
        if (subtitle != null && !subtitle.isEmpty()) {
            textPaint.setColor(0xC8D5DBE5);
            textPaint.setTypeface(NativeTheme.bodyTypeface());
            textPaint.setTextSize(subSize);
            canvas.drawText(subtitle, bubbleRect.centerX(), bubbleRect.top + dp(38f), textPaint);
        }
        return width;
    }

    private void lineToTarget(Canvas canvas, float bubbleX, float bubbleTop, float targetX, float targetY, int accent) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.6f));
        paint.setColor(withAlpha(accent, 0xAA));
        canvas.drawLine(bubbleX, bubbleTop, targetX, targetY, paint);
    }

    private void drawDismissPill(Canvas canvas, int width, int height, String text, int accent) {
        float pillW = dp(136f);
        float pillH = dp(40f);
        float left = (width - pillW) / 2f;
        float top = height - dp(14f) - pillH;
        closeRect.set(left, top, left + pillW, top + pillH);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(closePressed ? darken(accent) : accent);
        canvas.drawRoundRect(closeRect, pillH / 2f, pillH / 2f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1f));
        paint.setColor(0x55FFFFFF);
        canvas.drawRoundRect(closeRect, pillH / 2f, pillH / 2f, paint);
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(sp(14f));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(0xFFFFFFFF);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseline = closeRect.centerY() - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(text, closeRect.centerX(), baseline, textPaint);
    }

    private void drawSun(Canvas canvas, float cx, float cy, float radius, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2f));
        paint.setColor(color);
        canvas.drawCircle(cx, cy, radius * 0.46f, paint);
        for (int i = 0; i < 8; i += 1) {
            double angle = Math.PI * 2d * i / 8d;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            canvas.drawLine(cx + cos * radius * 0.72f, cy + sin * radius * 0.72f,
                cx + cos * radius, cy + sin * radius, paint);
        }
    }

    private void drawSpeaker(Canvas canvas, float cx, float cy, float size, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        path.reset();
        path.moveTo(cx - size * 0.9f, cy - size * 0.32f);
        path.lineTo(cx - size * 0.45f, cy - size * 0.32f);
        path.lineTo(cx + size * 0.05f, cy - size * 0.75f);
        path.lineTo(cx + size * 0.05f, cy + size * 0.75f);
        path.lineTo(cx - size * 0.45f, cy + size * 0.32f);
        path.lineTo(cx - size * 0.9f, cy + size * 0.32f);
        path.close();
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2f));
        paint.setColor(color);
        rect.set(cx - size * 0.15f, cy - size * 0.5f, cx + size * 0.85f, cy + size * 0.5f);
        canvas.drawArc(rect, -42f, 84f, false, paint);
        rect.set(cx - size * 0.05f, cy - size * 0.9f, cx + size * 1.35f, cy + size * 0.9f);
        canvas.drawArc(rect, -38f, 76f, false, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private static int darken(int color) {
        return (color & 0xFF000000) | ((color & 0x00FEFEFE) >>> 1);
    }

    private float dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
            getResources().getDisplayMetrics());
    }
}
