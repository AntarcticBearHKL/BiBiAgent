package com.bibiagent.app;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * Shared input shell used by drawer chat, new-chat and video Q&amp;A.
 * It intentionally carries no fill and no blur layer of its own: the input sits
 * directly on the shared frosted drawer sheet so every part samples one backdrop.
 */
final class FrostedInputBox {
    static final float HEIGHT_DP = 54.0f;
    static final float RADIUS_DP = 6.0f;

    final FrameLayout frame;
    final LinearLayout row;
    private final Context context;

    FrostedInputBox(Context context, View source, boolean dark) {
        this.context = context;
        this.frame = new FrameLayout(context);
        this.frame.setClipChildren(true);
        this.row = new LinearLayout(context);
        this.row.setOrientation(LinearLayout.HORIZONTAL);
        this.row.setGravity(Gravity.CENTER_VERTICAL);
        this.row.setPadding(NativeTheme.dp(context, 12.0f), 0, NativeTheme.dp(context, 5.0f), 0);
        this.frame.addView(this.row, new FrameLayout.LayoutParams(-1, -1));
        applyTheme(dark, source);
    }

    void applyTheme(boolean dark, View source) {
        // No separate background / blur sampling; the drawer frosted backdrop is shared.
        this.frame.setBackground(null);
        this.frame.setForeground(null);
    }

    void setSource(View source) {
    }
}
