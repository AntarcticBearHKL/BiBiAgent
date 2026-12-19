package com.bibiagent.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Simple player onboarding: neutral gray scrim with one plain tooltip card.
 * The edge guide keeps the edge-swipe switch and its 知道了 button.
 */
final class PlayerVisualGuideView extends FrameLayout {
    static final int TYPE_EDGE_SWIPE = 1;
    static final int TYPE_FULLSCREEN = 2;

    interface Listener {
        void onDismiss(PlayerVisualGuideView view);
    }

    private static final int SCRIM_COLOR = 0xA6222222;

    private final int guideType;
    private final Listener listener;
    private boolean dismissed;
    private int builtWidth;
    private int builtHeight;
    private SettingsToggle edgeToggle;
    private TextView edgeHint;

    PlayerVisualGuideView(Context context, int type, boolean landscape, Listener listener) {
        super(context);
        this.guideType = type;
        this.listener = listener;
        setClickable(true);
        setFocusable(true);
        rebuild();
    }

    int getGuideType() {
        return guideType;
    }

    boolean isLandscape() {
        return getWidth() > getHeight();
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
        setBackgroundColor(SCRIM_COLOR);

        int cardWidth = Math.min(screenW - dp(40), dp(360));
        if (cardWidth < dp(200)) cardWidth = Math.max(dp(180), screenW - dp(16));
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(18));
        GradientDrawable bg = NativeTheme.rounded(NativeTheme.card(ctx), dp(18));
        bg.setStroke(Math.max(1, dp(0.8f)), NativeTheme.hairline(ctx));
        card.setBackground(bg);
        card.setElevation(dp(12));
        card.setClickable(true);
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(cardWidth, -2);
        cardParams.gravity = Gravity.CENTER;
        addView(card, cardParams);

        if (guideType == TYPE_EDGE_SWIPE) {
            buildEdgeCard(ctx, card);
        } else {
            buildFullscreenCard(ctx, card);
        }
    }

    private void buildEdgeCard(Context ctx, LinearLayout card) {
        TextView title = label("左右边缘上下滑动", 18f, NativeTheme.foreground(ctx), true);
        card.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView desc = label("在视频左右边缘上下滑动，可切换半屏和全屏。", 13f, NativeTheme.secondary(ctx), false);
        desc.setLineSpacing(dp(2), 1.25f);
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(-1, -2);
        descParams.topMargin = dp(6);
        card.addView(desc, descParams);

        LinearLayout toggleRow = new LinearLayout(ctx);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(dp(12), dp(10), dp(8), dp(10));
        toggleRow.setBackground(NativeTheme.rounded(NativeTheme.isDark(ctx) ? 0x14FFFFFF : 0xFFF2F3F5, dp(14)));
        toggleRow.setClickable(true);
        toggleRow.setFocusable(true);
        LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(-1, -2);
        toggleParams.topMargin = dp(16);
        card.addView(toggleRow, toggleParams);

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        toggleRow.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView toggleTitle = label("开启左右边缘上下滑动", 14.5f, NativeTheme.foreground(ctx), true);
        texts.addView(toggleTitle, new LinearLayout.LayoutParams(-1, -2));

        edgeHint = label("", 11.5f, NativeTheme.secondary(ctx), false);
        edgeHint.setLineSpacing(dp(1.5f), 1.15f);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
        hintParams.topMargin = dp(2);
        texts.addView(edgeHint, hintParams);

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
        updateEdgeState(initialEnabled);

        addDoneButton(ctx, card);
    }

    private void updateEdgeState(boolean enabled) {
        if (edgeHint == null) return;
        edgeHint.setText(enabled
            ? "已开启：上下滑动切换半屏 / 全屏"
            : "已关闭：可点击右下角按钮切换");
        edgeHint.setTextColor(NativeTheme.secondary(getContext()));
    }

    private void buildFullscreenCard(Context ctx, LinearLayout card) {
        card.addView(label("全屏手势", 18f, NativeTheme.foreground(ctx), true),
            new LinearLayout.LayoutParams(-1, -2));
        String[] lines = {
            "长按画面：2 倍速播放，松开恢复原速",
            "左下角按钮：开启 / 关闭侧躺模式",
            "右下角按钮：退出全屏或缩小到半屏",
            "横屏时：左侧上下滑调亮度，右侧上下滑调音量"
        };
        for (int i = 0; i < lines.length; i += 1) {
            TextView line = label(lines[i], 13f, NativeTheme.secondary(ctx), false);
            line.setLineSpacing(dp(2), 1.25f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(i == 0 ? 10 : 6);
            card.addView(line, lp);
        }
        addDoneButton(ctx, card);
    }

    private void addDoneButton(Context ctx, LinearLayout card) {
        TextView done = label("知道了", 15f, 0xFFFFFFFF, true);
        done.setGravity(Gravity.CENTER);
        done.setBackground(NativeTheme.rounded(NativeTheme.navBlue(ctx), dp(14)));
        done.setClickable(true);
        done.setFocusable(true);
        done.setContentDescription("关闭手势说明");
        done.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tap(v);
                dismiss();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(48));
        bp.topMargin = dp(16);
        card.addView(done, bp);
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
