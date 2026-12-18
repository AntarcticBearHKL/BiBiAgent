package com.bibiagent.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Visual player onboarding. Two guides:
 *  - edge swipe toggle: full-screen page mirroring the home search setting UI
 *    (question title, large half/full screen swipe preview, bottom sheet with
 *    switch + 知道了 button);
 *  - fullscreen: long-press 2x, the two bottom corner buttons and landscape
 *    edge vertical swipes for brightness / volume.
 */
final class PlayerVisualGuideView extends FrameLayout {
    static final int TYPE_EDGE_SWIPE = 1;
    static final int TYPE_FULLSCREEN = 2;

    interface Listener {
        void onDismiss(PlayerVisualGuideView view);
    }

    private final int guideType;
    private final Listener listener;
    private boolean landscape;
    private boolean dismissed;
    private int builtWidth;
    private int builtHeight;
    private LinearLayout card;

    private FrameLayout edgePreviewFrame;
    private EdgeSwipeIllustrationView edgePreview;
    private TextView edgeHint;
    private SettingsToggle edgeToggle;

    PlayerVisualGuideView(Context context, int type, boolean landscape, Listener listener) {
        super(context);
        this.guideType = type;
        this.landscape = landscape;
        this.listener = listener;
        setClickable(true);
        setFocusable(true);
        rebuild();
    }

    int getGuideType() {
        return guideType;
    }

    boolean isLandscape() {
        return landscape;
    }

    void dismiss() {
        if (dismissed) return;
        dismissed = true;
        if (listener != null) listener.onDismiss(this);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        if (w == builtWidth && h == builtHeight) return;
        landscape = w > h;
        post(new Runnable() {
            @Override
            public void run() {
                if (!dismissed) rebuild();
            }
        });
    }

    private void rebuild() {
        removeAllViews();
        builtWidth = getWidth();
        builtHeight = getHeight();
        Context ctx = getContext();
        int screenW = builtWidth > 0 ? builtWidth : ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = builtHeight > 0 ? builtHeight : ctx.getResources().getDisplayMetrics().heightPixels;
        landscape = screenW > screenH;
        edgePreview = null;
        edgeHint = null;
        edgeToggle = null;
        edgePreviewFrame = null;
        card = null;
        if (guideType == TYPE_EDGE_SWIPE) {
            setBackgroundColor(NativeTheme.background(ctx));
            setOnClickListener(null);
            setClickable(true);
            setFocusable(true);
            buildEdgePage(ctx);
        } else {
            setBackgroundColor(0xD10A0B10);
            setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismiss();
                }
            });
            buildFullscreenCard(ctx, screenW, screenH);
        }
    }

    // -------------------------------------------------------------- edge swipe page

    private void buildEdgePage(Context ctx) {
        int statusInset = systemDimension("status_bar_height", 24);
        int navigationInset = systemDimension("navigation_bar_height", 0);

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

        TextView title = label("要开启左右边缘上下滑动吗？", 24f, NativeTheme.foreground(ctx), true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(-1, -2));

        PreviewArea previewArea = new PreviewArea(ctx);
        content.addView(previewArea, new LinearLayout.LayoutParams(-1, 0, 1f));

        edgePreviewFrame = new FrameLayout(ctx);
        edgePreviewFrame.setBackground(NativeTheme.rounded(NativeTheme.card(ctx), dp(22)));
        edgePreviewFrame.setClipToOutline(true);
        edgePreviewFrame.setClipChildren(true);
        edgePreviewFrame.setElevation(dp(12));
        edgePreviewFrame.setContentDescription("左右边缘上下滑动动画预览");
        previewArea.addView(edgePreviewFrame);

        edgePreview = new EdgeSwipeIllustrationView(ctx);
        edgePreviewFrame.addView(edgePreview, new FrameLayout.LayoutParams(-1, -1));

        GradientDrawable borderBg = new GradientDrawable();
        borderBg.setColor(0);
        borderBg.setStroke(Math.max(1, dp(1f)), NativeTheme.hairline(ctx));
        borderBg.setCornerRadius(dp(22));
        View border = new View(ctx);
        border.setBackground(borderBg);
        border.setClickable(false);
        edgePreviewFrame.addView(border, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(18), dp(18), dp(18), dp(18));
        sheet.setBackground(roundedCard(ctx, dp(24)));
        sheet.setElevation(dp(14));
        LinearLayout.LayoutParams sheetParams = new LinearLayout.LayoutParams(-1, -2);
        sheetParams.leftMargin = dp(14);
        sheetParams.rightMargin = dp(14);
        sheetParams.topMargin = dp(8);
        sheetParams.bottomMargin = navigationInset + dp(14);
        content.addView(sheet, sheetParams);

        LinearLayout toggleRow = new LinearLayout(ctx);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(dp(12), dp(8), dp(8), dp(8));
        toggleRow.setBackground(NativeTheme.rounded(NativeTheme.isDark(ctx) ? 0x14FFFFFF : 0x0B000000, dp(16)));
        toggleRow.setClickable(true);
        toggleRow.setFocusable(true);
        sheet.addView(toggleRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout toggleTexts = new LinearLayout(ctx);
        toggleTexts.setOrientation(LinearLayout.VERTICAL);
        toggleRow.addView(toggleTexts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView toggleTitle = label("左右边缘上下滑动", 15f, NativeTheme.foreground(ctx), true);
        toggleTexts.addView(toggleTitle, new LinearLayout.LayoutParams(-1, -2));

        edgeHint = label("", 11.5f, NativeTheme.secondary(ctx), false);
        edgeHint.setLineSpacing(dp(1.5f), 1.15f);
        LinearLayout.LayoutParams thp = new LinearLayout.LayoutParams(-1, -2);
        thp.topMargin = dp(2);
        toggleTexts.addView(edgeHint, thp);

        final boolean initialEnabled = PlaybackSettings.modeSwipe(ctx);
        edgeToggle = new SettingsToggle(ctx);
        edgeToggle.setChecked(initialEnabled);
        edgeToggle.setContentDescription("左右边缘上下滑动切换全屏/半屏");
        edgeToggle.setOnCheckedChangeListener(new SettingsToggle.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(SettingsToggle button, boolean checked) {
                PlaybackSettings.setModeSwipe(ctx, checked);
                updateEdgeState(checked);
            }
        });
        toggleRow.addView(edgeToggle, new LinearLayout.LayoutParams(dp(64), dp(44)));
        toggleRow.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                edgeToggle.toggle();
            }
        });

        TextView doneButton = label("知道了", 15f, 0xFFFFFFFF, true);
        doneButton.setGravity(Gravity.CENTER);
        doneButton.setBackground(NativeTheme.rounded(NativeTheme.navBlue(ctx), dp(20)));
        doneButton.setClickable(true);
        doneButton.setFocusable(true);
        doneButton.setContentDescription("关闭手势说明");
        doneButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tap(v);
                dismiss();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(50));
        bp.topMargin = dp(14);
        sheet.addView(doneButton, bp);

        updateEdgeState(initialEnabled);
    }

    private void updateEdgeState(boolean enabled) {
        if (edgePreview != null) edgePreview.setButtonMode(!enabled);
        if (edgeHint != null) {
            edgeHint.setText(enabled
                ? "已开启：上下滑动切换半屏 / 全屏"
                : "已关闭：可点击右下角按钮切换");
            edgeHint.setTextColor(NativeTheme.secondary(getContext()));
        }
    }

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
            if (edgePreviewFrame != null) {
                edgePreviewFrame.measure(
                    MeasureSpec.makeMeasureSpec(frameWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(frameHeight, MeasureSpec.EXACTLY)
                );
            }
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            if (edgePreviewFrame == null) return;
            int frameWidth = edgePreviewFrame.getMeasuredWidth();
            int frameHeight = edgePreviewFrame.getMeasuredHeight();
            int frameLeft = (getWidth() - frameWidth) / 2;
            int frameTop = (getHeight() - frameHeight) / 2;
            edgePreviewFrame.layout(frameLeft, frameTop, frameLeft + frameWidth, frameTop + frameHeight);
        }
    }

    // -------------------------------------------------------------- fullscreen card

    private void buildFullscreenCard(Context ctx, int screenW, int screenH) {
        int cardWidth = landscape
            ? Math.min(screenW - dp(64), dp(560))
            : Math.min(screenW - dp(32), dp(420));
        if (cardWidth < dp(240)) cardWidth = Math.max(dp(200), screenW - dp(16));

        card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(landscape ? 16 : 18), dp(landscape ? 12 : 16),
            dp(landscape ? 16 : 18), dp(landscape ? 12 : 16));
        GradientDrawable bg = NativeTheme.rounded(NativeTheme.card(ctx), dp(22));
        bg.setStroke(Math.max(1, dp(0.8f)), NativeTheme.hairline(ctx));
        card.setBackground(bg);
        card.setElevation(dp(18));
        card.setClickable(true);
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(cardWidth, -2);
        cardParams.gravity = Gravity.CENTER;
        addView(card, cardParams);
        buildFullscreenGuide(ctx);
    }

    private void buildFullscreenGuide(final Context ctx) {
        card.addView(label("全屏手势", landscape ? 10.5f : 11.5f, NativeTheme.secondary(ctx), false),
            new LinearLayout.LayoutParams(-1, -2));
        TextView title = label(landscape ? "横屏全屏手势" : "全屏手势与按钮", landscape ? 19f : 21f,
            NativeTheme.foreground(ctx), true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = dp(4);
        card.addView(title, tp);
        TextView subtitle = label(landscape
                ? "长按加速 · 底部两角按钮 · 左右边缘调亮度 / 音量"
                : "长按加速、底部两角按钮，横屏还能上下滑调亮度 / 音量",
            landscape ? 11.5f : 12.5f, NativeTheme.secondary(ctx), false);
        subtitle.setLineSpacing(dp(2), 1.15f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(5);
        card.addView(subtitle, sp);

        if (!landscape) {
            FullscreenGuideGraphicView graphic = new FullscreenGuideGraphicView(ctx);
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, dp(126));
            gp.topMargin = dp(8);
            gp.bottomMargin = dp(4);
            card.addView(graphic, gp);
        }

        boolean dark = NativeTheme.isDark(ctx);
        int badgeBg = dark ? 0x332F7BE0 : 0x142F7BE0;
        int neutralBg = dark ? 0x1FFFFFFF : 0x0D000000;
        int accent = NativeTheme.navBlue(ctx);

        TextView speedBadge = label("2×", 15f, accent, true);
        speedBadge.setGravity(Gravity.CENTER);
        speedBadge.setBackground(NativeTheme.rounded(badgeBg, dp(12)));
        addFeatureRow(ctx, speedBadge,
            "长按画面加速",
            "按住视频画面，临时 2× 播放；松开立即恢复原速。", landscape);

        ImageView sideIcon = new ImageView(ctx);
        sideIcon.setImageResource(R.drawable.ic_side_lying_on);
        sideIcon.setColorFilter(NativeTheme.foreground(ctx));
        sideIcon.setPadding(dp(9), dp(9), dp(9), dp(9));
        sideIcon.setBackground(NativeTheme.rounded(neutralBg, dp(12)));
        addFeatureRow(ctx, sideIcon,
            "左下角按钮 · 侧躺模式",
            "开启 / 关闭侧躺模式，开启后画面跟随手机方向旋转。", landscape);

        ImageView collapseIcon = new ImageView(ctx);
        collapseIcon.setImageResource(R.drawable.ic_player_collapse);
        collapseIcon.setColorFilter(NativeTheme.foreground(ctx));
        collapseIcon.setPadding(dp(9), dp(9), dp(9), dp(9));
        collapseIcon.setBackground(NativeTheme.rounded(neutralBg, dp(12)));
        addFeatureRow(ctx, collapseIcon,
            landscape ? "右下角按钮 · 缩小到半屏" : "右下角按钮 · 退出全屏",
            landscape ? "点击退出横屏全屏，回到半屏播放。" : "点击退出竖屏全屏，回到半屏播放。", landscape);

        SwipeAxisGlyphView axisGlyph = new SwipeAxisGlyphView(ctx);
        axisGlyph.setBackground(NativeTheme.rounded(neutralBg, dp(12)));
        addFeatureRow(ctx, axisGlyph,
            "横屏 · 左右边缘上下滑",
            "左侧上下滑调节屏幕亮度，右侧上下滑调节媒体音量。", landscape);

        addDismissButton(ctx);
    }

    private void addFeatureRow(Context ctx, View icon, String title, String desc, boolean compact) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(compact ? 2 : 4), 0, dp(compact ? 2 : 4));
        int iconSize = dp(compact ? 36 : 42);
        row.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tParams = new LinearLayout.LayoutParams(0, -2, 1f);
        tParams.leftMargin = dp(10);
        row.addView(texts, tParams);

        texts.addView(label(title, compact ? 12.5f : 13.5f, NativeTheme.foreground(ctx), true),
            new LinearLayout.LayoutParams(-1, -2));
        TextView detail = label(desc, compact ? 11f : 12f, NativeTheme.secondary(ctx), false);
        detail.setLineSpacing(dp(1), 1.12f);
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(-1, -2);
        dp2.topMargin = dp(1);
        texts.addView(detail, dp2);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = dp(compact ? 2 : 4);
        card.addView(row, rowParams);
    }

    private void addDismissButton(Context ctx) {
        TextView button = label("知道了", landscape ? 13.5f : 14.5f, 0xFFFFFFFF, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(NativeTheme.rounded(NativeTheme.navBlue(ctx), dp(20)));
        button.setClickable(true);
        button.setContentDescription("关闭手势说明");
        button.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tap(v);
                dismiss();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(landscape ? 40 : 46));
        bp.topMargin = dp(landscape ? 6 : 12);
        card.addView(button, bp);
    }

    private GradientDrawable roundedCard(Context ctx, float radius) {
        GradientDrawable bg = NativeTheme.rounded(NativeTheme.card(ctx), radius);
        bg.setStroke(Math.max(1, dp(0.8f)), NativeTheme.hairline(ctx));
        return bg;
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
