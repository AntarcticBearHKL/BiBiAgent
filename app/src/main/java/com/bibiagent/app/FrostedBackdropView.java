package com.bibiagent.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Choreographer;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import androidx.core.view.ViewCompat;

/* JADX INFO: loaded from: classes3.dex */
final class FrostedBackdropView extends View {
    private static final long FRAME_INTERVAL_MS = 30;
    private static final int SAMPLE_DIV = 9;
    private static final long SURFACE_SEARCH_MS = 220;
    private static int globalPauseCount = 0;

    static void beginGlobalPause() {
        synchronized (FrostedBackdropView.class) {
            globalPauseCount += 1;
        }
    }

    static void endGlobalPause() {
        synchronized (FrostedBackdropView.class) {
            if (globalPauseCount > 0) globalPauseCount -= 1;
        }
    }

    private static boolean globallyPaused() {
        synchronized (FrostedBackdropView.class) {
            return globalPauseCount > 0;
        }
    }
    private float blurRadiusDp;
    private int[] blurTemp;
    private Bitmap blurred;
    private int capBottom;
    private int capLeft;
    private int capRight;
    private int capTop;
    private Bitmap captureBitmap;
    private int[] capturePixels;
    private boolean capturePaused;
    private boolean fadeBottom;
    private boolean fadeEdges;
    private int edgeWidth;
    private int edgeHeight;
    private LinearGradient edgeVerticalGradient;
    private LinearGradient edgeHorizontalGradient;
    private float fadeClearEnd;
    private LinearGradient fadeGradient;
    private int fadeHeight;
    private final PorterDuffXfermode fadeMode;
    private final Paint fadePaint;
    private float fadeSolidEnd;
    private int fadeWidth;
    private final Choreographer.FrameCallback frameCallback;
    private long frameIntervalMs;
    private boolean gpuBlur;
    private boolean gpuBlurEnabled;
    private long lastCaptureAt;
    private long lastSurfaceSearch;
    private final Handler main;
    private final Paint paint;
    private boolean pixelCopyPending;
    private int solidColor;
    private View sourceView;
    private SurfaceView surfaceView;
    private int tint;
    private Bitmap videoBitmap;
    private boolean videoFrameReady;
    private final Paint videoPaint;
    private final Rect videoRect;
    private int viewLeft;
    private int viewTop;

    FrostedBackdropView(Context context) {
        super(context);
        this.paint = new Paint(3);
        this.videoPaint = new Paint(3);
        this.fadePaint = new Paint(1);
        this.fadeMode = new PorterDuffXfermode(PorterDuff.Mode.DST_IN);
        this.main = new Handler(Looper.getMainLooper());
        this.capturePixels = new int[0];
        this.blurTemp = new int[0];
        this.capturePaused = false;
        this.frameIntervalMs = FRAME_INTERVAL_MS;
        this.tint = 0;
        this.solidColor = 0;
        this.fadeBottom = false;
        this.fadeEdges = false;
        this.edgeWidth = -1;
        this.edgeHeight = -1;
        this.blurRadiusDp = 26.0f;
        this.gpuBlur = false;
        this.gpuBlurEnabled = false;
        this.videoRect = new Rect();
        this.pixelCopyPending = false;
        this.videoFrameReady = false;
        this.lastSurfaceSearch = 0L;
        this.lastCaptureAt = 0L;
        this.fadeWidth = -1;
        this.fadeHeight = -1;
        this.fadeSolidEnd = 0.5f;
        this.fadeClearEnd = 0.82f;
        this.frameCallback = new Choreographer.FrameCallback() {
        final FrostedBackdropView f$0 = FrostedBackdropView.this; // from class: com.bibiagent.app.FrostedBackdropView.1
            @Override // android.view.Choreographer.FrameCallback
            public void doFrame(long frameTimeNanos) {
                if (!FrostedBackdropView.this.isAttachedToWindow() || FrostedBackdropView.this.capturePaused) {
                    return;
                }
                if (FrostedBackdropView.globallyPaused()) {
                    Choreographer.getInstance().postFrameCallback(this);
                    return;
                }
                long now = frameTimeNanos / 1000000;
                if (now - FrostedBackdropView.this.lastCaptureAt >= FrostedBackdropView.this.frameIntervalMs) {
                    FrostedBackdropView.this.lastCaptureAt = now;
                    FrostedBackdropView.this.capture();
                }
                Choreographer.getInstance().postFrameCallback(this);
            }
        };
        setWillNotDraw(false);
        setBackgroundColor(0);
    }

    void setSource(View view) {
        if (this.sourceView == view) {
            return;
        }
        this.sourceView = view;
        this.surfaceView = null;
        this.videoFrameReady = false;
        this.lastSurfaceSearch = 0L;
        invalidate();
    }

    void setTint(int color) {
        this.tint = color;
        invalidate();
    }

    void setSolidColor(int color) {
        if (this.solidColor == color) {
            return;
        }
        this.solidColor = color;
        if (color != 0) {
            Choreographer.getInstance().removeFrameCallback(this.frameCallback);
            this.pixelCopyPending = false;
            releaseBitmaps();
        } else if (isAttachedToWindow()) {
            this.lastCaptureAt = 0L;
            Choreographer.getInstance().postFrameCallback(this.frameCallback);
        }
        invalidate();
    }

    void setFrameIntervalMs(long value) {
        this.frameIntervalMs = Math.max(16L, value);
    }

    void setCapturePaused(boolean paused) {
        if (this.capturePaused == paused) {
            return;
        }
        this.capturePaused = paused;
        Choreographer.getInstance().removeFrameCallback(this.frameCallback);
        if (!paused && isAttachedToWindow() && this.solidColor == 0) {
            this.lastCaptureAt = 0L;
            Choreographer.getInstance().postFrameCallback(this.frameCallback);
            invalidate();
        }
    }

    void setFadeBottom(boolean value) {
        if (this.fadeBottom == value) {
            return;
        }
        this.fadeBottom = value;
        invalidate();
    }

    void setFadeEdges(boolean value) {
        if (this.fadeEdges == value) {
            return;
        }
        this.fadeEdges = value;
        this.edgeVerticalGradient = null;
        this.edgeHorizontalGradient = null;
        invalidate();
    }

    void setFadeStops(float solidEnd, float clearEnd) {
        float solid = Math.max(0.0f, Math.min(0.96f, solidEnd));
        float clear = Math.max(0.01f + solid, Math.min(1.0f, clearEnd));
        if (Math.abs(this.fadeSolidEnd - solid) < 0.001f && Math.abs(this.fadeClearEnd - clear) < 0.001f) {
            return;
        }
        this.fadeSolidEnd = solid;
        this.fadeClearEnd = clear;
        this.fadeGradient = null;
        this.fadeWidth = -1;
        invalidate();
    }

    void setBlurRadiusDp(float value) {
        this.blurRadiusDp = Math.max(4.0f, Math.min(60.0f, value));
        updateRenderEffect();
    }

    void setGpuBlurEnabled(boolean value) {
        if (this.gpuBlurEnabled == value) {
            return;
        }
        this.gpuBlurEnabled = value;
        if (!value) {
            setRenderEffect(null);
            this.gpuBlur = false;
        } else {
            updateRenderEffect();
        }
        invalidate();
    }

    private void updateRenderEffect() {
        if (!this.gpuBlurEnabled || Build.VERSION.SDK_INT < 31) {
            this.gpuBlur = false;
            return;
        }
        float radius = this.blurRadiusDp * getResources().getDisplayMetrics().density;
        setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
        this.gpuBlur = true;
    }

    @Override // android.view.View
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        this.lastCaptureAt = 0L;
        updateRenderEffect();
        if (this.solidColor == 0 && !this.capturePaused) {
            Choreographer.getInstance().postFrameCallback(this.frameCallback);
        }
    }

    @Override // android.view.View
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        Choreographer.getInstance().removeFrameCallback(this.frameCallback);
        this.pixelCopyPending = false;
        this.surfaceView = null;
        releaseBitmaps();
    }

    @Override // android.view.View
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        this.fadeGradient = null;
        this.fadeWidth = -1;
        this.edgeVerticalGradient = null;
        this.edgeHorizontalGradient = null;
        this.edgeWidth = -1;
        this.edgeHeight = -1;
        this.lastCaptureAt = 0L;
    }

    private void releaseBitmaps() {
        if (this.blurred != null) {
            this.blurred = null;
        }
        if (this.captureBitmap != null) {
            this.captureBitmap = null;
        }
        if (this.videoBitmap != null) {
            this.videoBitmap = null;
        }
        this.videoFrameReady = false;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void capture() {
        if (this.capturePaused || this.solidColor != 0 || globallyPaused()) {
            return;
        }
        View source = this.sourceView;
        int width = getWidth();
        int height = getHeight();
        if (source == null || width <= 0 || height <= 0 || getWindowVisibility() != 0 || !isShown()) {
            return;
        }
        if (!source.isShown()) {
            return;
        }
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        if (sourceWidth > 1 && sourceHeight > 1) {
            int[] self = new int[2];
            int[] origin = new int[2];
            getLocationInWindow(self);
            source.getLocationInWindow(origin);
            this.viewLeft = self[0] - origin[0];
            this.viewTop = self[1] - origin[1];
            float density = getResources().getDisplayMetrics().density;
            int pad = Math.round(this.blurRadiusDp * density);
            this.capLeft = Math.max(0, this.viewLeft - pad);
            this.capTop = Math.max(0, this.viewTop - pad);
            this.capRight = Math.min(sourceWidth, this.viewLeft + width + pad);
            this.capBottom = Math.min(sourceHeight, this.viewTop + height + pad);
            if (this.capRight - this.capLeft >= 2 && this.capBottom - this.capTop >= 2) {
                int sampleWidth = Math.max(10, (this.capRight - this.capLeft) / 9);
                int i = 8;
                int sampleHeight = Math.max(8, (this.capBottom - this.capTop) / 9);
                while (sampleWidth * sampleHeight > 90000) {
                    sampleWidth = Math.max(i, (sampleWidth * 3) / 4);
                    sampleHeight = Math.max(6, (sampleHeight * 3) / 4);
                    i = 8;
                }
                if (this.captureBitmap == null || this.captureBitmap.getWidth() != sampleWidth || this.captureBitmap.getHeight() != sampleHeight) {
                    if (this.captureBitmap != null) {
                    }
                    this.captureBitmap = Bitmap.createBitmap(sampleWidth, sampleHeight, Bitmap.Config.ARGB_8888);
                    if (this.blurred != null) {
                    }
                    this.blurred = Bitmap.createBitmap(sampleWidth, sampleHeight, Bitmap.Config.ARGB_8888);
                    this.capturePixels = new int[sampleWidth * sampleHeight];
                    this.blurTemp = new int[sampleWidth * sampleHeight];
                }
                Canvas canvas = new Canvas(this.captureBitmap);
                canvas.drawColor(0, PorterDuff.Mode.CLEAR);
                float scaleX = (float) sampleWidth / (float) (this.capRight - this.capLeft);
                float scaleY = (float) sampleHeight / (float) (this.capBottom - this.capTop);
                canvas.save();
                canvas.scale(scaleX, scaleY);
                canvas.translate(-this.capLeft, -this.capTop);
                canvas.clipRect(this.capLeft, this.capTop, this.capRight, this.capBottom);
                try {
                    source.draw(canvas);
                } catch (Throwable th) {
                }
                synchronizeVideo(source, origin, canvas);
                canvas.restore();
                this.captureBitmap.getPixels(this.capturePixels, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight);
                if (!this.gpuBlur) {
                    int radius = Math.max(2, Math.round((this.blurRadiusDp * density) / 9.0f));
                    int limit = Math.max(2, Math.min(sampleWidth, sampleHeight) / 3);
                    int radius2 = Math.min(radius, limit);
                    boxBlur(this.capturePixels, this.blurTemp, sampleWidth, sampleHeight, radius2);
                    boxBlur(this.capturePixels, this.blurTemp, sampleWidth, sampleHeight, Math.max(1, radius2 / 2));
                }
                this.blurred.setPixels(this.capturePixels, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight);
                invalidate();
            }
        }
    }

    private void synchronizeVideo(View source, int[] sourceOrigin, Canvas canvas) {
        long now = System.currentTimeMillis();
        boolean usable = (this.surfaceView == null || !this.surfaceView.isShown() || this.surfaceView.getHolder().getSurface() == null || !this.surfaceView.getHolder().getSurface().isValid() || this.surfaceView.getWindowToken() == null) ? false : true;
        if (!usable && now - this.lastSurfaceSearch >= SURFACE_SEARCH_MS) {
            this.lastSurfaceSearch = now;
            int[] self = new int[2];
            getLocationInWindow(self);
            Rect blurWindow = new Rect(self[0], self[1], self[0] + getWidth(), self[1] + getHeight());
            SurfaceView found = findSurface(source, blurWindow);
            if (found != this.surfaceView) {
                this.surfaceView = found;
                this.videoFrameReady = false;
            }
        }
        if (this.surfaceView == null) {
            return;
        }
        int[] surfaceOrigin = new int[2];
        this.surfaceView.getLocationInWindow(surfaceOrigin);
        int[] self2 = new int[2];
        getLocationInWindow(self2);
        Rect surfaceRect = new Rect(surfaceOrigin[0], surfaceOrigin[1], surfaceOrigin[0] + this.surfaceView.getWidth(), surfaceOrigin[1] + this.surfaceView.getHeight());
        Rect blurRect = new Rect(self2[0], self2[1], self2[0] + getWidth(), self2[1] + getHeight());
        if (!Rect.intersects(surfaceRect, blurRect)) {
            this.videoFrameReady = false;
            return;
        }
        Rect intersection = new Rect(surfaceRect);
        intersection.intersect(blurRect);
        if (intersection.isEmpty()) {
            return;
        }
        if (!this.pixelCopyPending) {
            requestVideoFrame(intersection, surfaceOrigin);
        }
        if (this.videoFrameReady && this.videoBitmap != null) {
            RectF destination = new RectF(this.videoRect.left - sourceOrigin[0], this.videoRect.top - sourceOrigin[1], this.videoRect.right - sourceOrigin[0], this.videoRect.bottom - sourceOrigin[1]);
            canvas.drawBitmap(this.videoBitmap, (Rect) null, destination, this.videoPaint);
        }
    }

    private void requestVideoFrame(Rect intersection, int[] surfaceOrigin) {
        if (this.surfaceView == null) {
            return;
        }
        Rect src = new Rect(intersection);
        src.offset(-surfaceOrigin[0], -surfaceOrigin[1]);
        Rect bounds = new Rect(0, 0, this.surfaceView.getWidth(), this.surfaceView.getHeight());
        if (!src.intersect(bounds) || src.isEmpty()) {
            return;
        }
        int sampleWidth = Math.max(6, intersection.width() / 9);
        int sampleHeight = Math.max(6, intersection.height() / 9);
        if (this.videoBitmap == null || this.videoBitmap.getWidth() != sampleWidth || this.videoBitmap.getHeight() != sampleHeight) {
            if (this.videoBitmap != null) {
            }
            this.videoBitmap = Bitmap.createBitmap(sampleWidth, sampleHeight, Bitmap.Config.ARGB_8888);
        }
        this.videoRect.set(intersection);
        this.pixelCopyPending = true;
        try {
            PixelCopy.request(this.surfaceView, src, this.videoBitmap, new PixelCopy.OnPixelCopyFinishedListener() {
        final FrostedBackdropView f$0 = FrostedBackdropView.this; // from class: com.bibiagent.app.FrostedBackdropView$$ExternalSyntheticLambda0
                @Override // android.view.PixelCopy.OnPixelCopyFinishedListener
                public final void onPixelCopyFinished(int i) {
                    this.f$0.lambda$requestVideoFrame$0(i);
                }
            }, this.main);
        } catch (Throwable th) {
            this.pixelCopyPending = false;
            this.videoFrameReady = false;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$requestVideoFrame$0(int result) {
        this.pixelCopyPending = false;
        if (result == 0) {
            this.videoFrameReady = true;
            invalidate();
        } else {
            this.videoFrameReady = false;
        }
    }

    private SurfaceView findSurface(View root, Rect window) {
        if (root == null || !root.isShown()) {
            return null;
        }
        SurfaceView found = null;
        if (root instanceof SurfaceView) {
            SurfaceView candidate = (SurfaceView) root;
            if (candidate.getVisibility() != 0 || !candidate.isShown() || candidate.getHolder().getSurface() == null || !candidate.getHolder().getSurface().isValid()) {
                return null;
            }
            int[] location = new int[2];
            candidate.getLocationInWindow(location);
            Rect rect = new Rect(location[0], location[1], location[0] + candidate.getWidth(), location[1] + candidate.getHeight());
            if (!Rect.intersects(rect, window)) {
                return null;
            }
            return candidate;
        }
        if (!(root instanceof ViewGroup)) {
            return null;
        }
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            SurfaceView child = findSurface(group.getChildAt(i), window);
            if (child != null) {
                found = child;
            }
        }
        return found;
    }

    private void drawEdgeFade(Canvas canvas) {
        if (this.edgeVerticalGradient == null || this.edgeWidth != getWidth() || this.edgeHeight != getHeight()) {
            this.edgeWidth = getWidth();
            this.edgeHeight = getHeight();
            this.edgeVerticalGradient = new LinearGradient(0.0f, 0.0f, 0.0f, this.edgeHeight, new int[]{0, ViewCompat.MEASURED_STATE_MASK, ViewCompat.MEASURED_STATE_MASK, 0}, new float[]{0.0f, 0.15f, 0.85f, 1.0f}, Shader.TileMode.CLAMP);
            this.edgeHorizontalGradient = new LinearGradient(0.0f, 0.0f, this.edgeWidth, 0.0f, new int[]{0, ViewCompat.MEASURED_STATE_MASK, ViewCompat.MEASURED_STATE_MASK}, new float[]{0.0f, 0.3f, 1.0f}, Shader.TileMode.CLAMP);
        }
        this.fadePaint.setShader(this.edgeVerticalGradient);
        this.fadePaint.setXfermode(this.fadeMode);
        canvas.drawRect(0.0f, 0.0f, getWidth(), getHeight(), this.fadePaint);
        this.fadePaint.setShader(this.edgeHorizontalGradient);
        canvas.drawRect(0.0f, 0.0f, getWidth(), getHeight(), this.fadePaint);
        this.fadePaint.setShader(null);
        this.fadePaint.setXfermode(null);
    }

    @Override // android.view.View
    protected void onDraw(Canvas canvas) {
        if (this.solidColor != 0) {
            if (this.fadeEdges) {
                int solidSave = canvas.saveLayer(0.0f, 0.0f, getWidth(), getHeight(), null);
                canvas.drawColor(this.solidColor);
                drawEdgeFade(canvas);
                canvas.restoreToCount(solidSave);
            } else {
                canvas.drawColor(this.solidColor);
            }
            return;
        }
        if (this.blurred != null && !this.blurred.isRecycled() && getWidth() > 0 && getHeight() > 0) {
            int capWidth = this.capRight - this.capLeft;
            int capHeight = this.capBottom - this.capTop;
            if (capWidth <= 0 || capHeight <= 0) {
                return;
            }
            float scaleX = (float) this.blurred.getWidth() / (float) capWidth;
            float scaleY = (float) this.blurred.getHeight() / (float) capHeight;
            Rect src = new Rect(Math.round((this.viewLeft - this.capLeft) * scaleX), Math.round((this.viewTop - this.capTop) * scaleY), Math.round(((this.viewLeft - this.capLeft) + getWidth()) * scaleX), Math.round(((this.viewTop - this.capTop) + getHeight()) * scaleY));
            src.left = Math.max(0, Math.min(this.blurred.getWidth() - 1, src.left));
            src.top = Math.max(0, Math.min(this.blurred.getHeight() - 1, src.top));
            src.right = Math.max(src.left + 1, Math.min(this.blurred.getWidth(), src.right));
            src.bottom = Math.max(src.top + 1, Math.min(this.blurred.getHeight(), src.bottom));
            Rect dst = new Rect(0, 0, getWidth(), getHeight());
            if (!this.fadeBottom && !this.fadeEdges && this.tint == 0) {
                canvas.drawBitmap(this.blurred, src, dst, this.paint);
                return;
            }
            int save = canvas.saveLayer(0.0f, 0.0f, getWidth(), getHeight(), null);
            canvas.drawBitmap(this.blurred, src, dst, this.paint);
            if (this.tint != 0) {
                canvas.drawColor(this.tint);
            }
            if (this.fadeEdges) {
                drawEdgeFade(canvas);
            }
            if (this.fadeBottom) {
                if (this.fadeGradient == null || this.fadeWidth != getWidth() || this.fadeHeight != getHeight()) {
                    this.fadeWidth = getWidth();
                    this.fadeHeight = getHeight();
                    this.fadeGradient = new LinearGradient(0.0f, 0.0f, 0.0f, this.fadeHeight, new int[]{ViewCompat.MEASURED_STATE_MASK, ViewCompat.MEASURED_STATE_MASK, 0}, new float[]{0.0f, this.fadeSolidEnd, this.fadeClearEnd}, Shader.TileMode.CLAMP);
                }
                this.fadePaint.setShader(this.fadeGradient);
                this.fadePaint.setXfermode(this.fadeMode);
                canvas.drawRect(0.0f, 0.0f, getWidth(), getHeight(), this.fadePaint);
                this.fadePaint.setShader(null);
                this.fadePaint.setXfermode(null);
            }
            canvas.restoreToCount(save);
        }
    }

    private static void boxBlur(int[] pixels, int[] temp, int width, int height, int radius) {
        int y;
        int x;
        int i = width;
        int addColor = 1;
        if (radius < 1 || i < 2 || height < 2) {
            return;
        }
        int window = (radius * 2) + 1;
        int y2 = 0;
        while (true) {
            int i2 = 0;
            if (y2 >= height) {
                break;
            }
            int row = y2 * i;
            int a = 0;
            int r = 0;
            int g = 0;
            int b = 0;
            int i3 = -radius;
            while (i3 <= radius) {
                if (i3 < 0) {
                    x = 0;
                } else {
                    x = i3 >= i ? i - 1 : i3;
                }
                int color = pixels[row + x];
                a += color >>> 24;
                r += (color >> 16) & 255;
                g += (color >> 8) & 255;
                b += color & 255;
                i3++;
            }
            int x2 = 0;
            while (x2 < i) {
                temp[row + x2] = ((a / window) << 24) | ((r / window) << 16) | ((g / window) << 8) | (b / window);
                int removeX = Math.max(i2, x2 - radius);
                int addX = Math.min(i - 1, x2 + radius + addColor);
                int removeColor = pixels[row + removeX];
                int addColor2 = pixels[row + addX];
                a += (addColor2 >>> 24) - (removeColor >>> 24);
                r += ((addColor2 >> 16) & 255) - ((removeColor >> 16) & 255);
                g += ((addColor2 >> 8) & 255) - ((removeColor >> 8) & 255);
                b += (addColor2 & 255) - (removeColor & 255);
                x2++;
                row = row;
                addColor = 1;
                i2 = 0;
            }
            y2++;
            addColor = 1;
        }
        int x3 = 0;
        while (x3 < i) {
            int a2 = 0;
            int r2 = 0;
            int g2 = 0;
            int b2 = 0;
            int i4 = -radius;
            while (i4 <= radius) {
                if (i4 < 0) {
                    y = 0;
                } else {
                    y = i4 >= height ? height - 1 : i4;
                }
                int color2 = temp[(y * i) + x3];
                a2 += color2 >>> 24;
                r2 += (color2 >> 16) & 255;
                g2 += (color2 >> 8) & 255;
                b2 += color2 & 255;
                i4++;
            }
            int y3 = 0;
            while (y3 < height) {
                int index = (y3 * i) + x3;
                pixels[index] = ((a2 / window) << 24) | ((r2 / window) << 16) | ((g2 / window) << 8) | (b2 / window);
                int removeY = Math.max(0, y3 - radius);
                int addY = Math.min(height - 1, y3 + radius + 1);
                int removeColor2 = temp[(removeY * i) + x3];
                int addColor3 = temp[(addY * i) + x3];
                a2 += (addColor3 >>> 24) - (removeColor2 >>> 24);
                r2 += ((addColor3 >> 16) & 255) - ((removeColor2 >> 16) & 255);
                g2 += ((addColor3 >> 8) & 255) - ((removeColor2 >> 8) & 255);
                b2 += (addColor3 & 255) - (removeColor2 & 255);
                y3++;
                i = width;
            }
            x3++;
            i = width;
        }
    }
}
