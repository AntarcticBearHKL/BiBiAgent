package com.bibiagent.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Simple player tutorial overlay: a neutral gray scrim covering everything that is
 * not useful, clear cutouts over the actual controls, and plain white tooltip
 * cards with a standard button. The landscape edge-swipe phase adds a plain
 * up/down touch-dot reference animation on the brightness and volume edges.
 */
final class PlayerFullscreenCoachView extends View {
    static final int PHASE_GENERAL = 1;
    static final int PHASE_LANDSCAPE_SWIPE = 2;

    interface Listener {
        void onDone(PlayerFullscreenCoachView view);
    }

    private static final int SCRIM_COLOR = 0xA6222222;
    private static final int CARD_COLOR = 0xF5FFFFFF;
    private static final int CARD_STROKE = 0x1A000000;
    private static final int TITLE_COLOR = 0xFF111827;
    private static final int BODY_COLOR = 0xFF5B6470;
    private static final int BUTTON_COLOR = 0xFF111827;
    private static final int BUTTON_PRESSED = 0xFF374151;

    private final int phase;
    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF cardRect = new RectF();
    private final RectF closeRect = new RectF();
    private boolean dismissed;
    private boolean closePressed;
    private ValueAnimator animator;
    private float animPhase;

    PlayerFullscreenCoachView(Context context, int phase, Listener listener) {
        super(context);
        this.phase = phase == PHASE_LANDSCAPE_SWIPE ? PHASE_LANDSCAPE_SWIPE : PHASE_GENERAL;
        this.listener = listener;
        clearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        textPaint.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
        setFocusable(true);
        if (this.phase == PHASE_LANDSCAPE_SWIPE) {
            this.animator = ValueAnimator.ofFloat(0f, 1f);
            this.animator.setDuration(1800L);
            this.animator.setRepeatCount(ValueAnimator.INFINITE);
            this.animator.setInterpolator(new LinearInterpolator());
            this.animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    animPhase = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            this.animator.start();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (this.animator != null) {
            this.animator.cancel();
            this.animator = null;
        }
        super.onDetachedFromWindow();
    }

    int getPhase() {
        return phase;
    }

    void dismiss() {
        if (dismissed) return;
        dismissed = true;
        if (this.animator != null) {
            this.animator.cancel();
            this.animator = null;
        }
        if (listener != null) listener.onDone(this);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (dismissed) return true;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            closePressed = closeRect.contains(event.getX(), event.getY());
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            boolean hit = closePressed && closeRect.contains(event.getX(), event.getY());
            closePressed = false;
            invalidate();
            if (hit) {
                Haptics.tap(this);
                dismiss();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            closePressed = false;
            invalidate();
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
        boolean landscape = width > height;
        float cx = width / 2f;
        float cy = height * 0.42f;
        float touchRadius = dp(48f);
        float buttonRadius = dp(32f);
        float leftX = dp(32f);
        float rightX = width - dp(32f);
        float bottomY = height - dp(32f);

        int layer = canvas.saveLayer(0f, 0f, width, height, null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(SCRIM_COLOR);
        canvas.drawRect(0f, 0f, width, height, paint);
        canvas.drawCircle(cx, cy, touchRadius, clearPaint);
        canvas.drawCircle(leftX, bottomY, buttonRadius, clearPaint);
        canvas.drawCircle(rightX, bottomY, buttonRadius, clearPaint);
        canvas.restoreToCount(layer);

        drawCenterCard(canvas, "长按画面 · 2× 加速", "按住视频加速，松开恢复原速",
            cx, cy + touchRadius + dp(14f), width);
        float sideTop = bottomY - buttonRadius - dp(60f);
        drawCenterCard(canvas, "左下角 · 侧躺模式", "点击开关侧躺，画面跟随手机旋转",
            leftX + dp(30f), sideTop, width);
        drawCenterCard(canvas, landscape ? "右下角 · 缩小到半屏" : "右下角 · 退出全屏",
            "点击返回半屏播放", rightX - dp(30f), sideTop, width);
        drawButton(canvas, width, height, landscape ? "下一步" : "知道了");
    }

    private void drawLandscapeSwipePhase(Canvas canvas, int width, int height) {
        float zoneWidth = width / 3f;
        int layer = canvas.saveLayer(0f, 0f, width, height, null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(SCRIM_COLOR);
        canvas.drawRect(0f, 0f, width, height, paint);
        // Left third adjusts brightness, right third adjusts volume; keep them clear.
        canvas.drawRect(0f, 0f, zoneWidth, height, clearPaint);
        canvas.drawRect(width - zoneWidth, 0f, width, height, clearPaint);
        canvas.restoreToCount(layer);

        float cardWidth = Math.min(zoneWidth - dp(24f), dp(268f));
        if (cardWidth < dp(170f)) {
            cardWidth = Math.max(dp(150f), zoneWidth - dp(12f));
        }
        float cardHeight = dp(104f);
        float cardLeft = (width - cardWidth) / 2f;
        float cardTop = height * 0.44f - cardHeight / 2f;

        cardRect.set(cardLeft, cardTop, cardLeft + cardWidth, cardTop + cardHeight);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(CARD_COLOR);
        canvas.drawRoundRect(cardRect, dp(14f), dp(14f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(0.8f)));
        paint.setColor(CARD_STROKE);
        canvas.drawRoundRect(cardRect, dp(14f), dp(14f), paint);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(TITLE_COLOR);
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(sp(16f));
        canvas.drawText("横屏手势", cardRect.centerX(), cardRect.top + dp(30f), textPaint);

        textPaint.setColor(BODY_COLOR);
        textPaint.setTypeface(NativeTheme.bodyTypeface());
        textPaint.setTextSize(sp(12.5f));
        float lineGap = dp(23f);
        canvas.drawText("左侧上下滑：调节屏幕亮度", cardRect.centerX(), cardRect.top + dp(57f), textPaint);
        canvas.drawText("右侧上下滑：调节媒体音量", cardRect.centerX(), cardRect.top + dp(57f) + lineGap, textPaint);

        // Plain reference animation: a touch dot sliding up and down on each edge lane.
        float laneInset = dp(40f);
        float laneCenterY = height * 0.46f;
        float laneHalf = Math.min(dp(84f), height * 0.15f);
        drawEdgeLaneDemo(canvas, laneInset, laneCenterY, laneHalf, "亮度");
        drawEdgeLaneDemo(canvas, width - laneInset, laneCenterY, laneHalf, "音量");

        drawButton(canvas, width, height, "知道了");
    }

    private void drawEdgeLaneDemo(Canvas canvas, float x, float centerY, float halfLen, String label) {
        float top = centerY - halfLen;
        float bottom = centerY + halfLen;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(dp(5f));
        paint.setColor(0x33000000);
        canvas.drawLine(x, top, x, bottom, paint);
        paint.setStrokeWidth(dp(3f));
        paint.setColor(0x66FFFFFF);
        canvas.drawLine(x, top, x, bottom, paint);

        float wave = 0.5f - 0.5f * (float) Math.cos(animPhase * Math.PI * 2f);
        float travel = Math.max(0f, halfLen - dp(11f));
        float dotY = centerY - travel + travel * 2f * wave;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x33000000);
        canvas.drawCircle(x, dotY, dp(14f), paint);
        paint.setColor(0xF2FFFFFF);
        canvas.drawCircle(x, dotY, dp(9f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(1f)));
        paint.setColor(0x33000000);
        canvas.drawCircle(x, dotY, dp(9f), paint);

        String text = label == null ? "" : label;
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(sp(12.5f));
        textPaint.setTextAlign(Paint.Align.CENTER);
        float pillW = textPaint.measureText(text) + dp(22f);
        float pillH = dp(26f);
        float pillLeft = x - pillW / 2f;
        float pillTop = bottom + dp(16f);
        rect.set(pillLeft, pillTop, pillLeft + pillW, pillTop + pillH);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x99000000);
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, paint);
        textPaint.setColor(0xF5FFFFFF);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        canvas.drawText(text, x, rect.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    private void drawCenterCard(Canvas canvas, String title, String subtitle,
                                float centerX, float top, int screenW) {
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(sp(14f));
        float titleW = textPaint.measureText(title);
        float subSize = sp(11.5f);
        textPaint.setTypeface(NativeTheme.bodyTypeface());
        textPaint.setTextSize(subSize);
        float subW = subtitle == null || subtitle.isEmpty() ? 0f : textPaint.measureText(subtitle);
        float padH = dp(14f);
        float width = Math.min(Math.max(titleW, subW) + padH * 2f, screenW - dp(22f));
        float height = subtitle == null || subtitle.isEmpty() ? dp(36f) : dp(50f);
        float left = centerX - width / 2f;
        left = Math.max(dp(11f), Math.min(left, screenW - dp(11f) - width));
        cardRect.set(left, top, left + width, top + height);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(CARD_COLOR);
        canvas.drawRoundRect(cardRect, dp(12f), dp(12f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(0.8f)));
        paint.setColor(CARD_STROKE);
        canvas.drawRoundRect(cardRect, dp(12f), dp(12f), paint);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(TITLE_COLOR);
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(sp(14f));
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float titleBaseline = subtitle == null || subtitle.isEmpty()
            ? cardRect.centerY() - (fm.ascent + fm.descent) / 2f
            : cardRect.top + dp(21f);
        canvas.drawText(title, cardRect.centerX(), titleBaseline, textPaint);
        if (subtitle != null && !subtitle.isEmpty()) {
            textPaint.setColor(BODY_COLOR);
            textPaint.setTypeface(NativeTheme.bodyTypeface());
            textPaint.setTextSize(subSize);
            canvas.drawText(subtitle, cardRect.centerX(), cardRect.top + dp(39f), textPaint);
        }
    }

    private void drawButton(Canvas canvas, int width, int height, String text) {
        float pillW = dp(136f);
        float pillH = dp(40f);
        float left = (width - pillW) / 2f;
        float top = height - dp(14f) - pillH;
        closeRect.set(left, top, left + pillW, top + pillH);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(closePressed ? BUTTON_PRESSED : BUTTON_COLOR);
        canvas.drawRoundRect(closeRect, dp(12f), dp(12f), paint);
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(sp(14f));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(0xFFFFFFFF);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseline = closeRect.centerY() - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(text, closeRect.centerX(), baseline, textPaint);
    }

    private float dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
            getResources().getDisplayMetrics());
    }
}
