package com.o11a1.videotest;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.IntConsumer;

/* Placeholder AI tab with the same header, swipe and scroll gestures as other detail tabs. */
final class AiTabView extends FrameLayout {
    private final Context context;
    private ContentScrollListener scrollListener;
    private float swipeDownX;
    private float swipeDownY;
    private boolean swipeHorizontal;
    private IntConsumer swipeListener;
    private boolean swipeTracking;

    AiTabView(Context context) {
        super(context);
        this.context = context;
        this.swipeDownX = 0.0f;
        this.swipeDownY = 0.0f;
        this.swipeTracking = false;
        this.swipeHorizontal = false;
        setBackgroundColor(NativeTheme.surface(context));
        ScrollView scroll = new ScrollView(context);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setPadding(0, NativeTheme.dp(context, 56.0f), 0, 0);
        scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override // android.view.View.OnScrollChangeListener
            public void onScrollChange(View view, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                int dy = scrollY - oldScrollY;
                if (dy != 0 && AiTabView.this.scrollListener != null) {
                    AiTabView.this.scrollListener.onContentScroll(dy, scrollY);
                }
            }
        });
        FrameLayout contentHost = new FrameLayout(context);
        contentHost.setBackgroundColor(NativeTheme.surface(context));
        contentHost.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        addView(contentHost, new FrameLayout.LayoutParams(-1, -1));
        FrostedBackdropView headerBlur = new FrostedBackdropView(context);
        headerBlur.setSource(contentHost);
        headerBlur.setSolidColor(NativeTheme.solidGlassColor(context));
        headerBlur.setFrameIntervalMs(30L);
        headerBlur.setBlurRadiusDp(44.0f);
        headerBlur.setGpuBlurEnabled(false);
        FrameLayout.LayoutParams headerBlurParams = new FrameLayout.LayoutParams(-1, NativeTheme.dp(context, 56.0f));
        headerBlurParams.gravity = Gravity.TOP;
        addView(headerBlur, headerBlurParams);
        FrameLayout headerBar = new FrameLayout(context);
        headerBar.setBackgroundColor(NativeTheme.glassBarColor(context));
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(-1, NativeTheme.dp(context, 56.0f));
        headerParams.gravity = Gravity.TOP;
        addView(headerBar, headerParams);
        TextView headerTitle = new TextView(context);
        headerTitle.setText("AI");
        headerTitle.setTextColor(NativeTheme.foreground(context));
        headerTitle.setTextSize(2, 15.0f);
        headerTitle.setTypeface(NativeTheme.bodyTypeface());
        headerTitle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams headerTitleParams = new FrameLayout.LayoutParams(-2, -1);
        headerTitleParams.leftMargin = NativeTheme.dp(context, 18.0f);
        headerBar.addView(headerTitle, headerTitleParams);
        View headerLine = new View(context);
        headerLine.setBackgroundColor(NativeTheme.hairline(context));
        FrameLayout.LayoutParams headerLineParams = new FrameLayout.LayoutParams(-1, Math.max(1, NativeTheme.dp(context, 0.5f)));
        headerLineParams.gravity = Gravity.BOTTOM;
        headerLineParams.leftMargin = NativeTheme.dp(context, 18.0f);
        headerLineParams.rightMargin = NativeTheme.dp(context, 18.0f);
        headerBar.addView(headerLine, headerLineParams);
        FrameLayout page = new FrameLayout(context);
        page.setPadding(0, 0, 0, NativeTheme.dp(context, 118.0f));
        TextView notice = new TextView(context);
        notice.setText("正在开发");
        notice.setTextColor(NativeTheme.secondary(context));
        notice.setTextSize(2, 14.0f);
        notice.setTypeface(NativeTheme.bodyTypeface());
        notice.setGravity(Gravity.CENTER);
        page.addView(notice, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -1));
    }

    void setOnSwipeListener(IntConsumer value) {
        this.swipeListener = value;
    }

    void setOnContentScrollListener(ContentScrollListener value) {
        this.scrollListener = value;
    }

    @Override // android.view.ViewGroup
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case 0:
                this.swipeDownX = event.getX();
                this.swipeDownY = event.getY();
                this.swipeTracking = true;
                this.swipeHorizontal = false;
                return false;
            case 1:
            default:
                return false;
            case 2:
                if (!this.swipeTracking) {
                    return false;
                }
                float dx = event.getX() - this.swipeDownX;
                float dy = event.getY() - this.swipeDownY;
                float slop = NativeTheme.dp(this.context, 14.0f);
                if (Math.abs(dx) <= slop || Math.abs(dx) <= Math.abs(dy) * 1.4f) {
                    return false;
                }
                this.swipeHorizontal = true;
                return true;
        }
    }

    @Override // android.view.View
    public boolean onTouchEvent(MotionEvent event) {
        if (!this.swipeHorizontal) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case 1:
            case 3:
                float dx = event.getX() - this.swipeDownX;
                if (Math.abs(dx) > NativeTheme.dp(this.context, 40.0f) && this.swipeListener != null) {
                    this.swipeListener.accept(dx < 0.0f ? 1 : -1);
                }
                this.swipeHorizontal = false;
                this.swipeTracking = false;
                return true;
            case 2:
                return true;
            default:
                return true;
        }
    }
}
