package com.bibiagent.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** Shared frosted single-line input shell used by normal chat and video Q&amp;A. */
final class FrostedInputBox {
    static final float HEIGHT_DP = 54.0f;
    static final float RADIUS_DP = 6.0f;

    final FrameLayout frame;
    final LinearLayout row;
    final FrostedBackdropView blur;
    private final Context context;

    FrostedInputBox(Context context, View source, boolean dark) {
        this.context = context;
        this.frame = new FrameLayout(context);
        this.frame.setClipChildren(true);
        this.frame.setClipToOutline(true);
        this.blur = new FrostedBackdropView(context);
        this.blur.setClickable(false);
        this.blur.setBlurRadiusDp(24.0f);
        this.blur.setGpuBlurEnabled(false);
        this.frame.addView(this.blur, new FrameLayout.LayoutParams(-1, -1));
        this.row = new LinearLayout(context);
        this.row.setOrientation(LinearLayout.HORIZONTAL);
        this.row.setGravity(Gravity.CENTER_VERTICAL);
        this.row.setPadding(NativeTheme.dp(context, 12.0f), 0, NativeTheme.dp(context, 5.0f), 0);
        this.frame.addView(this.row, new FrameLayout.LayoutParams(-1, -1));
        applyTheme(dark, source);
    }

    void applyTheme(boolean dark, View source) {
        float radius = NativeTheme.dp(this.context, RADIUS_DP);
        this.frame.setBackground(NativeTheme.rounded(dark ? 0xFF22242B : 0xFFFFFFFF, radius));
        GradientDrawable border = NativeTheme.rounded(0, radius);
        border.setStroke(Math.max(1, NativeTheme.dp(this.context, 0.8f)), NativeTheme.hairline(this.context, dark));
        this.frame.setForeground(border);
        this.blur.setTint(NativeTheme.inputGlassTint(this.context, dark));
        this.blur.setSource(source);
    }

    void setSource(View source) {
        this.blur.setSource(source);
    }
}
