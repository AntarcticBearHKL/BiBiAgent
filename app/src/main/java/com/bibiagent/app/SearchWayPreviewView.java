package com.bibiagent.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Small animated previews for the two ways to open search. */
final class SearchWayPreviewView extends View {
    static final int MODE_TOOLBAR_CLICK = 0;
    static final int MODE_EDGE_SWIPE = 1;

    private final int mode;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private ValueAnimator animator;
    private float phase;

    SearchWayPreviewView(Context context, int mode) {
        super(context);
        this.mode = mode == MODE_EDGE_SWIPE ? MODE_EDGE_SWIPE : MODE_TOOLBAR_CLICK;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(mode == MODE_TOOLBAR_CLICK ? 2000L : 2600L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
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
        int accent = NativeTheme.navBlue(getContext());
        float radius = dp(12f);
        rect.set(0.5f, 0.5f, width - 0.5f, height - 0.5f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(NativeTheme.isDark(getContext()) ? 0xFF171922 : 0xFFF1F4FA);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(0.8f));
        paint.setColor(NativeTheme.hairline(getContext()));
        canvas.drawRoundRect(rect, radius, radius, paint);

        int save = canvas.save();
        path.reset();
        path.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.clipPath(path);
        if (mode == MODE_TOOLBAR_CLICK) {
            drawToolbarClick(canvas, width, height, accent);
        } else {
            drawEdgeSwipe(canvas, width, height, accent);
        }
        canvas.restoreToCount(save);
    }

    private void drawToolbarClick(Canvas canvas, int width, int height, int accent) {
        boolean dark = NativeTheme.isDark(getContext());
        float left = dp(9f);
        float right = width - dp(9f);
        float top = dp(5f);
        float bottom = height - dp(5f);
        rect.set(left, top, right, bottom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(dark ? 0xFF20232E : 0xFFFFFFFF);
        canvas.drawRoundRect(rect, dp(9f), dp(9f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(0.8f));
        paint.setColor(NativeTheme.hairline(getContext()));
        canvas.drawRoundRect(rect, dp(9f), dp(9f), paint);

        String[] labels = {"视频流", "动态", "搜索", "设置"};
        float rowH = (bottom - top) / labels.length;
        int selected = 2;
        for (int i = 0; i < labels.length; i += 1) {
            float rTop = top + i * rowH;
            if (i == selected) {
                rect.set(left + dp(3f), rTop + dp(1.5f), right - dp(3f), rTop + rowH - dp(1.5f));
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(withAlpha(accent, 0x24));
                canvas.drawRoundRect(rect, dp(6f), dp(6f), paint);
            }
            float dotX = left + dp(11f);
            float cy = rTop + rowH / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(i == selected ? accent : withAlpha(NativeTheme.secondary(getContext()), 0x88));
            canvas.drawCircle(dotX, cy, dp(2.4f), paint);
            paint.setTypeface(i == selected ? NativeTheme.titleTypeface() : NativeTheme.bodyTypeface());
            paint.setTextSize(dp(7.4f));
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setColor(i == selected ? accent : NativeTheme.secondary(getContext()));
            Paint.FontMetrics fm = paint.getFontMetrics();
            float baseline = cy - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(labels[i], dotX + dp(6f), baseline, paint);
        }

        // Pulsing tap near the search row.
        float pulse = 0.5f + 0.5f * (float) Math.sin(phase * Math.PI * 2f * 2f);
        float tapX = right - dp(15f);
        float tapY = top + selected * rowH + rowH / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.2f));
        paint.setColor(withAlpha(accent, Math.round(0xCC * (1f - pulse * 0.65f))));
        canvas.drawCircle(tapX, tapY, dp(4f) + dp(5f) * pulse, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xF5FFFFFF);
        canvas.drawCircle(tapX, tapY, dp(4.5f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.4f));
        paint.setColor(accent);
        canvas.drawCircle(tapX, tapY, dp(4.5f), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent);
        canvas.drawCircle(tapX, tapY, dp(1.6f), paint);
        paint.setTypeface(null);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawEdgeSwipe(Canvas canvas, int width, int height, int accent) {
        float progress = phase % 1f;
        float open;
        if (progress < 0.14f) {
            open = 0f;
        } else if (progress < 0.52f) {
            open = smooth((progress - 0.14f) / 0.38f);
        } else if (progress < 0.76f) {
            open = 1f;
        } else {
            open = 1f - smooth((progress - 0.76f) / 0.24f);
        }
        boolean dark = NativeTheme.isDark(getContext());
        // Mini feed skeleton.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(dark ? 0xFF282B36 : 0xFFE4E7EF);
        float cardW = (width - dp(16f)) / 2f;
        float cardH = dp(22f);
        for (int row = 0; row < 2; row += 1) {
            for (int col = 0; col < 2; col += 1) {
                float left = dp(5f) + col * (cardW + dp(2f));
                float top = dp(6f) + row * (cardH + dp(6f));
                rect.set(left, top, left + cardW, top + cardH);
                canvas.drawRoundRect(rect, dp(4f), dp(4f), paint);
            }
        }
        // Right edge lane only: the left edge stays reserved for system back.
        paint.setStyle(Paint.Style.FILL);
        float lanePulse = 0.5f + 0.5f * (float) Math.sin(phase * Math.PI * 2f * 2f);
        paint.setColor(withAlpha(accent, 0x55 + Math.round(0x50 * lanePulse)));
        rect.set(width - dp(3.5f), dp(12f), width, height - dp(12f));
        canvas.drawRoundRect(rect, dp(2f), dp(2f), paint);

        // Search panel sliding in from the right.
        float panelW = width * 0.64f;
        float panelLeft = width - panelW * open;
        rect.set(panelLeft, 0f, width, height);
        paint.setColor(dark ? 0xFF1C1F29 : 0xFFFDFDFF);
        canvas.drawRect(rect, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1f));
        paint.setColor(withAlpha(accent, 0x66));
        canvas.drawLine(panelLeft, 0f, panelLeft, height, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(dark ? 0xFF2A2E3A : 0xFFEDF0F6);
        rect.set(panelLeft + dp(7f), dp(10f), width - dp(7f), dp(22f));
        canvas.drawRoundRect(rect, dp(6f), dp(6f), paint);
        paint.setColor(withAlpha(accent, 0xCC));
        canvas.drawCircle(panelLeft + dp(14f), dp(16f), dp(2.6f), paint);
        paint.setColor(dark ? 0xFF444A5A : 0xFFD5DAE5);
        for (int i = 0; i < 3; i += 1) {
            rect.set(panelLeft + dp(8f), dp(30f) + i * dp(13f), width - dp(9f) - i * dp(5f),
                dp(36f) + i * dp(13f));
            canvas.drawRoundRect(rect, dp(3f), dp(3f), paint);
        }

        // Finger dragging inward from the right edge while opening.
        if (open > 0.01f && open < 0.999f || progress < 0.76f) {
            float drag = progress < 0.14f ? progress / 0.14f : (progress < 0.52f ? (progress - 0.14f) / 0.38f : 1f);
            if (progress >= 0.76f) drag = 1f - (progress - 0.76f) / 0.24f;
            float fingerX = width - dp(14f) - dp(54f) * Math.max(0f, Math.min(1f, drag));
            float fingerY = height * 0.55f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x33000000);
            canvas.drawCircle(fingerX + dp(1f), fingerY + dp(1f), dp(7f), paint);
            paint.setColor(0xF5FFFFFF);
            canvas.drawCircle(fingerX, fingerY, dp(6.5f), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(accent);
            canvas.drawCircle(fingerX, fingerY, dp(6.5f), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(accent);
            canvas.drawCircle(fingerX, fingerY, dp(2.2f), paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.5f));
            paint.setColor(accent);
            float arrowX = width - dp(8f);
            float arrowY = height * 0.25f;
            float nudge = dp(2f) * (1f - lanePulse);
            path.reset();
            path.moveTo(arrowX - dp(1f) - nudge, arrowY - dp(4f));
            path.lineTo(arrowX - dp(5f) - nudge, arrowY);
            path.lineTo(arrowX - dp(1f) - nudge, arrowY + dp(4f));
            canvas.drawPath(path, paint);
        }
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
