package com.bibiagent.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Home search guide: same full-screen preview/tab/swipe onboarding language as
 * the home mode guide. Explains the always-available toolbar search button and
 * the optional left/right edge swipe to open search, with the enable toggle.
 */
final class HomeSearchGuideView extends FrameLayout {
    static final String KEY = "search_guide";

    interface Listener {
        void onDismiss(HomeSearchGuideView view);
    }

    private static final int WAY_TOOLBAR = 0;
    private static final int WAY_EDGE = 1;

    private Listener listener;
    private final int touchSlop;
    private final int statusInset;
    private final int navigationInset;

    private FrameLayout previewFrame;
    private SearchWayPreviewView toolbarPreview;
    private SearchWayPreviewView edgePreview;
    private LinearLayout sheet;
    private TextView toolbarTab;
    private TextView edgeTab;
    private LinearLayout toggleRow;
    private TextView toggleHint;
    private SettingsToggle toggle;
    private TextView dismissButton;

    private int selectedWay = WAY_TOOLBAR;
    private float pagePosition;
    private boolean dragging;
    private float downX;
    private float downY;
    private float downPosition;
    private VelocityTracker velocityTracker;
    private ValueAnimator pageAnimator;
    private boolean dismissed;
    private boolean finished;

    HomeSearchGuideView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.statusInset = systemDimension("status_bar_height", 24);
        this.navigationInset = systemDimension("navigation_bar_height", 0);
        this.pagePosition = 0f;
        setBackgroundColor(NativeTheme.background(context));
        setClickable(true);
        setFocusable(true);
        setWillNotDraw(false);
        build();
    }

    void dismiss() {
        if (dismissed) return;
        dismissed = true;
        finished = true;
        cancelPageAnimator();
        recycleVelocity();
        if (listener != null) listener.onDismiss(this);
    }

    /** Back dismisses this single-step guide. */
    boolean handleBack() {
        dismiss();
        return true;
    }

    void destroy() {
        dismissed = true;
        finished = true;
        cancelPageAnimator();
        recycleVelocity();
        if (toolbarPreview != null) toolbarPreview.stopAnimation();
        if (edgePreview != null) edgePreview.stopAnimation();
        listener = null;
    }

    private void build() {
        Context ctx = getContext();
        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        addView(content, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setPadding(dp(24), 0, dp(24), 0);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = statusInset + dp(28);
        content.addView(header, hp);

        TextView title = label("打开搜索的两种方式", 24f, NativeTheme.foreground(ctx), true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = label("工具栏「搜索」一直可用\n也可开启屏幕左右边缘滑动打开搜索",
            13.5f, NativeTheme.secondary(ctx), false);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setLineSpacing(dp(2), 1.15f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(8);
        header.addView(subtitle, sp);

        PreviewArea previewArea = new PreviewArea(ctx);
        content.addView(previewArea, new LinearLayout.LayoutParams(-1, 0, 1f));

        previewFrame = new FrameLayout(ctx);
        previewFrame.setBackground(NativeTheme.rounded(NativeTheme.card(ctx), dp(22)));
        previewFrame.setClipToOutline(true);
        previewFrame.setClipChildren(true);
        previewFrame.setElevation(dp(12));
        previewFrame.setContentDescription("搜索打开方式动画预览");
        previewArea.addView(previewFrame);

        toolbarPreview = new SearchWayPreviewView(ctx, SearchWayPreviewView.MODE_TOOLBAR_CLICK);
        previewFrame.addView(toolbarPreview, new FrameLayout.LayoutParams(-1, -1));
        edgePreview = new SearchWayPreviewView(ctx, SearchWayPreviewView.MODE_EDGE_SWIPE);
        previewFrame.addView(edgePreview, new FrameLayout.LayoutParams(-1, -1));

        GradientDrawable borderBg = new GradientDrawable();
        borderBg.setColor(0);
        borderBg.setStroke(Math.max(1, dp(1f)), NativeTheme.hairline(ctx));
        borderBg.setCornerRadius(dp(22));
        View border = new View(ctx);
        border.setBackground(borderBg);
        border.setClickable(false);
        previewFrame.addView(border, new FrameLayout.LayoutParams(-1, -1));

        previewFrame.addOnLayoutChangeListener(new OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                updatePagerTranslations();
            }
        });

        sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(18), dp(18), dp(18), dp(18));
        sheet.setBackground(roundedCard(dp(24)));
        sheet.setElevation(dp(14));
        LinearLayout.LayoutParams sheetParams = new LinearLayout.LayoutParams(-1, -2);
        sheetParams.leftMargin = dp(14);
        sheetParams.rightMargin = dp(14);
        sheetParams.topMargin = dp(8);
        sheetParams.bottomMargin = navigationInset + dp(14);
        content.addView(sheet, sheetParams);

        LinearLayout tabs = new LinearLayout(ctx);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(NativeTheme.rounded(NativeTheme.isDark(ctx) ? 0x1FFFFFFF : 0x0D000000, dp(18)));
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        sheet.addView(tabs, new LinearLayout.LayoutParams(-1, -2));

        toolbarTab = label("工具栏点击", 14.5f, NativeTheme.secondary(ctx), false);
        toolbarTab.setGravity(Gravity.CENTER);
        toolbarTab.setClickable(true);
        toolbarTab.setFocusable(true);
        toolbarTab.setContentDescription("预览工具栏点击搜索");
        toolbarTab.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tap(v);
                selectWay(WAY_TOOLBAR, true);
            }
        });
        tabs.addView(toolbarTab, new LinearLayout.LayoutParams(0, dp(44), 1f));

        edgeTab = label("左右边缘滑动", 14.5f, NativeTheme.secondary(ctx), false);
        edgeTab.setGravity(Gravity.CENTER);
        edgeTab.setClickable(true);
        edgeTab.setFocusable(true);
        edgeTab.setContentDescription("预览左右边缘滑动打开搜索");
        edgeTab.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tap(v);
                selectWay(WAY_EDGE, true);
            }
        });
        LinearLayout.LayoutParams etp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        etp.leftMargin = dp(2);
        tabs.addView(edgeTab, etp);

        TextView swipeHint = label("左右滑动切换预览", 11.5f, NativeTheme.tertiary(ctx), false);
        swipeHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(-1, -2);
        swp.topMargin = dp(8);
        sheet.addView(swipeHint, swp);

        toggleRow = new LinearLayout(ctx);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(dp(12), dp(8), dp(8), dp(8));
        toggleRow.setBackground(NativeTheme.rounded(NativeTheme.isDark(ctx) ? 0x14FFFFFF : 0x0A000000, dp(16)));
        toggleRow.setClickable(true);
        toggleRow.setFocusable(true);
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(-1, -2);
        trp.topMargin = dp(12);
        sheet.addView(toggleRow, trp);

        LinearLayout toggleTexts = new LinearLayout(ctx);
        toggleTexts.setOrientation(LinearLayout.VERTICAL);
        toggleRow.addView(toggleTexts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView toggleTitle = label("左右边缘滑动打开搜索", 15f, NativeTheme.foreground(ctx), true);
        toggleTexts.addView(toggleTitle, new LinearLayout.LayoutParams(-1, -2));

        toggleHint = label("", 11.5f, NativeTheme.secondary(ctx), false);
        toggleHint.setLineSpacing(dp(1.5f), 1.15f);
        LinearLayout.LayoutParams thp = new LinearLayout.LayoutParams(-1, -2);
        thp.topMargin = dp(2);
        toggleTexts.addView(toggleHint, thp);

        final boolean initialEnabled = PlaybackSettings.searchSwipe(ctx);
        toggle = new SettingsToggle(ctx);
        toggle.setChecked(initialEnabled);
        toggle.setContentDescription("左右边缘滑动打开搜索");
        toggle.setOnCheckedChangeListener(new SettingsToggle.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(SettingsToggle button, boolean checked) {
                PlaybackSettings.setSearchSwipe(getContext(), checked);
                updateSwipeState(checked);
            }
        });
        toggleRow.addView(toggle, new LinearLayout.LayoutParams(dp(64), dp(44)));
        toggleRow.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle.toggle();
            }
        });

        dismissButton = label("知道了", 15f, 0xFFFFFFFF, true);
        dismissButton.setGravity(Gravity.CENTER);
        dismissButton.setBackground(NativeTheme.rounded(NativeTheme.navBlue(ctx), dp(20)));
        dismissButton.setClickable(true);
        dismissButton.setFocusable(true);
        dismissButton.setContentDescription("关闭搜索方式说明");
        dismissButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tap(v);
                dismiss();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(50));
        bp.topMargin = dp(14);
        sheet.addView(dismissButton, bp);

        applySelection(selectedWay);
        updateSwipeState(initialEnabled);
    }

    private GradientDrawable roundedCard(float radius) {
        GradientDrawable bg = NativeTheme.rounded(NativeTheme.card(getContext()), radius);
        bg.setStroke(Math.max(1, dp(0.8f)), NativeTheme.hairline(getContext()));
        return bg;
    }

    private void applySelection(int way) {
        selectedWay = way == WAY_EDGE ? WAY_EDGE : WAY_TOOLBAR;
        styleTab(toolbarTab, selectedWay == WAY_TOOLBAR);
        styleTab(edgeTab, selectedWay == WAY_EDGE);
    }

    private void styleTab(TextView tab, boolean selected) {
        if (tab == null) return;
        if (selected) {
            tab.setBackground(NativeTheme.rounded(NativeTheme.navBlue(getContext()), dp(14)));
            tab.setTextColor(0xFFFFFFFF);
            tab.setTypeface(NativeTheme.titleTypeface());
        } else {
            tab.setBackground(null);
            tab.setTextColor(NativeTheme.secondary(getContext()));
            tab.setTypeface(NativeTheme.bodyTypeface());
        }
    }

    private void updateSwipeState(boolean enabled) {
        if (edgePreview != null) edgePreview.setAlpha(enabled ? 1f : 0.32f);
        if (toggleHint != null) {
            toggleHint.setText(enabled
                ? "已开启：从屏幕左/右边缘向内滑动打开"
                : "已关闭：仅工具栏「搜索」可打开");
            toggleHint.setTextColor(enabled ? NativeTheme.secondary(getContext())
                : NativeTheme.tertiary(getContext()));
        }
    }

    private void selectWay(int way, boolean animate) {
        if (finished) return;
        int target = way == WAY_EDGE ? WAY_EDGE : WAY_TOOLBAR;
        applySelection(target);
        if (!animate) {
            setPagePosition(target);
            return;
        }
        animatePageTo(target);
    }

    // -------------------------------------------------------------- swipe

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (finished || dismissed) return true;
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                cancelPageAnimator();
                downX = event.getX();
                downY = event.getY();
                downPosition = pagePosition;
                dragging = false;
                recycleVelocity();
                velocityTracker = VelocityTracker.obtain();
                velocityTracker.addMovement(event);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (velocityTracker != null) velocityTracker.addMovement(event);
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (!dragging && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                    dragging = true;
                    Haptics.tap(this);
                }
                if (dragging) {
                    float width = Math.max(1f,
                        previewFrame != null && previewFrame.getWidth() > 0 ? previewFrame.getWidth() : getWidth());
                    float next = Math.max(0f, Math.min(1f, downPosition - (dx / width)));
                    setPagePosition(next);
                    int liveWay = next >= 0.5f ? WAY_EDGE : WAY_TOOLBAR;
                    if (liveWay != selectedWay) applySelection(liveWay);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float velocityX = 0f;
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                    velocityTracker.computeCurrentVelocity(1000);
                    velocityX = velocityTracker.getXVelocity();
                }
                recycleVelocity();
                if (dragging) {
                    dragging = false;
                    int target = pagePosition >= 0.5f ? WAY_EDGE : WAY_TOOLBAR;
                    if (velocityX < -420f) target = WAY_EDGE;
                    else if (velocityX > 420f) target = WAY_TOOLBAR;
                    selectWay(target, true);
                }
                return true;
            }
            default:
                return true;
        }
    }

    private void animatePageTo(final float target) {
        cancelPageAnimator();
        final float from = pagePosition;
        if (Math.abs(target - from) < 0.001f) {
            setPagePosition(target);
            return;
        }
        pageAnimator = ValueAnimator.ofFloat(from, target);
        pageAnimator.setDuration(190L);
        pageAnimator.setInterpolator(new DecelerateInterpolator());
        pageAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                setPagePosition((Float) animation.getAnimatedValue());
            }
        });
        pageAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (pageAnimator == animation) pageAnimator = null;
            }
        });
        pageAnimator.start();
    }

    private void cancelPageAnimator() {
        if (pageAnimator != null) {
            pageAnimator.cancel();
            pageAnimator = null;
        }
    }

    private void setPagePosition(float value) {
        pagePosition = Math.max(0f, Math.min(1f, value));
        updatePagerTranslations();
    }

    private void updatePagerTranslations() {
        if (previewFrame == null || toolbarPreview == null || edgePreview == null) return;
        float width = previewFrame.getWidth();
        if (width <= 0f) return;
        toolbarPreview.setTranslationX(-pagePosition * width);
        edgePreview.setTranslationX((1f - pagePosition) * width);
    }

    private void recycleVelocity() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        updatePagerTranslations();
    }

    // -------------------------------------------------------------- helpers

    private final class PreviewArea extends FrameLayout {
        PreviewArea(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int height = MeasureSpec.getSize(heightMeasureSpec);
            int frameWidth;
            int frameHeight;
            if (height <= 0) {
                frameWidth = dp(144);
                frameHeight = dp(240);
            } else {
                int maxWidth = Math.min(Math.max(1, width - dp(64)), dp(238));
                int maxHeight = Math.max(dp(120), height - dp(12));
                frameWidth = Math.min(maxWidth, Math.round(maxHeight * 0.60f));
                frameHeight = Math.round(frameWidth / 0.60f);
                if (frameHeight > maxHeight) {
                    frameHeight = maxHeight;
                    frameWidth = Math.round(frameHeight * 0.60f);
                }
                frameWidth = Math.max(dp(96), frameWidth);
                frameHeight = Math.round(frameWidth / 0.60f);
            }
            if (previewFrame != null) {
                previewFrame.measure(
                    MeasureSpec.makeMeasureSpec(frameWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(frameHeight, MeasureSpec.EXACTLY)
                );
            }
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            if (previewFrame == null) return;
            int frameWidth = previewFrame.getMeasuredWidth();
            int frameHeight = previewFrame.getMeasuredHeight();
            int frameLeft = (getWidth() - frameWidth) / 2;
            int frameTop = (getHeight() - frameHeight) / 2;
            previewFrame.layout(frameLeft, frameTop, frameLeft + frameWidth, frameTop + frameHeight);
        }
    }

    private TextView label(String text, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setTypeface(bold ? NativeTheme.titleTypeface() : NativeTheme.bodyTypeface());
        tv.setIncludeFontPadding(false);
        return tv;
    }

    private int systemDimension(String name, float fallbackDp) {
        int id = getResources().getIdentifier(name, "dimen", "android");
        if (id > 0) {
            try {
                return getResources().getDimensionPixelSize(id);
            } catch (Throwable ignored) {
            }
        }
        return dp(fallbackDp);
    }

    private int dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }
}
