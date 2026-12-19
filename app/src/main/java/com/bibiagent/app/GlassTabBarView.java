package com.bibiagent.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;

/* JADX INFO: loaded from: classes3.dex */
final class GlassTabBarView extends FrameLayout {
    private String activeExtraId;
    private final FrostedBackdropView backdrop;
    private final int barRadius;
    private final int compactHeight;
    private final int[] compactSlots;
    private final View contentClip;
    private float downX;
    private float downY;
    private float dragStartExpansion;
    private boolean dragging;
    private boolean horizontalDragging;
    private final int[] entryIcons;
    private final String[] entryIds;
    private final String[] entryTitles;
    private final int expandedMinHeight;
    private float expansion;
    private ValueAnimator expansionAnimator;
    private boolean forcedDark;
    private boolean hidden;
    private final TabItem[] items;
    private final int[] macaronDeep;
    private final int[] macaronSoft;
    private Runnable onExpand;
    private OnReselect onReselect;
    private OnSelect onSelect;
    private OnCycle onCycle;
    private final View pill;
    private boolean pillAnimating;
    private ValueAnimator pillAnimator;
    private int rowHeight;
    private int expandedHeight;
    private String selectedId;
    private final View[] separators;
    private final int touchSlop;
    private VelocityTracker velocity;

    interface OnReselect {
        void reselect(String str);
    }

    interface OnSelect {
        void select(String str);
    }

    interface OnCycle {
        void cycle(int direction);
    }

    GlassTabBarView(Context context) {
        super(context);
        this.entryTitles = new String[]{"视频流", "动态", "AI", "收藏夹", "稍后再看", "播放历史", "搜索", "消息", "设置"};
        this.entryIds = new String[]{"recommend", "dynamic", "fish", "favorites", "watch_later", "history", "search", "messages", "settings"};
        this.entryIcons = new int[]{R.drawable.ic_nav_home, R.drawable.ic_nav_dynamic, R.drawable.ic_nav_ai, R.drawable.ic_nav_favorite, R.drawable.ic_nav_watch_later, R.drawable.ic_nav_history, R.drawable.ic_nav_search, R.drawable.ic_nav_messages, R.drawable.ic_nav_settings};
        this.macaronSoft = new int[]{-603691, -3281955, -2369548, -267834, -2234156, -2234156, -1645318, -863259, -4004122};
        this.macaronDeep = new int[]{-4825736, -11629714, -9476955, -6194126, -10649774, -10649774, -10593624, -6137216, -12219252};
        this.separators = new View[this.entryTitles.length - 1];
        this.items = new TabItem[this.entryTitles.length];
        this.compactSlots = new int[this.entryTitles.length];
        this.selectedId = "recommend";
        this.activeExtraId = "settings";
        this.expansion = 0.0f;
        this.dragStartExpansion = 0.0f;
        this.downX = 0.0f;
        this.downY = 0.0f;
        this.dragging = false;
        this.hidden = false;
        this.forcedDark = false;
        this.pillAnimating = false;
        this.compactHeight = NativeTheme.dp(context, 76.0f);
        this.expandedMinHeight = NativeTheme.dp(context, 42.0f);
        refreshRowMetrics();
        this.barRadius = NativeTheme.dp(context, 18.0f);
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClipChildren(false);
        setClipToPadding(false);
        GradientDrawable bar = NativeTheme.rounded(0, this.barRadius);
        bar.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)), NativeTheme.hairline(context));
        setBackground(bar);
        setElevation(NativeTheme.dp(context, 12.0f));
        setClipToOutline(true);
        this.backdrop = new FrostedBackdropView(context);
        this.backdrop.setClickable(false);
        this.backdrop.setFadeBottom(false);
        addView(this.backdrop, new FrameLayout.LayoutParams(-1, -1));
        this.contentClip = new View(context);
        this.contentClip.setBackgroundColor(NativeTheme.isDark(context) ? -1711276032 : -1275068417);
        addView(this.contentClip, new FrameLayout.LayoutParams(-1, -1));
        this.pill = new View(context);
        this.pill.setBackground(NativeTheme.rounded(this.macaronSoft[0], this.barRadius));
        addView(this.pill, new FrameLayout.LayoutParams(0, 0));
        for (int i = 0; i < this.separators.length; i++) {
            View line = new View(context);
            line.setBackgroundColor(NativeTheme.hairline(context));
            line.setAlpha(0.0f);
            addView(line, new FrameLayout.LayoutParams(0, 0));
            this.separators[i] = line;
        }
        for (int i2 = 0; i2 < this.entryTitles.length; i2++) {
            final int index = i2;
            TabItem item = new TabItem(context);
            item.configure(this.entryTitles[i2], this.entryIcons[i2], this.macaronSoft[colorIndex(this.entryIds[i2])], this.macaronDeep[colorIndex(this.entryIds[i2])]);
            item.setOnClickListener(new View.OnClickListener() {
        final GlassTabBarView f$0 = GlassTabBarView.this; // from class: com.bibiagent.app.GlassTabBarView$$ExternalSyntheticLambda0
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    this.f$0.lambda$new$0(index, view);
                }
            });
            addView(item, new FrameLayout.LayoutParams(0, 0));
            this.items[i2] = item;
        }
        rebuildSlots();
        updateColors();
        applyExpansion(0.0f);
        applyAppearance();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$new$0(int index, View v) {
        final GlassTabBarView f$0 = GlassTabBarView.this;
        tapped(index);
    }

    void setForcedDark(boolean value) {
        if (this.forcedDark == value) {
            return;
        }
        this.forcedDark = value;
        applyAppearance();
    }

    void setBackdropSource(View view) {
        this.backdrop.setSource(view);
    }

    private void refreshRowMetrics() {
        Context context = getContext();
        int statusBar = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        int navBar = context.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        int statusPx = statusBar > 0 ? context.getResources().getDimensionPixelSize(statusBar) : NativeTheme.dp(context, 24.0f);
        int navPx = navBar > 0 ? context.getResources().getDimensionPixelSize(navBar) : 0;
        int windowHeight = context.getResources().getDisplayMetrics().heightPixels;
        if (getParent() instanceof View) {
            int parentHeight = ((View) getParent()).getHeight();
            if (parentHeight > 0) {
                windowHeight = parentHeight;
            }
        }
        int available = windowHeight - statusPx - navPx - NativeTheme.dp(context, 18.0f);
        int desiredRow = NativeTheme.dp(context, 60.0f);
        int fittedRow = available / this.entryTitles.length;
        // Keep all nine rows reachable on short screens (e.g. 320x533dp).
        this.rowHeight = Math.max(this.expandedMinHeight, Math.min(desiredRow, fittedRow));
        this.expandedHeight = this.rowHeight * this.entryTitles.length;
    }

    @Override // android.view.View
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshRowMetrics();
    }

    @Override // android.view.View
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        post(new Runnable() {
            @Override
            public void run() {
                if (!isAttachedToWindow()) {
                    return;
                }
                int before = GlassTabBarView.this.rowHeight;
                refreshRowMetrics();
                if (GlassTabBarView.this.rowHeight != before) {
                    applyExpansion(GlassTabBarView.this.expansion);
                }
            }
        });
    }

    private void applyAppearance() {
        boolean dark = this.forcedDark || NativeTheme.isDark(getContext());
        this.backdrop.setSolidColor(this.forcedDark ? -15658732 : NativeTheme.solidGlassColor(getContext()));
        this.contentClip.setBackgroundColor(this.forcedDark ? -922746880 : dark ? -1711276032 : -1275068417);
        if (getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) getBackground()).setStroke(Math.max(1, NativeTheme.dp(getContext(), 0.5f)), dark ? 452984831 : NativeTheme.hairline(getContext()));
        }
        int lineColor = dark ? 452984831 : NativeTheme.hairline(getContext());
        for (View line : this.separators) {
            if (line != null) {
                line.setBackgroundColor(lineColor);
            }
        }
        for (TabItem item : this.items) {
            if (item != null) {
                item.setForcedDark(this.forcedDark);
            }
        }
    }

    void setOnSelect(OnSelect value) {
        this.onSelect = value;
    }

    void setOnReselect(OnReselect value) {
        this.onReselect = value;
    }

    void setOnCycle(OnCycle value) {
        this.onCycle = value;
    }

    void setOnExpand(Runnable value) {
        this.onExpand = value;
    }

    private int colorIndex(String id) {
        for (int i = 0; i < this.entryIds.length; i++) {
            if (this.entryIds[i].equals(id)) {
                return i;
            }
        }
        return 0;
    }

    private boolean isFixed(String id) {
        return "recommend".equals(id) || "dynamic".equals(id) || "fish".equals(id);
    }

    private void rebuildSlots() {
        for (int i = 0; i < this.compactSlots.length; i++) {
            this.compactSlots[i] = -1;
        }
        this.compactSlots[0] = 0;
        this.compactSlots[1] = 1;
        this.compactSlots[2] = 2;
        int extra = indexOf(this.activeExtraId);
        if (extra >= 0) {
            this.compactSlots[extra] = 3;
        }
    }

    private int indexOf(String id) {
        for (int i = 0; i < this.entryIds.length; i++) {
            if (this.entryIds[i].equals(id)) {
                return i;
            }
        }
        return -1;
    }

    int selected() {
        return 0;
    }

    void setFourth(String title, int iconRes, String id) {
        if (id == null || id.isEmpty()) {
            return;
        }
        this.activeExtraId = id;
        this.selectedId = id;
        rebuildSlots();
        updateColors();
        requestLayout();
    }

    void selectId(String id, boolean notify) {
        int index = indexOf(id);
        if (index < 0) {
            return;
        }
        if ("search".equals(id)) {
            if (notify && this.onSelect != null) {
                this.onSelect.select(id);
            }
            if (this.expansion > 0.01f) {
                setExpanded(false, true);
            }
            return;
        }
        this.activeExtraId = isFixed(id) ? "settings" : id;
        boolean changed = !id.equals(this.selectedId);
        this.selectedId = id;
        rebuildSlots();
        updateColors();
        animatePill(changed);
        if (changed) {
            bounce(this.items[index]);
            performHapticFeedback(4);
        }
        requestLayout();
        if (notify && this.onSelect != null) {
            this.onSelect.select(id);
        }
        if (this.expansion > 0.01f) {
            setExpanded(false, true);
        }
    }

    void select(int index, boolean notify) {
        String id;
        if (index >= 0 && index <= 2) {
            id = this.entryIds[index];
        } else {
            id = this.activeExtraId;
        }
        if (notify) {
            selectId(id, true);
            return;
        }
        this.activeExtraId = isFixed(id) ? "settings" : id;
        this.selectedId = id;
        rebuildSlots();
        updateColors();
        requestLayout();
    }

    private void tapped(int index) {
        String id = this.entryIds[index];
        if ("search".equals(id)) {
            bounce(this.items[index]);
            performHapticFeedback(4);
            if (this.onSelect != null) {
                this.onSelect.select(id);
            }
            if (this.expansion > 0.01f) {
                setExpanded(false, true);
            }
            return;
        }
        if (id.equals(this.selectedId)) {
            bounce(this.items[index]);
            if (this.onReselect != null) {
                this.onReselect.reselect(id);
            }
            if (this.expansion > 0.01f) {
                setExpanded(false, true);
                return;
            }
            return;
        }
        selectId(id, true);
    }

    private void updateColors() {
        for (int i = 0; i < this.items.length; i++) {
            this.items[i].setActive(this.entryIds[i].equals(this.selectedId));
        }
        int index = Math.max(0, indexOf(this.selectedId));
        this.pill.setBackground(NativeTheme.rounded(this.macaronSoft[colorIndex(this.entryIds[index])], this.barRadius));
    }

    private void applyExpansion(float value) {
        this.expansion = Math.max(0.0f, Math.min(1.0f, value));
        int height = Math.round(this.compactHeight + ((this.expandedHeight - this.compactHeight) * this.expansion));
        ViewGroup.LayoutParams params = getLayoutParams();
        if (params != null && params.height != height) {
            params.height = height;
            setLayoutParams(params);
        }
        for (TabItem item : this.items) {
            item.setMorph(this.expansion);
        }
        requestLayout();
    }

    void previewExpansion(float value) {
        if (this.expansionAnimator != null) {
            this.expansionAnimator.cancel();
            this.expansionAnimator = null;
        }
        applyExpansion(value);
    }

    boolean isExpanded() {
        return this.expansion > 0.01f;
    }

    void collapse() {
        setExpanded(false, true);
    }

    void setExpanded(boolean expanded, boolean animate) {
        if (this.expansionAnimator != null) {
            this.expansionAnimator.cancel();
        }
        final float target = expanded ? 1.0f : 0.0f;
        if (!animate || Math.abs(target - this.expansion) < 0.001f) {
            applyExpansion(target);
            return;
        }
        final float from = this.expansion;
        this.expansionAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        this.expansionAnimator.setDuration(340L);
        this.expansionAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
        final GlassTabBarView f$0 = GlassTabBarView.this; // from class: com.bibiagent.app.GlassTabBarView$$ExternalSyntheticLambda2
            @Override // android.animation.ValueAnimator.AnimatorUpdateListener
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                this.f$0.lambda$setExpanded$1(from, target, valueAnimator);
            }
        });
        this.expansionAnimator.start();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setExpanded$1(float from, float target, ValueAnimator animation) {
        float t = ((Float) animation.getAnimatedValue()).floatValue();
        applyExpansion(((target - from) * springCurve(t)) + from);
    }

    private static float springCurve(float t) {
        double damped = Math.sqrt(1.0d - (0.78d * 0.78d)) * 14.0d;
        double time = Math.max(0.0f, Math.min(1.0f, t));
        double decay = Math.exp((-0.78d) * 14.0d * time);
        return (float) (1.0d - ((Math.cos(damped * time) + (((0.78d * 14.0d) / damped) * Math.sin(damped * time))) * decay));
    }

    private void animatePill(boolean animate) {
        if (!animate || getWidth() <= 1) {
            positionPill();
            return;
        }
        if (this.pillAnimator != null) {
            this.pillAnimator.cancel();
        }
        final float startX = this.pill.getX();
        final float startY = this.pill.getY();
        final float startW = this.pill.getWidth();
        final float startH = this.pill.getHeight();
        final float[] target = pillFrame(this.expansion);
        this.pillAnimating = true;
        this.pillAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        this.pillAnimator.setDuration(380L);
        this.pillAnimator.setInterpolator(new OvershootInterpolator(0.9f));
        this.pillAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
        final GlassTabBarView f$0 = GlassTabBarView.this; // from class: com.bibiagent.app.GlassTabBarView$$ExternalSyntheticLambda1
            @Override // android.animation.ValueAnimator.AnimatorUpdateListener
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                this.f$0.lambda$animatePill$2(startX, target, startY, startW, startH, valueAnimator);
            }
        });
        this.pillAnimator.addListener(new AnimatorListenerAdapter() {
        final GlassTabBarView f$0 = GlassTabBarView.this; // from class: com.bibiagent.app.GlassTabBarView.1
            @Override // android.animation.AnimatorListenerAdapter, android.animation.Animator.AnimatorListener
            public void onAnimationEnd(Animator animation) {
                GlassTabBarView.this.pillAnimating = false;
                GlassTabBarView.this.positionPill();
            }
        });
        this.pillAnimator.start();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$animatePill$2(float startX, float[] target, float startY, float startW, float startH, ValueAnimator animation) {
        float f = ((Float) animation.getAnimatedValue()).floatValue();
        setPillFrame(startX + ((target[0] - startX) * f), startY + ((target[1] - startY) * f), startW + ((target[2] - startW) * f), startH + ((target[3] - startH) * f), this.barRadius * (1.0f - this.expansion));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void positionPill() {
        if (getWidth() <= 0) {
            return;
        }
        float[] frame = pillFrame(this.expansion);
        setPillFrame(frame[0], frame[1], frame[2], frame[3], this.barRadius * (1.0f - this.expansion));
    }

    private void setPillFrame(float x, float y, float width, float height, float radius) {
        int left = Math.round(x);
        int top = Math.round(y);
        int right = Math.max(0, Math.round(width)) + left;
        int bottom = Math.max(0, Math.round(height)) + top;
        if (this.pill.getLeft() != left || this.pill.getTop() != top || this.pill.getRight() != right || this.pill.getBottom() != bottom) {
            this.pill.layout(left, top, right, bottom);
        }
        GradientDrawable bg = (GradientDrawable) this.pill.getBackground();
        bg.setCornerRadius(Math.max(0.0f, radius));
    }

    private float[] pillFrame(float morph) {
        float p = Math.max(0.0f, Math.min(1.0f, morph));
        int width = Math.max(1, getWidth());
        float quarter = width / 4.0f;
        int selectedRow = Math.max(0, indexOf(this.selectedId));
        int slot = this.compactSlots[selectedRow];
        if (slot < 0) {
            slot = 3;
        }
        float compactX = (slot * quarter) + NativeTheme.dp(getContext(), 5.0f);
        float compactY = NativeTheme.dp(getContext(), 7.0f);
        float compactW = Math.max(0.0f, quarter - NativeTheme.dp(getContext(), 10.0f));
        float compactH = this.compactHeight - NativeTheme.dp(getContext(), 14.0f);
        float rowY = this.rowHeight * selectedRow;
        float rowW = width;
        float rowH = this.rowHeight;
        return new float[]{compactX + ((0.0f - compactX) * p), compactY + ((rowY - compactY) * p), compactW + ((rowW - compactW) * p), compactH + ((rowH - compactH) * p)};
    }

    @Override // android.view.ViewGroup, android.view.View
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        for (TabItem item : this.items) {
            if (item != null && item.getVisibility() == 0) {
                float alpha = item.getAlpha();
                if (alpha > 0.01f) {
                    int save = canvas.save();
                    canvas.translate(item.getLeft(), item.getTop());
                    float scaleX = item.getScaleX();
                    float scaleY = item.getScaleY();
                    if (scaleX != 1.0f || scaleY != 1.0f) {
                        float pivotX = item.getPivotX();
                        float pivotY = item.getPivotY();
                        canvas.translate(pivotX, pivotY);
                        canvas.scale(scaleX, scaleY);
                        canvas.translate(-pivotX, -pivotY);
                    }
                    item.drawLabel(canvas, alpha);
                    canvas.restoreToCount(save);
                }
            }
        }
    }

    @Override // android.widget.FrameLayout, android.view.ViewGroup, android.view.View
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float compactX;
        float compactY;
        float compactW;
        float compactH;
        super.onLayout(changed, l, t, r, b);
        int width = getWidth();
        if (width <= 1) {
            return;
        }
        int oldRowHeight = this.rowHeight;
        refreshRowMetrics();
        if (this.rowHeight != oldRowHeight) {
            ViewGroup.LayoutParams params = getLayoutParams();
            if (params != null) {
                int height = Math.round(this.compactHeight + ((this.expandedHeight - this.compactHeight) * this.expansion));
                if (params.height != height) {
                    params.height = height;
                    setLayoutParams(params);
                }
            }
        }
        float quarter = width / 4.0f;
        float p = this.expansion;
        float density = getResources().getDisplayMetrics().density;
        float iconSize = 25.0f * density;
        float rowGap = 16.0f * density;
        Paint measurePaint = new Paint(1);
        measurePaint.setTextSize(16.0f * getResources().getDisplayMetrics().scaledDensity);
        measurePaint.setTypeface(NativeTheme.boldTypeface());
        float maxLabelWidth = 0.0f;
        for (String title : this.entryTitles) {
            maxLabelWidth = Math.max(maxLabelWidth, measurePaint.measureText(title));
        }
        float groupWidth = iconSize + rowGap + maxLabelWidth;
        float groupLeft = Math.max(18.0f * density, (width - groupWidth) / 2.0f);
        float rowIconCenterX = groupLeft + (iconSize / 2.0f);
        float rowTextCenterX = groupLeft + iconSize + rowGap + (maxLabelWidth / 2.0f);
        int i = 0;
        while (i < this.items.length) {
            TabItem item = this.items[i];
            item.setRowAnchors(rowIconCenterX, rowTextCenterX);
            int slot = this.compactSlots[i];
            if (slot >= 0) {
                compactX = slot * quarter;
                compactY = 0.0f;
                compactW = quarter;
                compactH = this.compactHeight;
            } else {
                compactX = 0.0f;
                compactY = this.compactHeight;
                compactW = width;
                compactH = this.compactHeight;
            }
            float rowY = this.rowHeight * i;
            int itemX = Math.round(((0.0f - compactX) * p) + compactX);
            int itemY = Math.round(((rowY - compactY) * p) + compactY);
            int itemW = Math.round(((width - compactW) * p) + compactW);
            int itemH = Math.round(((this.rowHeight - compactH) * p) + compactH);
            float quarter2 = quarter;
            item.measure(View.MeasureSpec.makeMeasureSpec(itemW, 1073741824), View.MeasureSpec.makeMeasureSpec(itemH, 1073741824));
            item.layout(itemX, itemY, itemX + itemW, itemY + itemH);
            item.setMorph(p);
            if (slot < 0) {
                float reveal = Math.min(1.0f, Math.max(0.0f, (p - 0.02f) / 0.55f));
                item.setAlpha(reveal * reveal * (3.0f - (2.0f * reveal)));
                item.setEnabled(p > 0.16f);
            } else {
                item.setAlpha(1.0f);
                item.setEnabled(true);
            }
            i++;
            quarter = quarter2;
        }
        for (int i2 = 0; i2 < this.separators.length; i2++) {
            View line = this.separators[i2];
            int left = NativeTheme.dp(getContext(), 18.0f);
            int top = (i2 + 1) * this.rowHeight;
            line.layout(left, top, Math.max(left, width - NativeTheme.dp(getContext(), 18.0f)), Math.max(1, NativeTheme.dp(getContext(), 0.5f)) + top);
            line.setAlpha(p);
        }
        if (!this.pillAnimating) {
            positionPill();
        }
    }

    private void bounce(View view) {
        view.animate().cancel();
        view.setScaleX(0.82f);
        view.setScaleY(0.82f);
        view.animate().scaleX(1.0f).scaleY(1.0f).setStartDelay(45L).setDuration(260L).setInterpolator(new OvershootInterpolator(1.6f)).start();
    }

    /* JADX WARN: Can't fix incorrect switch cases order, some code will duplicate */
    @Override // android.view.ViewGroup
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case 0:
                float dx = event.getX();
                this.downX = dx;
                this.downY = event.getY();
                this.dragging = false;
                this.horizontalDragging = false;
                if (this.velocity != null) {
                    this.velocity.recycle();
                }
                this.velocity = VelocityTracker.obtain();
                this.velocity.addMovement(event);
                return false;
            case 1:
            default:
                return false;
            case 2:
                if (this.velocity != null) {
                    this.velocity.addMovement(event);
                }
                float dx2 = event.getX() - this.downX;
                float dy = event.getY() - this.downY;
                if (!this.horizontalDragging && !this.dragging
                    && Math.abs(dx2) > NativeTheme.dp(getContext(), 18.0f)
                    && Math.abs(dx2) > Math.abs(dy) * 1.3f) {
                    this.horizontalDragging = true;
                    Haptics.tap(this);
                    if (this.onCycle != null) {
                        this.onCycle.cycle(dx2 < 0.0f ? 1 : -1);
                    }
                    return true;
                }
                if (!this.dragging && Math.abs(dy) > this.touchSlop && Math.abs(dy) > Math.abs(dx2) * 1.1f) {
                    this.dragging = true;
                    Haptics.tap(this);
                    this.dragStartExpansion = this.expansion;
                    if (this.expansionAnimator != null) {
                        this.expansionAnimator.cancel();
                    }
                    return true;
                }
                return false;
        }
    }

    @Override // android.view.View
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case 0:
                float velocityY = event.getY();
                this.downY = velocityY;
                this.dragStartExpansion = this.expansion;
                return true;
            case 1:
            case 3:
                if (this.horizontalDragging) {
                    this.horizontalDragging = false;
                    if (this.velocity != null) {
                        this.velocity.recycle();
                        this.velocity = null;
                    }
                    return true;
                }
                float velocityY2 = 0.0f;
                if (this.velocity != null) {
                    this.velocity.addMovement(event);
                    this.velocity.computeCurrentVelocity(1000);
                    velocityY2 = this.velocity.getYVelocity();
                    this.velocity.recycle();
                    this.velocity = null;
                }
                boolean open = this.expansion > 0.34f || velocityY2 < -260.0f;
                if (velocityY2 > 320.0f) {
                    open = false;
                }
                setExpanded(open, true);
                this.dragging = false;
                return true;
            case 2:
                if (this.horizontalDragging) {
                    return true;
                }
                if (this.velocity != null) {
                    this.velocity.addMovement(event);
                }
                float travel = Math.max(1, this.expandedHeight - this.compactHeight);
                float value = this.dragStartExpansion - ((event.getY() - this.downY) / travel);
                applyExpansion(Math.max(0.0f, Math.min(1.0f, value)));
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    void setHidden(boolean shouldHide, boolean animate) {
        if (!shouldHide) {
            setVisibility(0);
            if (!this.hidden) {
                animate().cancel();
                setTranslationY(0.0f);
                setAlpha(1.0f);
                return;
            }
        } else if (this.hidden) {
            return;
        }
        this.hidden = shouldHide;
        float distance = getHeight() + NativeTheme.dp(getContext(), 28.0f);
        if (animate) {
            animate().cancel();
            animate().translationY(shouldHide ? distance : 0.0f).alpha(shouldHide ? 0.0f : 1.0f).setDuration(450L).setInterpolator(new DecelerateInterpolator()).start();
        } else {
            animate().cancel();
            setTranslationY(shouldHide ? distance : 0.0f);
            setAlpha(shouldHide ? 0.0f : 1.0f);
        }
        if (shouldHide) {
            setExpanded(false, false);
        }
    }

    private final class TabItem extends View {
        private boolean active;
        private int deep;
        private boolean forcedDark;
        private Drawable iconDrawable;
        private float morph;
        private float rowIconCenterX;
        private float rowTextCenterX;
        private int soft;
        private final Paint textPaint;
        private String title;

        TabItem(Context context) {
            super(context);
            this.textPaint = new Paint(1);
            this.title = "";
            this.morph = 0.0f;
            this.active = false;
            this.forcedDark = false;
            setClickable(true);
            setFocusable(true);
            this.textPaint.setTypeface(NativeTheme.titleTypeface());
            this.textPaint.setTextAlign(Paint.Align.LEFT);
            setWillNotDraw(false);
        }

        void configure(String title, int iconRes, int softColor, int deepColor) {
            this.title = title == null ? "" : title;
            this.soft = softColor;
            this.deep = deepColor;
            this.iconDrawable = getContext().getDrawable(iconRes);
            if (this.iconDrawable != null) {
                this.iconDrawable = this.iconDrawable.mutate();
            }
            setContentDescription(this.title);
            updateStyle();
            invalidate();
        }

        void setMorph(float value) {
            if (Math.abs(this.morph - value) > 1.0E-4f) {
                this.morph = value;
                updateStyle();
                invalidate();
            }
        }

        void setActive(boolean value) {
            if (this.active != value) {
                this.active = value;
                updateStyle();
                invalidate();
            }
        }

        void setForcedDark(boolean value) {
            if (this.forcedDark != value) {
                this.forcedDark = value;
                updateStyle();
                invalidate();
            }
        }

        void setRowAnchors(float iconCenterX, float textCenterX) {
            if (Math.abs(this.rowIconCenterX - iconCenterX) > 0.01f
                    || Math.abs(this.rowTextCenterX - textCenterX) > 0.01f) {
                this.rowIconCenterX = iconCenterX;
                this.rowTextCenterX = textCenterX;
                invalidate();
            }
        }

        private void updateStyle() {
            boolean dark = this.forcedDark || NativeTheme.isDark(getContext());
            int inactive = dark ? this.soft : this.deep;
            int color = this.active ? this.deep : inactive;
            this.textPaint.setColor(color);
            this.textPaint.setTypeface(this.active ? NativeTheme.boldTypeface() : NativeTheme.titleTypeface());
            if (this.iconDrawable != null) {
                this.iconDrawable.setTint(color);
            }
        }

        @Override // android.view.View
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int width = getWidth();
            int height = getHeight();
            if (width <= 1 || height <= 1) {
                return;
            }
            if (this.title.isEmpty()) {
                return;
            }
            float m = Math.max(0.0f, Math.min(1.0f, this.morph));
            float density = getResources().getDisplayMetrics().density;
            float iconSize = 25.0f * density;
            float compactIconX = width / 2.0f;
            float compactIconY = (height / 2.0f) - (8.0f * density);
            float rowIconX = this.rowIconCenterX;
            float rowIconY = height / 2.0f;
            float iconCenterX = compactIconX + ((rowIconX - compactIconX) * m);
            float iconCenterY = compactIconY + ((rowIconY - compactIconY) * m);
            if (this.iconDrawable != null) {
                int half = Math.round(iconSize / 2.0f);
                int cx = Math.round(iconCenterX);
                int cy = Math.round(iconCenterY);
                this.iconDrawable.setBounds(cx - half, cy - half, cx + half, cy + half);
                this.iconDrawable.draw(canvas);
            }
        }

        void drawLabel(Canvas canvas, float parentAlpha) {
            int width = getWidth();
            int height = getHeight();
            if (width <= 1 || height <= 1) {
                return;
            }
            if (this.title.isEmpty()) {
                return;
            }
            float m = Math.max(0.0f, Math.min(1.0f, this.morph));
            float density = getResources().getDisplayMetrics().density;
            float textSize = ((5.5f * m) + 10.5f) * getResources().getDisplayMetrics().scaledDensity;
            this.textPaint.setTextSize(textSize);
            float textWidth = this.textPaint.measureText(this.title);
            float compactTextCenterX = width / 2.0f;
            float compactTextCenterY = (height / 2.0f) + (11.0f * density);
            float rowTextCenterX = this.rowTextCenterX;
            float textCenterX = compactTextCenterX + ((rowTextCenterX - compactTextCenterX) * m);
            float textLeft = textCenterX - (textWidth / 2.0f);
            float textCenterY = compactTextCenterY + (((height / 2.0f) - compactTextCenterY) * m);
            Paint.FontMetrics metrics = this.textPaint.getFontMetrics();
            float baseline = textCenterY - ((metrics.ascent + metrics.descent) / 2.0f);
            int color = this.textPaint.getColor();
            int baseAlpha = Color.alpha(color);
            this.textPaint.setAlpha(Math.round(baseAlpha * parentAlpha));
            canvas.drawText(this.title, textLeft, baseline, this.textPaint);
            this.textPaint.setAlpha(baseAlpha);
        }
    }
}
