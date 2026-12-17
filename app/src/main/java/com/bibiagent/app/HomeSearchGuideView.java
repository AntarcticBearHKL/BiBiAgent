package com.bibiagent.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Home guide explaining the two ways to open search, with a swipe-to-open toggle. */
final class HomeSearchGuideView extends FrameLayout {
    static final String KEY = "search_guide";

    interface Listener {
        void onDismiss(HomeSearchGuideView view);
    }

    private final Listener listener;
    private boolean dismissed;
    private LinearLayout card;
    private TextView swipeDesc;
    private SearchWayPreviewView swipePreview;

    HomeSearchGuideView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setBackgroundColor(0xD10A0B10);
        setClickable(true);
        setFocusable(true);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
            }
        });
        build();
    }

    void dismiss() {
        if (dismissed) return;
        dismissed = true;
        if (listener != null) listener.onDismiss(this);
    }

    /** Back advances/dismisses this single-step guide. */
    boolean handleBack() {
        dismiss();
        return true;
    }

    void destroy() {
        dismissed = true;
    }

    private void build() {
        Context ctx = getContext();
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        int cardWidth = Math.min(screenW - dp(32), dp(420));
        if (screenW > screenH) {
            cardWidth = Math.min(screenW - dp(96), dp(540));
        }

        card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable bg = NativeTheme.rounded(NativeTheme.card(ctx), dp(22));
        bg.setStroke(Math.max(1, dp(0.8f)), NativeTheme.hairline(ctx));
        card.setBackground(bg);
        card.setElevation(dp(18));
        card.setClickable(true);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(cardWidth, -2);
        cp.gravity = Gravity.CENTER;
        addView(card, cp);

        card.addView(label("首页手势", 11.5f, NativeTheme.secondary(ctx), false),
            new LinearLayout.LayoutParams(-1, -2));
        TextView title = label("打开搜索的两种方式", 21f, NativeTheme.foreground(ctx), true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = dp(4);
        card.addView(title, tp);
        TextView subtitle = label("上滑展开工具栏后点击「搜索」，也可以从右侧边缘向左滑动直接打开",
            12.5f, NativeTheme.secondary(ctx), false);
        subtitle.setLineSpacing(dp(2), 1.15f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(5);
        card.addView(subtitle, sp);

        SearchWayPreviewView toolbarPreview = new SearchWayPreviewView(ctx, SearchWayPreviewView.MODE_TOOLBAR_CLICK);
        addOptionRow(ctx, toolbarPreview, "方式一 · 工具栏点击", "上滑展开任务栏，点击「搜索」",
            NativeTheme.secondary(ctx));

        swipePreview = new SearchWayPreviewView(ctx, SearchWayPreviewView.MODE_EDGE_SWIPE);
        final boolean initialEnabled = PlaybackSettings.searchSwipe(ctx);
        swipeDesc = addOptionRow(ctx, swipePreview, "方式二 · 右边缘滑动",
            initialEnabled ? "从屏幕右侧边缘向左滑动，直接打开搜索" : "已关闭，可在设置中重新开启",
            initialEnabled ? NativeTheme.secondary(ctx) : NativeTheme.tertiary(ctx));
        swipePreview.setAlpha(initialEnabled ? 1f : 0.35f);

        LinearLayout toggleRow = new LinearLayout(ctx);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(dp(12), dp(6), dp(6), dp(6));
        toggleRow.setBackground(NativeTheme.rounded(NativeTheme.isDark(ctx) ? 0x14FFFFFF : 0x0A000000, dp(14)));
        toggleRow.setClickable(true);
        toggleRow.addView(label("滑动打开搜索", 14f, NativeTheme.foreground(ctx), true),
            new LinearLayout.LayoutParams(0, -2, 1f));
        final SettingsToggle toggle = new SettingsToggle(ctx);
        toggle.setChecked(initialEnabled);
        toggle.setContentDescription("滑动打开搜索");
        toggleRow.addView(toggle, new LinearLayout.LayoutParams(dp(60), dp(44)));
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(-1, -2);
        trp.topMargin = dp(10);
        card.addView(toggleRow, trp);
        toggle.setOnCheckedChangeListener(new SettingsToggle.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(SettingsToggle button, boolean checked) {
                PlaybackSettings.setSearchSwipe(getContext(), checked);
                updateSwipeState(checked);
            }
        });
        toggleRow.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle.toggle();
            }
        });

        TextView button = label("知道了", 14.5f, 0xFFFFFFFF, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(NativeTheme.rounded(NativeTheme.navBlue(ctx), dp(20)));
        button.setClickable(true);
        button.setContentDescription("关闭搜索方式说明");
        button.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tap(v);
                dismiss();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(46));
        bp.topMargin = dp(12);
        card.addView(button, bp);
    }

    private TextView addOptionRow(Context ctx, View preview, String title, String desc, int descColor) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        row.setBackground(NativeTheme.rounded(NativeTheme.isDark(ctx) ? 0x0DFFFFFF : 0x07000000, dp(16)));
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = dp(10);
        card.addView(row, rowParams);

        row.addView(preview, new LinearLayout.LayoutParams(dp(104), dp(74)));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1f);
        tp.leftMargin = dp(12);
        row.addView(texts, tp);
        texts.addView(label(title, 14f, NativeTheme.foreground(ctx), true),
            new LinearLayout.LayoutParams(-1, -2));
        TextView descView = label(desc, 12f, descColor, false);
        descView.setLineSpacing(dp(1.5f), 1.15f);
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(-1, -2);
        dp2.topMargin = dp(3);
        texts.addView(descView, dp2);
        return descView;
    }

    private void updateSwipeState(boolean enabled) {
        if (swipePreview != null) swipePreview.setAlpha(enabled ? 1f : 0.35f);
        if (swipeDesc != null) {
            swipeDesc.setText(enabled ? "从屏幕右侧边缘向左滑动，直接打开搜索" : "已关闭，可在设置中重新开启");
            swipeDesc.setTextColor(enabled ? NativeTheme.secondary(getContext()) : NativeTheme.tertiary(getContext()));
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

    private int dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }
}
