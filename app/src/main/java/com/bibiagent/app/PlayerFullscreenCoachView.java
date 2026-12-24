package com.bibiagent.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Player tutorial overlay. Phase one uses a neutral gray scrim with cutouts over
 * the useful controls, plain white hint cards and a centered action button.
 * The follow-up phase uses the same gray scrim for a concise two-finger circle
 * to ask-AI demo. The landscape edge phase shows a sliding gray dot plus a
 * brightness/volume icon on each side as the reference animation.
 */
final class PlayerFullscreenCoachView extends View {
    static final int PHASE_GENERAL = 1;
    static final int PHASE_LANDSCAPE_SWIPE = 2;
    static final int PHASE_AR_ASK = 3;

    interface Listener {
        void onDone(PlayerFullscreenCoachView view);
    }

    private static final int SCRIM_COLOR = 0xA6222222;
    private static final int CARD_COLOR = 0xF5FFFFFF;
    private static final int CARD_STROKE = 0x1A000000;
    private static final int TITLE_COLOR = 0xFF111827;
    private static final int BODY_COLOR = 0xFF5B6470;
    private static final int BUTTON_COLOR = NativeTheme.TAB_PINK;
    private static final int BUTTON_PRESSED = 0xFFE85C86;
    private static final float BOTTOM_BUTTON_MARGIN_DP = 38.0f;

    private final int phase;
    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF cardRect = new RectF();
    private final RectF closeRect = new RectF();
    private final RectF ringRect = new RectF();
    private final Path ringPath = new Path();
    private final Path ringPartialPath = new Path();
    private final PathMeasure ringMeasure = new PathMeasure();
    private final float[] ringPos = new float[2];
    private final float[] ringTan = new float[2];
    private boolean dismissed;
    private boolean closePressed;
    private ValueAnimator animator;
    private float animPhase;

    PlayerFullscreenCoachView(Context context, int phase, Listener listener) {
        super(context);
        this.phase = phase == PHASE_LANDSCAPE_SWIPE ? PHASE_LANDSCAPE_SWIPE
            : (phase == PHASE_AR_ASK ? PHASE_AR_ASK : PHASE_GENERAL);
        this.listener = listener;
        clearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        textPaint.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
        setFocusable(true);
        if (this.phase == PHASE_LANDSCAPE_SWIPE || this.phase == PHASE_AR_ASK) {
            this.animator = ValueAnimator.ofFloat(0f, 1f);
            this.animator.setDuration(this.phase == PHASE_AR_ASK ? 2400L : 1800L);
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
        } else if (phase == PHASE_AR_ASK) {
            drawArAskPhase(canvas, width, height);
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

        float centerCardTop = cy + touchRadius + dp(14f);
        drawCenterCard(canvas, "长按画面 · 2× 加速", "按住视频加速，松开恢复原速",
            cx, centerCardTop, width);
        float sideTop = bottomY - buttonRadius - dp(60f);
        drawCenterCard(canvas, "左下角 · 侧躺模式", "点击开关侧躺，画面跟随手机旋转",
            leftX + dp(30f), sideTop, width);
        drawCenterCard(canvas, landscape ? "右下角 · 缩小到半屏" : "右下角 · 退出全屏",
            "点击返回半屏播放", rightX - dp(30f), sideTop, width);
        // Keep the action button in the central column, a little lower under the main hint.
        drawButtonAt(canvas, width, centerCardTop + dp(50f) + dp(46f), landscape ? "下一步" : "知道了");
    }

    private void drawLandscapeSwipePhase(Canvas canvas, int width, int height) {
        // One uniform gray scrim over the entire screen.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(SCRIM_COLOR);
        canvas.drawRect(0f, 0f, width, height, paint);

        float centerY = height * 0.46f;
        float travel = height * 0.16f;
        float wave = 0.5f - 0.5f * (float) Math.cos(animPhase * Math.PI * 2f);
        float dotY = centerY + travel * (wave * 2f - 1f);
        float leftX = width * 0.16f;
        float rightX = width * 0.84f;
        float iconOffset = dp(48f);

        drawSwipeDot(canvas, leftX, dotY, dp(11f));
        drawSwipeDot(canvas, rightX, dotY, dp(11f));
        float leftIconX = leftX + iconOffset;
        float rightIconX = rightX - iconOffset;
        drawBrightnessIcon(canvas, leftIconX, centerY, dp(16f), 0xE6D6D9DE);
        drawVolumeIcon(canvas, rightIconX, centerY, dp(16f), 0xE6D6D9DE);
        drawSwipeSideLabel(canvas, leftIconX, centerY, "左侧上下滑", "调节亮度");
        drawSwipeSideLabel(canvas, rightIconX, centerY, "右侧上下滑", "调节音量");

        drawButtonAt(canvas, width, bottomButtonTop(height), "知道了");
    }

    /** Fullscreen phase showing the two-finger circle-to-ask-AI gesture directly on the scrim. */
    private void drawArAskPhase(Canvas canvas, int width, int height) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(SCRIM_COLOR);
        canvas.drawRect(0f, 0f, width, height, paint);

        boolean landscape = width > height;
        float buttonTop = bottomButtonTop(height);
        float cx = width / 2f;
        float cy = height * 0.40f;
        float orbit = Math.min(width * 0.20f, height * 0.18f);
        float angle = animPhase * (float) (Math.PI * 2d);
        float dx = (float) Math.cos(angle) * orbit;
        float dy = (float) Math.sin(angle) * orbit;
        float dotRadius = dp(11f);
        // Two dots directly on the mask, circling like two fingers drawing a loop.
        drawSwipeDot(canvas, cx + dx, cy + dy, dotRadius);
        drawSwipeDot(canvas, cx - dx, cy - dy, dotRadius);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(sp(15f));
        Paint.FontMetrics titleFm = textPaint.getFontMetrics();
        textPaint.setTypeface(NativeTheme.bodyTypeface());
        textPaint.setTextSize(sp(11.5f));
        Paint.FontMetrics subFm = textPaint.getFontMetrics();
        float titleLineGap = dp(5f);
        float textTop = cy + orbit + dp(landscape ? 26f : 40f);
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(sp(15f));
        textPaint.setColor(0xF2FFFFFF);
        float titleBaseline = textTop - titleFm.ascent;
        canvas.drawText("双指画圈 · 直接问 AI", width / 2f, titleBaseline, textPaint);
        textPaint.setTypeface(NativeTheme.bodyTypeface());
        textPaint.setTextSize(sp(11.5f));
        textPaint.setColor(0xC8E5E7EB);
        float subBaseline = titleBaseline + titleFm.descent + titleLineGap - subFm.ascent;
        canvas.drawText("圈选画面内容，松手即可提问", width / 2f, subBaseline, textPaint);

        drawButtonAt(canvas, width, buttonTop, "知道了");
    }

    private void drawDemoFinger(Canvas canvas, float x, float y, float alpha, int accent) {
        float a = Math.max(0f, Math.min(1f, alpha));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(0xFF000000, Math.round(0x55 * a)));
        canvas.drawCircle(x + dp(1f), y + dp(1f), dp(7.2f), paint);
        paint.setColor(withAlpha(0xFFFFFFFF, Math.round(0xF5 * a)));
        canvas.drawCircle(x, y, dp(6.6f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.7f));
        paint.setColor(withAlpha(accent, Math.round(0xFF * a)));
        canvas.drawCircle(x, y, dp(6.6f), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(accent, Math.round(0xFF * a)));
        canvas.drawCircle(x, y, dp(2.2f), paint);
    }

    private float bottomButtonTop(int height) {
        return height - dp(BOTTOM_BUTTON_MARGIN_DP) - dp(40f);
    }

    private void drawSwipeSideLabel(Canvas canvas, float centerX, float centerY,
                                    String title, String subtitle) {
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(NativeTheme.titleTypeface());
        textPaint.setTextSize(sp(13.5f));
        textPaint.setColor(0xF2F3F4F6);
        canvas.drawText(title, centerX, centerY + dp(42f), textPaint);
        textPaint.setTypeface(NativeTheme.bodyTypeface());
        textPaint.setTextSize(sp(11.5f));
        textPaint.setColor(0xB8E5E7EB);
        canvas.drawText(subtitle, centerX, centerY + dp(60f), textPaint);
    }

    private void drawSwipeDot(Canvas canvas, float x, float y, float radius) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x40000000);
        canvas.drawCircle(x, y, radius + dp(5f), paint);
        paint.setColor(0xFFD1D5DB);
        canvas.drawCircle(x, y, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(1f)));
        paint.setColor(0x55000000);
        canvas.drawCircle(x, y, radius, paint);
    }

    private void drawBrightnessIcon(Canvas canvas, float cx, float cy, float radius, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(dp(2.2f));
        paint.setColor(color);
        canvas.drawCircle(cx, cy, radius * 0.40f, paint);
        for (int i = 0; i < 8; i += 1) {
            double angle = Math.PI * 2d * i / 8d;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            canvas.drawLine(cx + cos * radius * 0.68f, cy + sin * radius * 0.68f,
                cx + cos * radius, cy + sin * radius, paint);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    private void drawVolumeIcon(Canvas canvas, float cx, float cy, float size, int color) {
        float mouthX = cx + size * 0.06f;
        Path path = new Path();
        path.moveTo(mouthX - size * 0.92f, cy - size * 0.18f);
        path.lineTo(mouthX - size * 0.62f, cy - size * 0.18f);
        path.lineTo(mouthX - size * 0.28f, cy - size * 0.48f);
        path.lineTo(mouthX - size * 0.28f, cy + size * 0.48f);
        path.lineTo(mouthX - size * 0.62f, cy + size * 0.18f);
        path.lineTo(mouthX - size * 0.92f, cy + size * 0.18f);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.2f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(color);
        rect.set(mouthX - size * 0.18f, cy - size * 0.36f, mouthX + size * 0.54f, cy + size * 0.36f);
        canvas.drawArc(rect, -42f, 84f, false, paint);
        rect.set(mouthX - size * 0.34f, cy - size * 0.62f, mouthX + size * 0.86f, cy + size * 0.62f);
        canvas.drawArc(rect, -42f, 84f, false, paint);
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

    private void drawButtonAt(Canvas canvas, int width, float top, String text) {
        float pillW = dp(136f);
        float pillH = dp(40f);
        float left = (width - pillW) / 2f;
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

    private static int withAlpha(int color, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    private float dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
            getResources().getDisplayMetrics());
    }
}
