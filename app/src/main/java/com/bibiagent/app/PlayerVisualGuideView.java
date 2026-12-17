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
 *  - edge swipe / bottom-right button toggle: half-screen/full-screen switching;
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

    PlayerVisualGuideView(Context context, int type, boolean landscape, Listener listener) {
        super(context);
        this.guideType = type;
        this.landscape = landscape;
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

        if (guideType == TYPE_EDGE_SWIPE) {
            buildEdgeGuide(ctx);
        } else {
            buildFullscreenGuide(ctx);
        }
    }

    private void buildEdgeGuide(final Context ctx) {
        final boolean initialEnabled = PlaybackSettings.modeSwipe(ctx);
        card.addView(label("播放器手势", landscape ? 10.5f : 11.5f, NativeTheme.secondary(ctx), false),
            new LinearLayout.LayoutParams(-1, -2));
        final TextView title = label("", landscape ? 19f : 21f, NativeTheme.foreground(ctx), true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = dp(4);
        card.addView(title, tp);
        final TextView subtitle = label("", landscape ? 11.5f : 12.5f, NativeTheme.secondary(ctx), false);
        subtitle.setLineSpacing(dp(2), 1.15f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(5);
        card.addView(subtitle, sp);

        LinearLayout toggleRow = new LinearLayout(ctx);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(dp(12), dp(6), dp(6), dp(6));
        toggleRow.setBackground(NativeTheme.rounded(NativeTheme.isDark(ctx) ? 0x14FFFFFF : 0x0A000000, dp(14)));
        toggleRow.setClickable(true);
        TextView toggleLabel = label("左右边缘滑动切换", landscape ? 13f : 14f, NativeTheme.foreground(ctx), true);
        toggleRow.addView(toggleLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        final SettingsToggle toggle = new SettingsToggle(ctx);
        toggle.setChecked(initialEnabled);
        toggle.setContentDescription("左右边缘滑动切换全屏/半屏");
        toggleRow.addView(toggle, new LinearLayout.LayoutParams(dp(60), dp(44)));
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(-1, -2);
        trp.topMargin = dp(landscape ? 6 : 10);
        card.addView(toggleRow, trp);

        final EdgeSwipeIllustrationView illustration = new EdgeSwipeIllustrationView(ctx);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, dp(landscape ? 108 : 190));
        ip.topMargin = dp(landscape ? 4 : 6);
        ip.bottomMargin = dp(landscape ? 4 : 6);
        card.addView(illustration, ip);

        applyEdgeGuideMode(title, subtitle, illustration, initialEnabled);
        toggle.setOnCheckedChangeListener(new SettingsToggle.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(SettingsToggle button, boolean checked) {
                PlaybackSettings.setModeSwipe(ctx, checked);
                applyEdgeGuideMode(title, subtitle, illustration, checked);
            }
        });
        toggleRow.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle.toggle();
            }
        });

        addDismissButton(ctx);
    }

    private void applyEdgeGuideMode(TextView title, TextView subtitle,
                                    EdgeSwipeIllustrationView illustration, boolean enabled) {
        if (enabled) {
            title.setText("左右边缘上下滑动");
            subtitle.setText("在屏幕两侧边缘上下滑动，随时切换半屏 / 全屏");
        } else {
            title.setText("点击右下角按钮切换");
            subtitle.setText("点击视频右下角的放大按钮进入全屏，再次点击回到半屏");
        }
        illustration.setButtonMode(!enabled);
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
