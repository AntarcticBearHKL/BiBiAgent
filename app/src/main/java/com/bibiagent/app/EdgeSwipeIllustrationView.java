package com.bibiagent.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

/** Animated graphic: edge swipe or bottom-right button to switch half-screen and full-screen. */
final class EdgeSwipeIllustrationView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path phoneClip = new Path();
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Drawable expandIcon;
    private final Drawable collapseIcon;
    private android.animation.ValueAnimator animator;
    private float phase;
    private boolean buttonMode;

    EdgeSwipeIllustrationView(Context context) {
        super(context);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        Drawable expand = context.getDrawable(R.drawable.ic_player_fullscreen);
        if (expand != null) {
            expand = expand.mutate();
            expand.setTint(0xFFFFFFFF);
        }
        Drawable collapse = context.getDrawable(R.drawable.ic_player_collapse);
        if (collapse != null) {
            collapse = collapse.mutate();
            collapse.setTint(0xFFFFFFFF);
        }
        this.expandIcon = expand;
        this.collapseIcon = collapse;
    }

    void setButtonMode(boolean value) {
        if (this.buttonMode != value) {
            this.buttonMode = value;
            invalidate();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(2800L);
        animator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        animator.setInterpolator(new android.view.animation.LinearInterpolator());
        animator.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator animation) {
                phase = (Float) animation.getAnimatedValue();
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
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;
        float phoneHeight = height - dp(10f);
        float phoneWidth = Math.min(width * 0.62f, phoneHeight * 0.56f);
        if (phoneWidth < dp(96f)) phoneWidth = Math.min(width - dp(12f), dp(96f));
        float left = (width - phoneWidth) / 2f;
        float top = (height - phoneHeight) / 2f;
        float right = left + phoneWidth;
        float bottom = top + phoneHeight;
        float radius = dp(16f);

        float progress = phase % 1f;
        float stage;
        int side;
        float fingerT;
        if (buttonMode) {
            if (progress < 0.18f) {
                stage = 0f;
            } else if (progress < 0.36f) {
                stage = smooth((progress - 0.18f) / 0.18f);
            } else if (progress < 0.58f) {
                stage = 1f;
            } else if (progress < 0.76f) {
                stage = 1f - smooth((progress - 0.58f) / 0.18f);
            } else {
                stage = 0f;
            }
            side = -1;
            fingerT = 0f;
        } else if (progress < 0.42f) {
            float t = progress / 0.42f;
            stage = smooth(t);
            side = 0;
            fingerT = t;
        } else if (progress < 0.54f) {
            stage = 1f;
            side = -1;
            fingerT = 0f;
        } else {
            float t = (progress - 0.54f) / 0.46f;
            stage = 1f - smooth(t);
            side = 1;
            fingerT = 1f - t;
        }

        boolean dark = NativeTheme.isDark(getContext());
        int screenBg = dark ? 0xFF111218 : 0xFFF4F5F9;
        int cardBg = dark ? 0xFF1E2029 : 0xFFFFFFFF;
        int line = dark ? 0xFF2B2E39 : 0xFFE2E4EC;
        int accent = NativeTheme.navBlue(getContext());

        rect.set(left, top, right, bottom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(dark ? 0xFF0B0C10 : 0xFFEFF1F6);
        canvas.drawRoundRect(rect, radius, radius, paint);

        int save = canvas.save();
        phoneClip.reset();
        phoneClip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.clipPath(phoneClip);

        // Screen background.
        canvas.drawColor(screenBg);

        float halfVideo = phoneHeight * 0.42f;
        float videoHeight = halfVideo + (phoneHeight - halfVideo) * stage;
        float contentTop = top + videoHeight;

        // Content skeleton below the video.
        float cardLeft = left + dp(10f);
        float cardRight = right - dp(10f);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 3; i += 1) {
            float y = contentTop + dp(10f) + i * dp(60f);
            if (y > bottom) break;
            rect.set(cardLeft, y, cardRight, y + dp(52f));
            paint.setColor(cardBg);
            canvas.drawRoundRect(rect, dp(9f), dp(9f), paint);
            rect.set(cardLeft + dp(8f), y + dp(8f), cardLeft + dp(50f), y + dp(44f));
            paint.setColor(line);
            canvas.drawRoundRect(rect, dp(6f), dp(6f), paint);
            rect.set(cardLeft + dp(58f), y + dp(12f), cardRight - dp(8f), y + dp(20f));
            paint.setColor(line);
            canvas.drawRoundRect(rect, dp(4f), dp(4f), paint);
            rect.set(cardLeft + dp(58f), y + dp(26f), cardRight - dp(30f), y + dp(32f));
            paint.setColor(dark ? 0xFF252834 : 0xFFEDEFF5);
            canvas.drawRoundRect(rect, dp(3f), dp(3f), paint);
        }

        // Video area.
        rect.set(left, top, right, top + videoHeight);
        paint.setColor(0xFF172233);
        canvas.drawRect(rect, paint);
        float vx = (left + right) / 2f;
        float vy = top + videoHeight * 0.48f;
        float play = dp(15f);
        path.reset();
        path.moveTo(vx - play * 0.55f, vy - play);
        path.lineTo(vx - play * 0.55f, vy + play);
        path.lineTo(vx + play, vy);
        path.close();
        paint.setColor(0xCCFFFFFF);
        canvas.drawPath(path, paint);
        rect.set(cardLeft, top + videoHeight - dp(17f), cardRight, top + videoHeight - dp(10f));
        paint.setColor(0x55FFFFFF);
        canvas.drawRoundRect(rect, dp(3.5f), dp(3.5f), paint);
        canvas.restoreToCount(save);

        if (buttonMode) {
            float buttonX = right - dp(17f);
            float buttonY = top + videoHeight - dp(17f);
            float buttonRadius = dp(11f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x77000000);
            canvas.drawCircle(buttonX, buttonY, buttonRadius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.2f));
            paint.setColor(0x99FFFFFF);
            canvas.drawCircle(buttonX, buttonY, buttonRadius, paint);
            Drawable icon = stage >= 0.5f ? collapseIcon : expandIcon;
            if (icon != null) {
                int pad = Math.round(dp(5f));
                icon.setBounds(Math.round(buttonX - buttonRadius) + pad, Math.round(buttonY - buttonRadius) + pad,
                    Math.round(buttonX + buttonRadius) - pad, Math.round(buttonY + buttonRadius) - pad);
                icon.draw(canvas);
            }
            float tapPhase;
            if (progress < 0.18f) {
                tapPhase = progress / 0.18f;
            } else if (progress >= 0.58f && progress < 0.76f) {
                tapPhase = (progress - 0.58f) / 0.18f;
            } else {
                tapPhase = -1f;
            }
            if (tapPhase >= 0f) {
                float pulse = Math.min(1f, tapPhase / 0.7f);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.8f));
                paint.setColor(withAlpha(accent, Math.round(0xCC * (1f - pulse))));
                canvas.drawCircle(buttonX, buttonY, buttonRadius + dp(8f) * pulse, paint);
                float approach = tapPhase < 0.55f ? (1f - smooth(tapPhase / 0.55f)) : 0f;
                float fx = buttonX - dp(15f) * approach;
                float fy = buttonY + dp(17f) * approach;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xF2FFFFFF);
                canvas.drawCircle(fx, fy, dp(7f), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.8f));
                paint.setColor(accent);
                canvas.drawCircle(fx, fy, dp(7f), paint);
            }
        } else {
            float laneTop = top + phoneHeight * 0.20f;
            float laneBottom = top + phoneHeight * 0.80f;
            drawLane(canvas, left + dp(7f), laneTop, laneBottom, side == 0, accent);
            drawLane(canvas, right - dp(7f), laneTop, laneBottom, side == 1, accent);

            // Finger dot moving along the active edge.
            if (side >= 0) {
                float laneX = side == 0 ? left + dp(7f) : right - dp(7f);
                float fingerY = laneTop + dp(8f) + (laneBottom - laneTop - dp(16f)) * fingerT;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0x44000000);
                canvas.drawCircle(laneX + dp(1f), fingerY + dp(1.5f), dp(8f), paint);
                paint.setColor(0xF2FFFFFF);
                canvas.drawCircle(laneX, fingerY, dp(7.5f), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2f));
                paint.setColor(accent);
                canvas.drawCircle(laneX, fingerY, dp(7.5f), paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(withAlpha(accent, 0xAA));
                canvas.drawCircle(laneX, fingerY, dp(2.6f), paint);
            }
        }

        // Phone outline.
        rect.set(left, top, right, bottom);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(1f)));
        paint.setColor(0x33FFFFFF);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawLane(Canvas canvas, float cx, float top, float bottom, boolean active, int accent) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(active ? withAlpha(accent, 0x66) : 0x222F7BE0);
        rect.set(cx - dp(3.5f), top, cx + dp(3.5f), bottom);
        canvas.drawRoundRect(rect, dp(3.5f), dp(3.5f), paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.8f));
        paint.setColor(active ? accent : withAlpha(accent, 0x99));
        path.reset();
        path.moveTo(cx - dp(2.4f), top + dp(7f));
        path.lineTo(cx, top + dp(2f));
        path.lineTo(cx + dp(2.4f), top + dp(7f));
        path.moveTo(cx - dp(2.4f), bottom - dp(7f));
        path.lineTo(cx, bottom - dp(2f));
        path.lineTo(cx + dp(2.4f), bottom - dp(7f));
        canvas.drawPath(path, paint);
    }

    private static float smooth(float t) {
        float x = Math.max(0f, Math.min(1f, t));
        return x * x * (3f - 2f * x);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private float dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }
}
