package com.o11a1.videotest;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/* First-run / replayable gesture and layout tutorial. */
final class TutorialView extends FrameLayout {
    interface Listener {
        void onClose();
        void onLayoutChanged(int mode);
    }

    private static final int PAGE_COUNT = 7;
    private final Context context;
    private final Listener listener;
    private final LinearLayout content;
    private final TextView stepLabel;
    private final TextView prevButton;
    private final TextView nextButton;
    private final TextView titleView;
    private int page;

    TutorialView(Context context, Listener listener) {
        super(context);
        this.context = context;
        this.listener = listener;
        setBackgroundColor(0xCC000000);
        setClickable(true);
        setFocusable(true);

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int cardWidth = Math.min(screenWidth - NativeTheme.dp(context, 40.0f), NativeTheme.dp(context, 460.0f));
        int cardHeight = Math.min(screenHeight - statusBar() - NativeTheme.dp(context, 34.0f), NativeTheme.dp(context, 620.0f));

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(1);
        card.setPadding(NativeTheme.dp(context, 22.0f), NativeTheme.dp(context, 18.0f), NativeTheme.dp(context, 22.0f), NativeTheme.dp(context, 16.0f));
        GradientDrawable cardBg = NativeTheme.rounded(NativeTheme.card(context), NativeTheme.dp(context, 22.0f));
        cardBg.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)), NativeTheme.hairline(context));
        card.setBackground(cardBg);
        card.setElevation(NativeTheme.dp(context, 24.0f));
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(cardWidth, cardHeight);
        cardParams.gravity = Gravity.CENTER;
        addView(card, cardParams);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(0);
        header.setGravity(16);
        card.addView(header, new LinearLayout.LayoutParams(-1, NativeTheme.dp(context, 34.0f)));
        TextView headerTitle = new TextView(context);
        headerTitle.setText("教程");
        headerTitle.setTextColor(NativeTheme.foreground(context));
        headerTitle.setTextSize(2, 16.0f);
        headerTitle.setTypeface(NativeTheme.titleTypeface());
        header.addView(headerTitle, new LinearLayout.LayoutParams(0, -2, 1.0f));
        this.stepLabel = new TextView(context);
        this.stepLabel.setTextColor(NativeTheme.tertiary(context));
        this.stepLabel.setTextSize(2, 10.0f);
        this.stepLabel.setTypeface(NativeTheme.numberTypeface());
        header.addView(this.stepLabel, new LinearLayout.LayoutParams(-2, -2));
        TextView skip = new TextView(context);
        skip.setText("跳过");
        skip.setTextColor(NativeTheme.secondary(context));
        skip.setTextSize(2, 12.0f);
        skip.setTypeface(NativeTheme.bodyTypeface());
        skip.setPadding(NativeTheme.dp(context, 10.0f), NativeTheme.dp(context, 2.0f), 0, NativeTheme.dp(context, 2.0f));
        skip.setOnClickListener(new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public void onClick(View view) {
                Haptics.tap(view);
                TutorialView.this.finish();
            }
        });
        LinearLayout.LayoutParams skipParams = new LinearLayout.LayoutParams(-2, -2);
        skipParams.leftMargin = NativeTheme.dp(context, 10.0f);
        header.addView(skip, skipParams);

        View headerLine = new View(context);
        headerLine.setBackgroundColor(NativeTheme.hairline(context));
        LinearLayout.LayoutParams headerLineParams = new LinearLayout.LayoutParams(-1, Math.max(1, NativeTheme.dp(context, 0.5f)));
        headerLineParams.topMargin = NativeTheme.dp(context, 10.0f);
        card.addView(headerLine, headerLineParams);

        ScrollView scroll = new ScrollView(context);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        this.content = new LinearLayout(context);
        this.content.setOrientation(1);
        this.content.setGravity(Gravity.CENTER_VERTICAL);
        this.content.setPadding(0, NativeTheme.dp(context, 14.0f), 0, NativeTheme.dp(context, 8.0f));
        scroll.addView(this.content, new FrameLayout.LayoutParams(-1, -2));
        card.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1.0f));

        this.titleView = new TextView(context);
        this.titleView.setTextColor(NativeTheme.foreground(context));
        this.titleView.setTextSize(2, 21.0f);
        this.titleView.setTypeface(NativeTheme.titleTypeface());
        this.titleView.setLineSpacing(NativeTheme.dp(context, 1.0f), 1.0f);

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(0);
        footer.setGravity(16);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(-1, NativeTheme.dp(context, 46.0f));
        footerParams.topMargin = NativeTheme.dp(context, 6.0f);
        card.addView(footer, footerParams);
        this.prevButton = new TextView(context);
        this.prevButton.setText("上一步");
        this.prevButton.setTextColor(NativeTheme.secondary(context));
        this.prevButton.setTextSize(2, 13.0f);
        this.prevButton.setTypeface(NativeTheme.titleTypeface());
        this.prevButton.setGravity(17);
        this.prevButton.setPadding(NativeTheme.dp(context, 14.0f), 0, NativeTheme.dp(context, 14.0f), 0);
        this.prevButton.setOnClickListener(new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public void onClick(View view) {
                Haptics.tap(view);
                if (TutorialView.this.page > 0) {
                    TutorialView.this.page -= 1;
                    TutorialView.this.showPage();
                }
            }
        });
        footer.addView(this.prevButton, new LinearLayout.LayoutParams(-2, NativeTheme.dp(context, 42.0f)));
        View spacer = new View(context);
        footer.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1.0f));
        this.nextButton = new TextView(context);
        this.nextButton.setTextColor(-1);
        this.nextButton.setTextSize(2, 13.0f);
        this.nextButton.setTypeface(NativeTheme.titleTypeface());
        this.nextButton.setGravity(17);
        this.nextButton.setPadding(NativeTheme.dp(context, 20.0f), 0, NativeTheme.dp(context, 20.0f), 0);
        this.nextButton.setBackground(NativeTheme.rounded(NativeTheme.navBlue(context), NativeTheme.dp(context, 21.0f)));
        this.nextButton.setOnClickListener(new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public void onClick(View view) {
                Haptics.tap(view);
                if (TutorialView.this.page >= PAGE_COUNT - 1) {
                    TutorialView.this.finish();
                    return;
                }
                TutorialView.this.page += 1;
                TutorialView.this.showPage();
            }
        });
        footer.addView(this.nextButton, new LinearLayout.LayoutParams(-2, NativeTheme.dp(context, 42.0f)));

        showPage();
    }

    private void showPage() {
        this.stepLabel.setText((this.page + 1) + " / " + PAGE_COUNT);
        this.prevButton.setVisibility(this.page == 0 ? 4 : 0);
        this.nextButton.setText(this.page == PAGE_COUNT - 1 ? "完成" : "下一步");
        this.content.removeAllViews();
        switch (this.page) {
            case 0:
                addIllustrationToolbar();
                addTitle("底部工具栏，上滑展开");
                addBody("按住首页底部的磨砂工具栏向上滑动，可以展开全部页面入口。向下滑动即可收起。");
                break;
            case 1:
                addTitle("三种视频流");
                addBody("首页支持三种视频流，适合不同观看习惯。点击下面的模式会立即切换：");
                addModePicker();
                addBody("也可以在 设置 → 首页布局 里切换。");
                break;
            case 2:
                addIllustrationQuickSwitch();
                addTitle("左右快速切换");
                addBody("在首页底部工具栏上左右滑动，可以直接循环切换三种视频流，不需要进入设置。\n\n← 抖音    YouTube    Bilibili →");
                addCurrentLayoutRow();
                break;
            case 3:
                addIllustrationFrictionless();
                addTitle("无摩擦模式");
                addBody("开启后首页会缓慢自动向下巡航，像传送带一样不断出现新视频；手指一碰就停，松手后继续。适合不想一直滑动的场景。");
                addFeatureRow("无摩擦滚动", "自动缓慢向下滚动", FrictionlessSettings.enabled(this.context), new SettingsToggle.OnCheckedChangeListener() {
                    @Override // com.o11a1.videotest.SettingsToggle.OnCheckedChangeListener
                    public void onCheckedChanged(SettingsToggle button, boolean checked) {
                        FrictionlessSettings.setEnabled(TutorialView.this.context, checked);
                    }
                });
                break;
            case 4:
                addIllustrationSideLying();
                addTitle("侧躺模式");
                addBody("侧躺模式会跟随手机方向手动旋转播放器：你侧躺时，画面也跟着转到正对你的方向。视频左下角的手机图标也可以随时开关。");
                addFeatureRow("侧躺模式", "根据手机方向手动旋转视频", SideLyingMode.enabled(this.context), new SettingsToggle.OnCheckedChangeListener() {
                    @Override // com.o11a1.videotest.SettingsToggle.OnCheckedChangeListener
                    public void onCheckedChanged(SettingsToggle button, boolean checked) {
                        SideLyingMode.setEnabled(TutorialView.this.context, checked);
                    }
                });
                break;
            case 5:
                addTitle("播放器手势");
                addBody("视频画面内支持这些手势：");
                addGestureGrid();
                addFeatureRow("滑动切换半屏/全屏", "关闭后仍可用右下角全屏按钮", PlaybackSettings.modeSwipe(this.context), new SettingsToggle.OnCheckedChangeListener() {
                    @Override // com.o11a1.videotest.SettingsToggle.OnCheckedChangeListener
                    public void onCheckedChanged(SettingsToggle button, boolean checked) {
                        PlaybackSettings.setModeSwipe(TutorialView.this.context, checked);
                    }
                });
                addBody("左右拖动调整进度；长按临时 2× 加速；横屏时左侧上下调亮度、右侧上下调音量。");
                break;
            default:
                addTitle("准备开始");
                addBody("教程到这里就结束了。下面是当前状态，之后可以在 设置 → 外观 / 播放 里重新打开本教程，或随时调整这些开关。");
                addSummaryRow("首页布局", HomeFeedLayout.title(this.context));
                addSummaryRow("无摩擦滚动", FrictionlessSettings.enabled(this.context) ? "开启" : "关闭");
                addSummaryRow("侧躺模式", SideLyingMode.enabled(this.context) ? "开启" : "关闭");
                addSummaryRow("滑动切换半屏/全屏", PlaybackSettings.modeSwipe(this.context) ? "开启" : "关闭");
                addBody("提示：首页底部工具栏左右滑动可以快速切换视频流；上滑可以展开全部入口。");
                break;
        }
    }

    private void addTitle(String text) {
        TextView title = new TextView(this.context);
        title.setText(text);
        title.setTextColor(NativeTheme.foreground(this.context));
        title.setTextSize(2, 21.0f);
        title.setTypeface(NativeTheme.titleTypeface());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = NativeTheme.dp(this.context, 12.0f);
        this.content.addView(title, params);
    }

    private void addBody(String text) {
        TextView body = new TextView(this.context);
        body.setText(text);
        body.setTextColor(NativeTheme.secondary(this.context));
        body.setTextSize(2, 13.0f);
        body.setTypeface(NativeTheme.bodyTypeface());
        NativeTheme.applyIosLineHeight(body, 19.0f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = NativeTheme.dp(this.context, 8.0f);
        this.content.addView(body, params);
    }

    private void addIllustrationToolbar() {
        LinearLayout box = new LinearLayout(this.context);
        box.setOrientation(1);
        box.setGravity(17);
        box.setPadding(0, NativeTheme.dp(this.context, 6.0f), 0, NativeTheme.dp(this.context, 2.0f));
        TextView arrow = new TextView(this.context);
        arrow.setText("↑");
        arrow.setTextColor(NativeTheme.navBlue(this.context));
        arrow.setTextSize(2, 34.0f);
        arrow.setGravity(17);
        box.addView(arrow);
        LinearLayout bar = new LinearLayout(this.context);
        bar.setOrientation(0);
        bar.setGravity(17);
        bar.setPadding(NativeTheme.dp(this.context, 12.0f), 0, NativeTheme.dp(this.context, 12.0f), 0);
        bar.setBackground(NativeTheme.rounded(NativeTheme.isDark(this.context) ? 0x22FFFFFF : 0x0D000000, NativeTheme.dp(this.context, 18.0f)));
        String[] labels = {"推荐", "动态", "Agent", "设置"};
        for (String label : labels) {
            TextView item = new TextView(this.context);
            item.setText(label);
            item.setTextColor(NativeTheme.secondary(this.context));
            item.setTextSize(2, 10.0f);
            item.setTypeface(NativeTheme.bodyTypeface());
            item.setGravity(17);
            bar.addView(item, new LinearLayout.LayoutParams(0, NativeTheme.dp(this.context, 42.0f), 1.0f));
        }
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(-1, NativeTheme.dp(this.context, 42.0f));
        barParams.leftMargin = NativeTheme.dp(this.context, 14.0f);
        barParams.rightMargin = NativeTheme.dp(this.context, 14.0f);
        box.addView(bar, barParams);
        this.content.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addIllustrationQuickSwitch() {
        LinearLayout box = new LinearLayout(this.context);
        box.setOrientation(0);
        box.setGravity(17);
        box.setPadding(0, NativeTheme.dp(this.context, 10.0f), 0, NativeTheme.dp(this.context, 4.0f));
        TextView left = new TextView(this.context);
        left.setText("←");
        left.setTextColor(NativeTheme.navBlue(this.context));
        left.setTextSize(2, 24.0f);
        box.addView(left);
        TextView modes = new TextView(this.context);
        modes.setText("抖音   YouTube   Bilibili");
        modes.setTextColor(NativeTheme.foreground(this.context));
        modes.setTextSize(2, 12.0f);
        modes.setTypeface(NativeTheme.titleTypeface());
        modes.setPadding(NativeTheme.dp(this.context, 10.0f), 0, NativeTheme.dp(this.context, 10.0f), 0);
        box.addView(modes);
        TextView right = new TextView(this.context);
        right.setText("→");
        right.setTextColor(NativeTheme.navBlue(this.context));
        right.setTextSize(2, 24.0f);
        box.addView(right);
        this.content.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addIllustrationFrictionless() {
        TextView arrow = new TextView(this.context);
        arrow.setText("↓  自动巡航  ↓");
        arrow.setTextColor(NativeTheme.navBlue(this.context));
        arrow.setTextSize(2, 18.0f);
        arrow.setTypeface(NativeTheme.titleTypeface());
        arrow.setGravity(17);
        arrow.setPadding(0, NativeTheme.dp(this.context, 16.0f), 0, NativeTheme.dp(this.context, 2.0f));
        this.content.addView(arrow, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addIllustrationSideLying() {
        TextView icon = new TextView(this.context);
        icon.setText("↻  手机转向  ·  画面跟着转");
        icon.setTextColor(NativeTheme.navBlue(this.context));
        icon.setTextSize(2, 18.0f);
        icon.setTypeface(NativeTheme.titleTypeface());
        icon.setGravity(17);
        icon.setPadding(0, NativeTheme.dp(this.context, 16.0f), 0, NativeTheme.dp(this.context, 2.0f));
        this.content.addView(icon, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addGestureGrid() {
        LinearLayout grid = new LinearLayout(this.context);
        grid.setOrientation(1);
        LinearLayout row1 = new LinearLayout(this.context);
        row1.setOrientation(0);
        row1.addView(gestureCard("↔", "左右拖动", "调整播放进度"), new LinearLayout.LayoutParams(0, -2, 1.0f));
        LinearLayout.LayoutParams gap1 = new LinearLayout.LayoutParams(0, -2, 1.0f);
        gap1.leftMargin = NativeTheme.dp(this.context, 8.0f);
        row1.addView(gestureCard("2×", "长按", "临时加速播放"), gap1);
        LinearLayout row2 = new LinearLayout(this.context);
        row2.setOrientation(0);
        row2.addView(gestureCard("☀", "左侧上下", "调节亮度"), new LinearLayout.LayoutParams(0, -2, 1.0f));
        LinearLayout.LayoutParams gap2 = new LinearLayout.LayoutParams(0, -2, 1.0f);
        gap2.leftMargin = NativeTheme.dp(this.context, 8.0f);
        row2.addView(gestureCard("◉", "右侧上下", "调节音量"), gap2);
        LinearLayout.LayoutParams rowParams1 = new LinearLayout.LayoutParams(-1, -2);
        rowParams1.topMargin = NativeTheme.dp(this.context, 10.0f);
        grid.addView(row1, rowParams1);
        LinearLayout.LayoutParams rowParams2 = new LinearLayout.LayoutParams(-1, -2);
        rowParams2.topMargin = NativeTheme.dp(this.context, 8.0f);
        grid.addView(row2, rowParams2);
        this.content.addView(grid, new LinearLayout.LayoutParams(-1, -2));
    }

    private View gestureCard(String symbol, String title, String detail) {
        LinearLayout card = new LinearLayout(this.context);
        card.setOrientation(1);
        card.setPadding(NativeTheme.dp(this.context, 12.0f), NativeTheme.dp(this.context, 10.0f), NativeTheme.dp(this.context, 12.0f), NativeTheme.dp(this.context, 10.0f));
        card.setBackground(NativeTheme.rounded(NativeTheme.isDark(this.context) ? 0x18FFFFFF : 0x0A000000, NativeTheme.dp(this.context, 12.0f)));
        TextView mark = new TextView(this.context);
        mark.setText(symbol);
        mark.setTextColor(NativeTheme.navBlue(this.context));
        mark.setTextSize(2, 21.0f);
        mark.setTypeface(NativeTheme.titleTypeface());
        card.addView(mark);
        TextView name = new TextView(this.context);
        name.setText(title);
        name.setTextColor(NativeTheme.foreground(this.context));
        name.setTextSize(2, 12.0f);
        name.setTypeface(NativeTheme.titleTypeface());
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-1, -2);
        nameParams.topMargin = NativeTheme.dp(this.context, 4.0f);
        card.addView(name, nameParams);
        TextView desc = new TextView(this.context);
        desc.setText(detail);
        desc.setTextColor(NativeTheme.secondary(this.context));
        desc.setTextSize(2, 10.0f);
        desc.setTypeface(NativeTheme.bodyTypeface());
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(-1, -2);
        descParams.topMargin = NativeTheme.dp(this.context, 2.0f);
        card.addView(desc, descParams);
        return card;
    }

    private void addModePicker() {
        LinearLayout row = new LinearLayout(this.context);
        row.setOrientation(0);
        int current = HomeFeedLayout.mode(this.context);
        String[] labels = HomeFeedLayout.labels;
        String[] details = {"全屏沉浸", "列表大图", "双列网格"};
        for (int i = 0; i < labels.length; i += 1) {
            final int index = i;
            final int mode = HomeFeedLayout.modeAtDisplayIndex(i);
            boolean active = mode == current;
            LinearLayout card = new LinearLayout(this.context);
            card.setOrientation(1);
            card.setGravity(17);
            card.setPadding(NativeTheme.dp(this.context, 4.0f), NativeTheme.dp(this.context, 10.0f), NativeTheme.dp(this.context, 4.0f), NativeTheme.dp(this.context, 10.0f));
            card.setBackground(NativeTheme.rounded(active ? NativeTheme.navBlue(this.context)
                : (NativeTheme.isDark(this.context) ? 0x18FFFFFF : 0x0A000000), NativeTheme.dp(this.context, 12.0f)));
            TextView label = new TextView(this.context);
            label.setText(labels[i]);
            label.setTextColor(active ? -1 : NativeTheme.foreground(this.context));
            label.setTextSize(2, 12.0f);
            label.setTypeface(NativeTheme.titleTypeface());
            label.setGravity(17);
            card.addView(label);
            TextView detail = new TextView(this.context);
            detail.setText(details[i]);
            detail.setTextColor(active ? 0xD9FFFFFF : NativeTheme.tertiary(this.context));
            detail.setTextSize(2, 9.0f);
            detail.setTypeface(NativeTheme.bodyTypeface());
            detail.setGravity(17);
            LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
            detailParams.topMargin = NativeTheme.dp(this.context, 3.0f);
            card.addView(detail, detailParams);
            card.setOnClickListener(new View.OnClickListener() {
                @Override // android.view.View.OnClickListener
                public void onClick(View view) {
                    Haptics.tap(view);
                    HomeFeedLayout.setMode(TutorialView.this.context, mode);
                    if (TutorialView.this.listener != null) {
                        TutorialView.this.listener.onLayoutChanged(mode);
                    }
                    TutorialView.this.showPage();
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1.0f);
            if (i > 0) {
                params.leftMargin = NativeTheme.dp(this.context, 8.0f);
            }
            row.addView(card, params);
        }
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = NativeTheme.dp(this.context, 10.0f);
        this.content.addView(row, rowParams);
    }

    private void addCurrentLayoutRow() {
        TextView value = new TextView(this.context);
        value.setText("当前：首页布局 · " + HomeFeedLayout.title(this.context));
        value.setTextColor(NativeTheme.tertiary(this.context));
        value.setTextSize(2, 10.0f);
        value.setTypeface(NativeTheme.bodyTypeface());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = NativeTheme.dp(this.context, 8.0f);
        this.content.addView(value, params);
    }

    private void addFeatureRow(String title, String detail, boolean checked, SettingsToggle.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this.context);
        row.setOrientation(0);
        row.setGravity(16);
        row.setPadding(0, NativeTheme.dp(this.context, 10.0f), 0, NativeTheme.dp(this.context, 10.0f));
        LinearLayout text = new LinearLayout(this.context);
        text.setOrientation(1);
        TextView name = new TextView(this.context);
        name.setText(title);
        name.setTextColor(NativeTheme.foreground(this.context));
        name.setTextSize(2, 13.0f);
        name.setTypeface(NativeTheme.titleTypeface());
        text.addView(name);
        TextView desc = new TextView(this.context);
        desc.setText(detail);
        desc.setTextColor(NativeTheme.tertiary(this.context));
        desc.setTextSize(2, 10.0f);
        desc.setTypeface(NativeTheme.bodyTypeface());
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(-1, -2);
        descParams.topMargin = NativeTheme.dp(this.context, 2.0f);
        text.addView(desc, descParams);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1.0f));
        SettingsToggle toggle = new SettingsToggle(this.context);
        toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener(listener);
        row.addView(toggle, new LinearLayout.LayoutParams(NativeTheme.dp(this.context, 56.0f), NativeTheme.dp(this.context, 44.0f)));
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = NativeTheme.dp(this.context, 8.0f);
        this.content.addView(row, rowParams);
        View line = new View(this.context);
        line.setBackgroundColor(NativeTheme.hairline(this.context));
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(-1, Math.max(1, NativeTheme.dp(this.context, 0.5f)));
        lineParams.topMargin = NativeTheme.dp(this.context, 6.0f);
        this.content.addView(line, lineParams);
    }

    private void addSummaryRow(String label, String value) {
        LinearLayout row = new LinearLayout(this.context);
        row.setOrientation(0);
        row.setGravity(16);
        row.setPadding(0, NativeTheme.dp(this.context, 10.0f), 0, NativeTheme.dp(this.context, 10.0f));
        TextView name = new TextView(this.context);
        name.setText(label);
        name.setTextColor(NativeTheme.secondary(this.context));
        name.setTextSize(2, 12.0f);
        name.setTypeface(NativeTheme.bodyTypeface());
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1.0f));
        TextView valueView = new TextView(this.context);
        valueView.setText(value);
        valueView.setTextColor(NativeTheme.foreground(this.context));
        valueView.setTextSize(2, 12.0f);
        valueView.setTypeface(NativeTheme.titleTypeface());
        row.addView(valueView);
        this.content.addView(row, new LinearLayout.LayoutParams(-1, -2));
        View line = new View(this.context);
        line.setBackgroundColor(NativeTheme.hairline(this.context));
        this.content.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, NativeTheme.dp(this.context, 0.5f))));
    }

    private void finish() {
        TutorialSettings.markCompleted(this.context);
        if (this.listener != null) {
            this.listener.onClose();
        }
    }

    boolean handleBack() {
        if (this.page > 0) {
            this.page -= 1;
            showPage();
            return true;
        }
        finish();
        return true;
    }

    private int statusBar() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : NativeTheme.dp(this.context, 24.0f);
    }
}
