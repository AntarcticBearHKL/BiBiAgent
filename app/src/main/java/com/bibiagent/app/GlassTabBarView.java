package com.bibiagent.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Global bottom drawer for the main shell. Replaces the old floating/expandable
 * tab bar with the same persistent drawer used by the player: collapsed it only
 * peeks with the original navigation choices inside; swiping up opens global
 * conversation history; tapping a conversation expands the chat; swiping down
 * closes it.
 */
final class GlassTabBarView extends ChatDrawerOverlay {
    interface OnReselect {
        void reselect(String id);
    }

    interface OnSelect {
        void select(String id);
    }

    interface OnCycle {
        void cycle(int direction);
    }

    private final Context context;
    private final String[] titles = {"视频流", "动态", "AI", "收藏夹", "稍后再看", "播放历史", "搜索", "消息", "设置"};
    private final String[] ids = {"recommend", "dynamic", "fish", "favorites", "watch_later", "history", "search", "messages", "settings"};
    private final int[] icons = {R.drawable.ic_nav_home, R.drawable.ic_nav_dynamic, R.drawable.ic_nav_ai,
        R.drawable.ic_nav_favorite, R.drawable.ic_nav_watch_later, R.drawable.ic_nav_history,
        R.drawable.ic_nav_search, R.drawable.ic_nav_messages, R.drawable.ic_nav_settings};
    private final int[] soft = {-603691, -3281955, -2369548, -267834, -2234156, -2234156, -1645318, -863259, -4004122};
    private final int[] deep = {-4825736, -11629714, -9476955, -6194126, -10649774, -10649774, -10593624, -6137216, -12219252};

    private OnSelect onSelect;
    private OnReselect onReselect;
    private OnCycle onCycle;
    private Runnable onExpand;
    private String selectedId = "recommend";
    private boolean hidden;
    private boolean forcedDark;
    private final HorizontalScrollView scroller;
    private final LinearLayout row;
    private float previewing = 0f;

    GlassTabBarView(Context context) {
        super(context);
        this.context = context;
        this.scroller = new HorizontalScrollView(context);
        this.scroller.setHorizontalScrollBarEnabled(false);
        this.scroller.setOverScrollMode(OVER_SCROLL_NEVER);
        this.scroller.setFillViewport(true);
        this.row = new LinearLayout(context);
        this.row.setOrientation(LinearLayout.HORIZONTAL);
        this.row.setGravity(Gravity.CENTER_VERTICAL);
        this.row.setPadding(dp(6), 0, dp(6), dp(5));
        this.row.setMinimumHeight(dp(46));
        this.scroller.addView(this.row, new HorizontalScrollView.LayoutParams(-2, -2));
        setPeekView(this.scroller);
        rebuild();
    }

    private int dp(float value) {
        return NativeTheme.dp(context, value);
    }

    private int indexOf(String id) {
        if (id == null) return -1;
        for (int i = 0; i < ids.length; i += 1) {
            if (ids[i].equals(id)) return i;
        }
        return -1;
    }

    private void rebuild() {
        this.row.removeAllViews();
        for (int i = 0; i < ids.length; i += 1) {
            final int index = i;
            final String id = ids[i];
            boolean on = id.equals(selectedId);
            int softColor = soft[i];
            int deepColor = deep[i];
            boolean dark = NativeTheme.isDark(context);
            LinearLayout pill = new LinearLayout(context);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setPadding(dp(9), 0, dp(10), 0);
            pill.setMinimumHeight(dp(38));
            pill.setClickable(true);
            pill.setFocusable(true);
            pill.setContentDescription(titles[i]);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(14));
            bg.setColor(on ? softColor : 0);
            pill.setBackground(bg);
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(-2, dp(38));
            pillLp.leftMargin = dp(2);
            pillLp.rightMargin = dp(2);

            ImageView icon = new ImageView(context);
            icon.setImageResource(icons[i]);
            int iconColor = on ? (dark ? ((deepColor & 0x00FFFFFF) | 0xFF000000) : deepColor)
                : NativeTheme.secondary(context);
            icon.setColorFilter(iconColor);
            pill.addView(icon, new LinearLayout.LayoutParams(dp(15), dp(15)));

            TextView label = new TextView(context);
            label.setText(titles[i]);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            label.setTypeface(on ? NativeTheme.titleTypeface() : NativeTheme.bodyTypeface());
            label.setIncludeFontPadding(false);
            label.setSingleLine(true);
            label.setTextColor(on ? (dark ? ((deepColor & 0x00FFFFFF) | 0xFF000000) : deepColor)
                : NativeTheme.secondary(context));
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-2, -2);
            labelLp.leftMargin = dp(5);
            pill.addView(label, labelLp);

            pill.setSelected(on);
            pill.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tap(v);
                    if (ids[index].equals(selectedId)) {
                        if (onReselect != null) onReselect.reselect(ids[index]);
                    } else if (onSelect != null) {
                        onSelect.select(ids[index]);
                    }
                }
            });
            this.row.addView(pill, pillLp);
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

    void setBackdropSource(View view) {
        // The drawer supplies its own elevated surface + top shadow.
    }

    void setForcedDark(boolean value) {
        if (this.forcedDark == value) return;
        this.forcedDark = value;
        rebuild();
    }

    void setFourth(String title, int iconRes, String id) {
        int idx = indexOf(id);
        if (idx >= 0) {
            if (title != null && !title.trim().isEmpty()) titles[idx] = title.trim();
            if (iconRes != 0) icons[idx] = iconRes;
            rebuild();
        }
        if (id != null && !id.isEmpty()) selectId(id, false);
    }

    void selectId(String id, boolean notify) {
        if (id == null || id.isEmpty()) return;
        if (id.equals(selectedId)) {
            if (notify && onReselect != null) onReselect.reselect(id);
            return;
        }
        selectedId = id;
        rebuild();
    }

    void previewExpansion(float value) {
        this.previewing = value;
        if (value <= 0.01f) {
            if (isExpanded()) closeDrawer();
        } else if (value > 0.3f && !isExpanded() && getMode() == MODE_COLLAPSED) {
            openHistory();
        }
    }

    @Override
    boolean isExpanded() {
        return super.isExpanded();
    }

    void collapse() {
        closeDrawer();
    }

    void setExpanded(boolean expanded, boolean animate) {
        if (expanded) {
            if (getMode() != MODE_HISTORY && getMode() != MODE_CHAT) openHistory();
        } else if (isExpanded()) {
            closeDrawer();
        }
    }

    void setHidden(boolean shouldHide, boolean animate) {
        if (shouldHide) {
            if (isExpanded()) closeDrawer();
            setPeekAllowed(false);
            if (this.hidden != true) {
                this.hidden = true;
                if (animate) animate().alpha(0f).setDuration(140L).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (hidden) setVisibility(GONE);
                    }
                }).start();
                else setVisibility(GONE);
            }
        } else {
            if (this.hidden) {
                this.hidden = false;
                setVisibility(VISIBLE);
                animate().cancel();
                setAlpha(0f);
                if (animate) animate().alpha(1f).setDuration(160L).start();
                else setAlpha(1f);
            }
            setPeekAllowed(true);
        }
    }

    View peekAnchor() {
        return getPeekAnchor();
    }
}
