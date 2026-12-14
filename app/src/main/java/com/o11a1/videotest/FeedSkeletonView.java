package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/* JADX INFO: static loading skeleton for the three home feed layouts. */
final class FeedSkeletonView extends View {
    private int mode = HomeFeedLayout.LIST;
    private final Paint paint = new Paint(1);
    private final Paint textPaint = new Paint(1);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    FeedSkeletonView(Context context) {
        super(context);
        this.textPaint.setTypeface(NativeTheme.bodyTypeface());
        this.textPaint.setTextSize(NativeTheme.dp(context, 12.0f));
        this.textPaint.setTextAlign(Paint.Align.CENTER);
    }

    void setMode(int value) {
        int safe = Math.max(0, Math.min(2, value));
        if (this.mode == safe) {
            return;
        }
        this.mode = safe;
        invalidate();
    }

    @Override // android.view.View
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        boolean dark = NativeTheme.isDark(getContext());
        boolean immersive = this.mode == HomeFeedLayout.IMMERSIVE;
        int background = immersive ? 0xFF050507 : (dark ? 0xFF000000 : 0xFFFFFFFF);
        int block = immersive ? 0xFF1A1A20 : (dark ? 0xFF222228 : 0xFFE9E9EF);
        int blockStrong = immersive ? 0xFF272730 : (dark ? 0xFF2E2E36 : 0xFFDCDCE4);
        int accent = immersive ? 0xFF3B3B46 : (dark ? 0xFF38383F : 0xFFC6C6CF);
        canvas.drawColor(background);
        if (this.mode == HomeFeedLayout.IMMERSIVE) {
            drawImmersive(canvas, width, height, block, blockStrong, accent);
        } else if (this.mode == HomeFeedLayout.GRID) {
            drawGrid(canvas, width, block, blockStrong, accent);
        } else {
            drawList(canvas, width, block, blockStrong, accent);
        }
    }

    private void drawList(Canvas canvas, int width, int block, int blockStrong, int accent) {
        int margin = dp(16.0f);
        int contentWidth = width - (margin * 2);
        int thumbnailHeight = (contentWidth * 9) / 16;
        int top = statusBar() + dp(22.0f);
        this.textPaint.setColor(accent);
        canvas.drawText("正在加载…", width / 2.0f, top, this.textPaint);
        top += dp(18.0f);
        for (int i = 0; i < 4 && top < getHeight(); i++) {
            drawBlock(canvas, margin, top, margin + contentWidth, top + thumbnailHeight, dp(12.0f), block);
            top += thumbnailHeight + dp(14.0f);
            drawBlock(canvas, margin, top, margin + (contentWidth * 0.72f), top + dp(15.0f), dp(4.0f), blockStrong);
            top += dp(23.0f);
            drawBlock(canvas, margin, top, margin + (contentWidth * 0.46f), top + dp(15.0f), dp(4.0f), block);
            top += dp(25.0f);
            drawBlock(canvas, margin, top, margin + (contentWidth * 0.3f), top + dp(10.0f), dp(4.0f), accent);
            top += dp(36.0f);
        }
    }

    private void drawGrid(Canvas canvas, int width, int block, int blockStrong, int accent) {
        int margin = dp(4.0f);
        int gap = dp(6.0f);
        int cardWidth = (width - (margin * 2) - gap) / 2;
        int thumbnailHeight = (cardWidth * 9) / 16;
        int top = statusBar() + dp(14.0f);
        this.textPaint.setColor(accent);
        canvas.drawText("正在加载…", width / 2.0f, top, this.textPaint);
        top += dp(18.0f);
        for (int row = 0; row < 4 && top < getHeight(); row++) {
            for (int column = 0; column < 2; column++) {
                float left = margin + (column * (cardWidth + gap));
                float right = left + cardWidth;
                drawBlock(canvas, left, top, right, top + thumbnailHeight, dp(8.0f), block);
                drawBlock(canvas, left + dp(4.0f), top + thumbnailHeight + dp(8.0f), right - dp(4.0f), (top + thumbnailHeight) + dp(20.0f), dp(3.0f), blockStrong);
                drawBlock(canvas, left + dp(4.0f), top + thumbnailHeight + dp(24.0f), left + (cardWidth * 0.62f), (top + thumbnailHeight) + dp(36.0f), dp(3.0f), block);
                drawBlock(canvas, left + dp(4.0f), top + thumbnailHeight + dp(40.0f), left + (cardWidth * 0.36f), (top + thumbnailHeight) + dp(50.0f), dp(3.0f), accent);
            }
            top += thumbnailHeight + dp(58.0f);
        }
    }

    private void drawImmersive(Canvas canvas, int width, int height, int block, int blockStrong, int accent) {
        int videoHeight = Math.min(height - dp(120.0f), (width * 9) / 16);
        int videoTop = Math.max(dp(24.0f), ((height - videoHeight) / 2) - dp(24.0f));
        drawBlock(canvas, dp(8.0f), videoTop, width - dp(8.0f), videoTop + videoHeight, dp(14.0f), block);
        int centerX = width / 2;
        int centerY = videoTop + (videoHeight / 2);
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeWidth(dp(2.0f));
        this.paint.setStrokeCap(Paint.Cap.ROUND);
        this.paint.setStrokeJoin(Paint.Join.ROUND);
        this.paint.setColor(accent);
        this.path.reset();
        this.path.moveTo(centerX - dp(11.0f), centerY - dp(16.0f));
        this.path.lineTo(centerX - dp(11.0f), centerY + dp(16.0f));
        this.path.lineTo(centerX + dp(15.0f), centerY);
        this.path.close();
        canvas.drawPath(this.path, this.paint);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(blockStrong);
        canvas.drawCircle(width - dp(35.0f), videoTop + dp(62.0f), dp(25.0f), this.paint);
        int railTop = videoTop + dp(104.0f);
        for (int i = 0; i < 4; i++) {
            float iconTop = railTop + (i * dp(60.0f));
            drawBlock(canvas, width - dp(51.0f), iconTop, width - dp(19.0f), iconTop + dp(32.0f), dp(9.0f), blockStrong);
            drawBlock(canvas, width - dp(43.0f), iconTop + dp(38.0f), width - dp(27.0f), iconTop + dp(48.0f), dp(3.0f), accent);
        }
        int titleTop = height - dp(188.0f);
        drawBlock(canvas, dp(16.0f), titleTop, dp(16.0f) + (width * 0.56f), titleTop + dp(18.0f), dp(4.0f), blockStrong);
        drawBlock(canvas, dp(16.0f), titleTop + dp(24.0f), dp(16.0f) + (width * 0.4f), titleTop + dp(42.0f), dp(4.0f), blockStrong);
        drawBlock(canvas, dp(16.0f), titleTop + dp(52.0f), dp(16.0f) + dp(84.0f), titleTop + dp(62.0f), dp(4.0f), accent);
        this.textPaint.setColor(accent);
        canvas.drawText("正在加载视频…", centerX, centerY + dp(42.0f), this.textPaint);
    }

    private void drawBlock(Canvas canvas, float left, float top, float right, float bottom, float radius, int color) {
        this.paint.setColor(color);
        this.rect.set(left, top, right, bottom);
        canvas.drawRoundRect(this.rect, radius, radius, this.paint);
    }

    private int statusBar() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (id > 0) {
            return getResources().getDimensionPixelSize(id);
        }
        return dp(24.0f);
    }

    private int dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }
}
