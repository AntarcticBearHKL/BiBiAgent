package com.bibiagent.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Global bottom drawer for the main shell. The peek keeps the original four
 * compact slots (视频流 / 动态 / AI / 当前第四个入口，默认设置); swiping up opens
 * global conversation history; tapping a conversation expands the chat.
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
    private String activeExtraId = "settings";
    private boolean hidden;
    private boolean forcedDark;
    private final LinearLayout row;

    GlassTabBarView(Context context) {
        super(context);
        this.context = context;
        this.row = new LinearLayout(context);
        this.row.setOrientation(LinearLayout.HORIZONTAL);
        this.row.setGravity(Gravity.CENTER_VERTICAL);
        this.row.setPadding(dp(6), dp(4), dp(6), dp(10));
        this.row.setMinimumHeight(dp(76));
        setPeekView(this.row);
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

    private boolean isFixed(String id) {
        return "recommend".equals(id) || "dynamic".equals(id) || "fish".equals(id);
    }

    private String[] compactIds() {
        String extra = activeExtraId;
        if (isFixed(extra) || indexOf(extra) < 0) extra = "settings";
        return new String[]{"recommend", "dynamic", "fish", extra};
    }

    private void rebuild() {
        this.row.removeAllViews();
        String[] compact = compactIds();
        for (int slot = 0; slot < compact.length; slot += 1) {
            final String id = compact[slot];
            final int idx = Math.max(0, indexOf(id));
            boolean on = id.equals(selectedId);
            boolean dark = NativeTheme.isDark(context);
            int softColor = soft[idx];
            int deepColor = deep[idx];
            LinearLayout item = new LinearLayout(context);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(4), dp(5), dp(4), dp(5));
            item.setClickable(true);
            item.setFocusable(true);
            item.setContentDescription(titles[idx]);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(18));
            bg.setColor(on ? softColor : 0);
            item.setBackground(bg);
            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(0, dp(62), 1f);
            itemLp.leftMargin = dp(3);
            itemLp.rightMargin = dp(3);

            ImageView icon = new ImageView(context);
            icon.setImageResource(icons[idx]);
            icon.setColorFilter(on ? (dark ? ((deepColor & 0x00FFFFFF) | 0xFF000000) : deepColor)
                : NativeTheme.secondary(context));
            item.addView(icon, new LinearLayout.LayoutParams(dp(on ? 24 : 22), dp(on ? 24 : 22)));

            TextView label = new TextView(context);
            label.setText(titles[idx]);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
            label.setTypeface(on ? NativeTheme.titleTypeface() : NativeTheme.bodyTypeface());
            label.setIncludeFontPadding(false);
            label.setSingleLine(true);
            label.setTextColor(on ? (dark ? ((deepColor & 0x00FFFFFF) | 0xFF000000) : deepColor)
                : NativeTheme.secondary(context));
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-2, -2);
            labelLp.topMargin = dp(4);
            item.addView(label, labelLp);

            item.setSelected(on);
            item.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tap(v);
                    if (ids[idx].equals(selectedId)) {
                        if (onReselect != null) onReselect.reselect(ids[idx]);
                        return;
                    }
                    if ("fish".equals(ids[idx])) {
                        // AI has no separate page: the same bottom drawer lists all
                        // conversations, so keep the current tab highlighted.
                        if (onSelect != null) onSelect.select("fish");
                        return;
                    }
                    activeExtraId = isFixed(ids[idx]) ? "settings" : ids[idx];
                    selectedId = ids[idx];
                    rebuild();
                    if (onSelect != null) onSelect.select(ids[idx]);
                }
            });
            this.row.addView(item, itemLp);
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
        }
        if (id != null && !id.isEmpty()) {
            activeExtraId = id;
            selectedId = id;
            rebuild();
        }
    }

    void selectId(String id, boolean notify) {
        if (id == null || id.isEmpty()) return;
        int index = indexOf(id);
        if (index < 0) return;
        if ("search".equals(id)) {
            if (notify && onSelect != null) onSelect.select(id);
            return;
        }
        activeExtraId = isFixed(id) ? "settings" : id;
        boolean changed = !id.equals(selectedId);
        selectedId = id;
        if (changed) rebuild();
        if (notify && onSelect != null) onSelect.select(id);
    }

    void previewExpansion(float value) {
        if (value <= 0.01f) {
            if (isExpanded()) closeDrawer();
        } else if (value > 0.3f && !isExpanded() && getMode() == MODE_COLLAPSED) {
            openHistory();
        }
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
            setPeekAllowed(false, animate);
            if (!this.hidden) {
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
                setAlpha(animate ? 0f : 1f);
                if (animate) animate().alpha(1f).setDuration(160L).start();
            }
            setPeekAllowed(true, animate);
        }
    }

    View peekAnchor() {
        return getPeekAnchor();
    }
}
