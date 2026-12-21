package com.bibiagent.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Shared persistent bottom drawer used by the main shell and the player overlay.
 * Collapsed it only shows the original tab/nav choices ("peek"). Swiping up opens
 * the global conversation history; tapping a conversation expands the drawer to a
 * chat with composer; swiping down anywhere on an expanded drawer closes it.
 *
 * The chat/composer view is a pure frontend over AgentChatDb: it polls the
 * current conversation increments via AgentStore.pollCurrentChat.
 */
class ChatDrawerOverlay extends FrameLayout {
    static final int MODE_HIDDEN = -1;
    static final int MODE_COLLAPSED = 0;
    static final int MODE_HISTORY = 1;
    static final int MODE_CHAT = 2;
    static final int MODE_ASK = 3;

    interface Host {
        void onDrawerModeChanged(int mode);
        default void onDrawerClosed() {}
        default String currentVideoBvid() { return ""; }
    }

    private static final int ACCENT_LIGHT = 0xFF2F5BEA;
    private static final int ACCENT_DARK = 0xFF8AA7FF;
    private static final int SOFT_LIGHT = 0xFFE8ECFF;
    private static final int SOFT_DARK = 0xFF1D2742;
    private static final int DANGER = 0xFFE5484D;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final int navInset;
    private final int touchSlop;
    private final ExecutorService pollPool = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable task) {
            Thread thread = new Thread(task, "bibiagent-drawer-poll");
            thread.setDaemon(true);
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            return thread;
        }
    });
    private final ExecutorService actionPool = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable task) {
            Thread thread = new Thread(task, "bibiagent-drawer-action");
            thread.setDaemon(true);
            return thread;
        }
    });

    private AgentEngine engine;
    private Host host;

    private final View scrim;
    private final View topShadow;
    private final DrawerSheet sheet;
    private final FrameLayout peekSlot;
    private View peekView;
    private final LinearLayout historyPanel;
    private final LinearLayout chatPanel;
    private final LinearLayout askPanel;

    // history
    private LinearLayout historyList;
    private TextView historyEmpty;
    private String historySignature = "";
    private boolean historyRefreshPosted;

    // chat
    private TextView chatTitle;
    private TextView chatBadge;
    private TextView chatSub;
    private TextView chatPending;
    private ScrollView chatScroll;
    private LinearLayout chatStack;
    private EditText chatInput;
    private TextView chatSend;
    private final Map<String, AgentModels.Step> dbSteps = new LinkedHashMap<>();
    private final List<String> dbOrder = new ArrayList<>();
    private String dbChatId = "";
    private String desiredChatId = "";
    private long dbRevision = 0L;
    private String dbMetaSig = "";
    private JSONObject dbMeta = null;
    private boolean pollInFlight;
    private boolean pollHasResult;
    private boolean killed;
    private final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            runPoll();
        }
    };
    private final Runnable historyRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            historyRefreshPosted = false;
            if (mode == MODE_HISTORY) refreshHistory(false);
        }
    };
    private final Runnable phaseRunnable = new Runnable() {
        @Override
        public void run() {
            updatePhaseUi();
            if (!killed && (mode == MODE_ASK || (mode == MODE_CHAT && isSidebarChat(dbChatId)))) {
                main.postDelayed(this, 550L);
            }
        }
    };

    // ask
    private final FrameLayout askThumb;
    private final TextView askThumbLabel;
    private final TextView askMetaTitle;
    private final TextView askMetaSub;
    private final LinearLayout askStatusCard;
    private final TextView askStatusMain;
    private final TextView askStatusSub;
    private final ProgressBar askProgress;
    private final EditText askInput;
    private final TextView askSend;
    private String askBvid = "";
    private String askTitle = "";
    private String askFramePath = "";
    private String askFrameLabel = "";
    private double askSeconds = 0;
    private boolean askSubmitting = false;
    private String pendingAskQuestion = "";
    private boolean statusUiDarkRemembered = false;

    // mode / animation
    private int mode = MODE_COLLAPSED;
    private boolean peekHidden = false;
    private boolean peekAllowedByHost = true;
    private ValueAnimator sheetAnimator;
    private float scrimAlpha = 0f;
    private int overlayHeightCache = 0;

    ChatDrawerOverlay(Context context) {
        this(context, null, null);
    }

    ChatDrawerOverlay(Context context, AgentEngine engine, Host host) {
        super(context);
        this.context = context;
        this.engine = engine;
        this.host = host;
        this.navInset = navBarHeight(context);
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClickable(false);
        setClipChildren(false);
        setClipToPadding(false);
        setBackgroundColor(0);

        this.scrim = new View(context);
        this.scrim.setBackgroundColor(0x520C121C);
        this.scrim.setClickable(true);
        this.scrim.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
            }
        });
        this.scrim.setAlpha(0f);
        this.scrim.setVisibility(GONE);
        addView(this.scrim, new FrameLayout.LayoutParams(-1, -1));

        this.sheet = new DrawerSheet(context);
        this.sheet.setOrientation(LinearLayout.VERTICAL);
        this.sheet.setPadding(0, 0, 0, navInset);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(NativeTheme.card(context));
        float radius = NativeTheme.dp(context, 24.0f);
        sheetBg.setCornerRadii(new float[]{radius, radius, radius, radius, 0f, 0f, 0f, 0f});
        sheetBg.setStroke(Math.max(1, NativeTheme.dp(context, 0.6f)), NativeTheme.hairline(context));
        this.sheet.setBackground(sheetBg);
        this.sheet.setElevation(NativeTheme.dp(context, 18.0f));
        this.sheet.setClipChildren(true);
        this.sheet.setClipToPadding(true);
        addView(this.sheet, new FrameLayout.LayoutParams(-1, NativeTheme.dp(context, 62.0f), Gravity.BOTTOM));

        FrameLayout gripWrap = new FrameLayout(context);
        View grip = new View(context);
        grip.setBackground(NativeTheme.rounded(NativeTheme.isDark(context) ? 0x40FFFFFF : 0x2E111827, NativeTheme.dp(context, 2.0f)));
        FrameLayout.LayoutParams gripLp = new FrameLayout.LayoutParams(NativeTheme.dp(context, 40.0f), NativeTheme.dp(context, 4.5f), Gravity.CENTER);
        gripWrap.addView(grip, gripLp);
        this.sheet.addView(gripWrap, new LinearLayout.LayoutParams(-1, NativeTheme.dp(context, 22.0f)));

        this.peekSlot = new FrameLayout(context);
        this.peekSlot.setClipChildren(false);
        this.sheet.addView(this.peekSlot, new LinearLayout.LayoutParams(-1, -2));

        this.historyPanel = buildHistoryPanel();
        this.historyPanel.setVisibility(GONE);
        this.sheet.addView(this.historyPanel, new LinearLayout.LayoutParams(-1, 0, 1f));

        this.chatPanel = buildChatPanel();
        this.chatPanel.setVisibility(GONE);
        this.sheet.addView(this.chatPanel, new LinearLayout.LayoutParams(-1, 0, 1f));

        // ask panel
        this.askPanel = new LinearLayout(context);
        this.askPanel.setOrientation(LinearLayout.VERTICAL);
        this.askPanel.setVisibility(GONE);
        this.askPanel.setPadding(0, 0, 0, 0);
        this.sheet.addView(this.askPanel, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout askHead = new LinearLayout(context);
        askHead.setOrientation(LinearLayout.HORIZONTAL);
        askHead.setGravity(Gravity.CENTER_VERTICAL);
        askHead.setPadding(dp(17), dp(2), dp(12), dp(8));
        TextView askTitleView = new TextView(context);
        askTitleView.setText("问画面");
        askTitleView.setTextColor(NativeTheme.foreground(context));
        askTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        askTitleView.setTypeface(NativeTheme.titleTypeface());
        askHead.addView(askTitleView, new LinearLayout.LayoutParams(0, -2, 1f));
        askHead.addView(chevronButton(new OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
            }
        }));
        this.askPanel.addView(askHead, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout attachRow = new LinearLayout(context);
        attachRow.setOrientation(LinearLayout.HORIZONTAL);
        attachRow.setGravity(Gravity.CENTER_VERTICAL);
        attachRow.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable attachBg = NativeTheme.rounded(NativeTheme.card(context), dp(15));
        attachBg.setStroke(Math.max(1, dp(0.7f)), NativeTheme.hairline(context));
        attachRow.setBackground(attachBg);
        LinearLayout.LayoutParams attachParams = new LinearLayout.LayoutParams(-1, -2);
        attachParams.leftMargin = dp(16);
        attachParams.rightMargin = dp(16);
        attachParams.topMargin = dp(2);
        this.askPanel.addView(attachRow, attachParams);

        this.askThumb = new FrameLayout(context);
        GradientDrawable thumbBg = NativeTheme.rounded(isDark() ? 0xFF24262D : 0xFFEDE8DF, dp(10));
        this.askThumb.setBackground(thumbBg);
        this.askThumb.setClipToOutline(true);
        attachRow.addView(this.askThumb, new LinearLayout.LayoutParams(dp(104), dp(48)));
        this.askThumbLabel = new TextView(context);
        this.askThumbLabel.setText("截取中…");
        this.askThumbLabel.setTextColor(NativeTheme.secondary(context));
        this.askThumbLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        this.askThumbLabel.setGravity(Gravity.CENTER);
        this.askThumb.addView(this.askThumbLabel, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout attachMeta = new LinearLayout(context);
        attachMeta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(0, -2, 1f);
        metaLp.leftMargin = dp(10);
        attachRow.addView(attachMeta, metaLp);
        this.askMetaTitle = new TextView(context);
        this.askMetaTitle.setTextColor(NativeTheme.foreground(context));
        this.askMetaTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        this.askMetaTitle.setTypeface(NativeTheme.titleTypeface());
        this.askMetaTitle.setMaxLines(1);
        this.askMetaTitle.setEllipsize(TextUtils.TruncateAt.END);
        attachMeta.addView(this.askMetaTitle, new LinearLayout.LayoutParams(-1, -2));
        this.askMetaSub = new TextView(context);
        this.askMetaSub.setTextColor(NativeTheme.secondary(context));
        this.askMetaSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        this.askMetaSub.setLineSpacing(dp(1f), 1.2f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(3);
        attachMeta.addView(this.askMetaSub, subLp);

        this.askStatusCard = new LinearLayout(context);
        this.askStatusCard.setOrientation(LinearLayout.VERTICAL);
        applyAccentCard(askStatusCard);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(-1, -2);
        statusLp.leftMargin = dp(16);
        statusLp.rightMargin = dp(16);
        statusLp.topMargin = dp(10);
        this.askPanel.addView(this.askStatusCard, statusLp);
        this.askStatusCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        this.askStatusMain = new TextView(context);
        this.askStatusMain.setTextColor(accent());
        this.askStatusMain.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        this.askStatusMain.setTypeface(NativeTheme.titleTypeface());
        this.askStatusCard.addView(this.askStatusMain, new LinearLayout.LayoutParams(-1, -2));
        this.askStatusSub = new TextView(context);
        this.askStatusSub.setTextColor(isDark() ? 0xFFAAB9E8 : 0xFF5A6CA8);
        this.askStatusSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        this.askStatusSub.setLineSpacing(dp(1f), 1.3f);
        LinearLayout.LayoutParams statusSubLp = new LinearLayout.LayoutParams(-1, -2);
        statusSubLp.topMargin = dp(3);
        this.askStatusCard.addView(this.askStatusSub, statusSubLp);
        this.askProgress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        this.askProgress.setMax(100);
        this.askProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(accent()));
        this.askProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(isDark() ? 0x33798FFF : 0x222F5BEA));
        LinearLayout.LayoutParams progLp = new LinearLayout.LayoutParams(-1, dp(4));
        progLp.topMargin = dp(8);
        this.askStatusCard.addView(this.askProgress, progLp);

        LinearLayout askChips = new LinearLayout(context);
        askChips.setOrientation(LinearLayout.HORIZONTAL);
        askChips.setPadding(dp(16), dp(11), dp(16), 0);
        String[] quickAsks = new String[]{"解释这里", "这是什么", "和视频的关系"};
        for (int i = 0; i < quickAsks.length; i += 1) {
            final String q = quickAsks[i];
            TextView chip = new TextView(context);
            chip.setText(q);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setTypeface(NativeTheme.bodyTypeface());
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(12), 0, dp(12), 0);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, dp(30));
            if (i > 0) cLp.leftMargin = dp(7);
            if (i == 0) {
                GradientDrawable bg = NativeTheme.rounded(isDark() ? SOFT_DARK : SOFT_LIGHT, dp(15));
                bg.setStroke(Math.max(1, dp(0.7f)), isDark() ? 0x558AA7FF : 0x332F5BEA);
                chip.setBackground(bg);
                chip.setTextColor(accent());
                chip.setTypeface(NativeTheme.titleTypeface());
            } else {
                GradientDrawable bg = NativeTheme.rounded(NativeTheme.card(context), dp(15));
                bg.setStroke(Math.max(1, dp(0.7f)), NativeTheme.hairline(context));
                chip.setBackground(bg);
                chip.setTextColor(NativeTheme.secondary(context));
            }
            chip.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tap(v);
                    submitAsk(q);
                }
            });
            askChips.addView(chip, cLp);
        }
        this.askPanel.addView(askChips, new LinearLayout.LayoutParams(-1, -2));

        View askSpacer = new View(context);
        this.askPanel.addView(askSpacer, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout askFoot = new LinearLayout(context);
        askFoot.setOrientation(LinearLayout.VERTICAL);
        askFoot.setPadding(dp(16), dp(8), dp(16), dp(12));
        GradientDrawable footBg = new GradientDrawable();
        footBg.setColor(NativeTheme.card(context));
        this.askPanel.addView(askFoot, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout askInputRow = new LinearLayout(context);
        askInputRow.setOrientation(LinearLayout.HORIZONTAL);
        askInputRow.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable inputBg = NativeTheme.rounded(isDark() ? 0xFF22242B : 0xFFFFFFFF, dp(21));
        inputBg.setStroke(Math.max(1, dp(0.8f)), NativeTheme.hairline(context));
        askInputRow.setBackground(inputBg);
        askInputRow.setPadding(dp(14), 0, dp(5), 0);
        this.askInput = new EditText(context);
        this.askInput.setBackgroundColor(0);
        this.askInput.setTextColor(NativeTheme.foreground(context));
        this.askInput.setHintTextColor(NativeTheme.tertiary(context));
        this.askInput.setHint("问这个画面的什么？");
        this.askInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        this.askInput.setSingleLine(true);
        this.askInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        this.askInput.setPadding(0, 0, 0, 0);
        askInputRow.addView(this.askInput, new LinearLayout.LayoutParams(0, dp(42), 1f));
        this.askSend = new TextView(context);
        this.askSend.setText("↑");
        this.askSend.setTextColor(0xFFFFFFFF);
        this.askSend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        this.askSend.setTypeface(NativeTheme.titleTypeface());
        this.askSend.setGravity(Gravity.CENTER);
        this.askSend.setBackground(NativeTheme.circle(accent()));
        this.askSend.setContentDescription("发送提问");
        this.askSend.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                String q = askInput.getText() == null ? "" : askInput.getText().toString().trim();
                submitAsk(q.isEmpty() ? "解释我圈出的画面" : q);
            }
        });
        askInputRow.addView(this.askSend, new LinearLayout.LayoutParams(dp(32), dp(32)));
        askFoot.addView(askInputRow, new LinearLayout.LayoutParams(-1, -2));
        TextView askTip = new TextView(context);
        askTip.setText("进阶分析未完成时先排队，完成后在本视频唯一对话中自动处理");
        askTip.setTextColor(NativeTheme.tertiary(context));
        askTip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.6f);
        askTip.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(-1, -2);
        tipLp.topMargin = dp(7);
        askFoot.addView(askTip, tipLp);

        this.topShadow = new View(context);
        GradientDrawable shadow = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x00000000, isDark() ? 0x40000000 : 0x240C121C});
        this.topShadow.setBackground(shadow);
        this.topShadow.setClickable(false);
        addView(this.topShadow, new FrameLayout.LayoutParams(-1, dp(14), Gravity.BOTTOM));

        updateSheetHeightInstant(peekHeight());
        updateShadowForSheet();
    }

    // ------------------------------------------------------------------ setup

    void setEngine(AgentEngine value) {
        this.engine = value;
    }

    void setHost(Host value) {
        this.host = value;
    }

    void setPeekView(View view) {
        if (this.peekView == view) return;
        if (this.peekView != null && this.peekView.getParent() == this.peekSlot) {
            this.peekSlot.removeView(this.peekView);
        }
        this.peekView = view;
        if (view != null) {
            ViewParent parent = view.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(view);
            this.peekSlot.addView(view, new FrameLayout.LayoutParams(-1, -2));
            this.peekSlot.post(new Runnable() {
                @Override
                public void run() {
                    if (mode == MODE_COLLAPSED) updateSheetHeightInstant(peekHeight());
                }
            });
        }
    }

    View getPeekAnchor() {
        return peekView != null ? peekView : sheet;
    }

    void setPeekAllowed(boolean allowed) {
        this.peekAllowedByHost = allowed;
        updatePeekVisibility();
    }

    void setPeekHidden(boolean hidden) {
        this.peekHidden = hidden;
        updatePeekVisibility();
    }

    private void updatePeekVisibility() {
        if (mode != MODE_COLLAPSED && mode != MODE_HIDDEN) return;
        boolean visible = peekAllowedByHost && !peekHidden;
        if (visible) {
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
            if (mode == MODE_HIDDEN) {
                setMode(MODE_COLLAPSED, false);
            } else {
                updateSheetHeightInstant(peekHeight());
            }
        } else if (mode == MODE_COLLAPSED) {
            setMode(MODE_HIDDEN, false);
        }
    }

    int getMode() {
        return mode;
    }

    boolean isExpanded() {
        return mode == MODE_HISTORY || mode == MODE_CHAT || mode == MODE_ASK;
    }

    boolean isCollapsedPeek() {
        return mode == MODE_COLLAPSED;
    }

    int peekHeightPx() {
        return peekHeight();
    }

    // ------------------------------------------------------------------ panels

    private LinearLayout buildHistoryPanel() {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(17), dp(2), dp(12), dp(10));
        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setText("对话历史");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        title.setTypeface(NativeTheme.titleTypeface());
        titles.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView sub = new TextView(context);
        sub.setText("一条对话 = 一个视频 · 所有 AI 行为都在该对话内");
        sub.setTextColor(NativeTheme.secondary(context));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(3);
        titles.addView(sub, subLp);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(chevronButton(new OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
            }
        }));
        panel.addView(head, new LinearLayout.LayoutParams(-1, -2));
        panel.addView(hairline(), new LinearLayout.LayoutParams(-1, 1));

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        this.historyList = new LinearLayout(context);
        this.historyList.setOrientation(LinearLayout.VERTICAL);
        this.historyList.setPadding(dp(10), dp(6), dp(10), dp(4));
        scroll.addView(this.historyList, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        this.historyEmpty = new TextView(context);
        this.historyEmpty.setText("还没有对话记录");
        this.historyEmpty.setTextColor(NativeTheme.secondary(context));
        this.historyEmpty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        this.historyEmpty.setGravity(Gravity.CENTER);
        this.historyEmpty.setPadding(0, dp(46), 0, dp(46));
        this.historyEmpty.setVisibility(GONE);

        TextView hint = new TextView(context);
        hint.setText("下滑收起 · 点击任意对话直接展开");
        hint.setTextColor(NativeTheme.tertiary(context));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(7), 0, dp(11));
        panel.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        return panel;
    }

    private LinearLayout buildChatPanel() {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(17), dp(2), dp(12), dp(9));
        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        this.chatTitle = new TextView(context);
        this.chatTitle.setText("对话");
        this.chatTitle.setTextColor(NativeTheme.foreground(context));
        this.chatTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        this.chatTitle.setTypeface(NativeTheme.titleTypeface());
        this.chatTitle.setSingleLine(true);
        this.chatTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(this.chatTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        this.chatBadge = new TextView(context);
        this.chatBadge.setText("视频唯一对话");
        this.chatBadge.setTextColor(accent());
        this.chatBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.8f);
        this.chatBadge.setTypeface(NativeTheme.titleTypeface());
        this.chatBadge.setPadding(dp(6), dp(2), dp(6), dp(2));
        GradientDrawable badgeBg = NativeTheme.rounded(isDark() ? SOFT_DARK : SOFT_LIGHT, dp(9));
        this.chatBadge.setBackground(badgeBg);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(-2, -2);
        badgeLp.leftMargin = dp(6);
        titleRow.addView(this.chatBadge, badgeLp);
        titles.addView(titleRow, new LinearLayout.LayoutParams(-1, -2));
        this.chatSub = new TextView(context);
        this.chatSub.setTextColor(NativeTheme.secondary(context));
        this.chatSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(3);
        titles.addView(this.chatSub, subLp);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(chevronButton(new OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
            }
        }));
        panel.addView(head, new LinearLayout.LayoutParams(-1, -2));
        panel.addView(hairline(), new LinearLayout.LayoutParams(-1, 1));

        this.chatScroll = new ScrollView(context);
        this.chatScroll.setVerticalScrollBarEnabled(false);
        this.chatScroll.setFillViewport(true);
        this.chatScroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        this.chatStack = new LinearLayout(context);
        this.chatStack.setOrientation(LinearLayout.VERTICAL);
        this.chatStack.setPadding(dp(16), dp(10), dp(16), dp(12));
        this.chatScroll.addView(this.chatStack, new ScrollView.LayoutParams(-1, -2));
        panel.addView(this.chatScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        this.chatPending = new TextView(context);
        this.chatPending.setText("视频进阶分析进行中 · 完成后自动回答");
        this.chatPending.setTextColor(accent());
        this.chatPending.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        this.chatPending.setGravity(Gravity.CENTER);
        this.chatPending.setPadding(dp(10), dp(6), dp(10), dp(6));
        GradientDrawable pendingBg = NativeTheme.rounded(isDark() ? 0x332F5BEA : 0x142F5BEA, dp(10));
        this.chatPending.setBackground(pendingBg);
        LinearLayout.LayoutParams pendingLp = new LinearLayout.LayoutParams(-1, -2);
        pendingLp.leftMargin = dp(16);
        pendingLp.rightMargin = dp(16);
        pendingLp.bottomMargin = dp(6);
        this.chatPending.setVisibility(GONE);
        panel.addView(this.chatPending, pendingLp);

        LinearLayout composer = new LinearLayout(context);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        composer.setPadding(dp(14), dp(8), dp(14), dp(12));
        GradientDrawable inputBg = NativeTheme.rounded(isDark() ? 0xFF22242B : 0xFFFFFFFF, dp(20));
        inputBg.setStroke(Math.max(1, dp(0.8f)), NativeTheme.hairline(context));
        LinearLayout inputWrap = new LinearLayout(context);
        inputWrap.setOrientation(LinearLayout.HORIZONTAL);
        inputWrap.setGravity(Gravity.CENTER_VERTICAL);
        inputWrap.setBackground(inputBg);
        inputWrap.setPadding(dp(12), 0, dp(5), 0);
        this.chatInput = new EditText(context);
        this.chatInput.setBackgroundColor(0);
        this.chatInput.setTextColor(NativeTheme.foreground(context));
        this.chatInput.setHintTextColor(NativeTheme.tertiary(context));
        this.chatInput.setHint("问这个视频的任何问题…");
        this.chatInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        this.chatInput.setSingleLine(true);
        this.chatInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        this.chatInput.setPadding(0, 0, 0, 0);
        inputWrap.addView(this.chatInput, new LinearLayout.LayoutParams(0, dp(40), 1f));
        this.chatSend = new TextView(context);
        this.chatSend.setText("↑");
        this.chatSend.setTextColor(0xFFFFFFFF);
        this.chatSend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        this.chatSend.setTypeface(NativeTheme.titleTypeface());
        this.chatSend.setGravity(Gravity.CENTER);
        this.chatSend.setBackground(NativeTheme.circle(accent()));
        this.chatSend.setContentDescription("发送");
        this.chatSend.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                sendChatMessage();
            }
        });
        inputWrap.addView(this.chatSend, new LinearLayout.LayoutParams(dp(36), dp(36)));
        composer.addView(inputWrap, new LinearLayout.LayoutParams(-1, -2));
        panel.addView(composer, new LinearLayout.LayoutParams(-1, -2));
        return panel;
    }

    private View chevronButton(OnClickListener click) {
        TextView button = new TextView(context);
        button.setText("⌄");
        button.setTextColor(NativeTheme.secondary(context));
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        button.setGravity(Gravity.CENTER);
        button.setBackground(NativeTheme.circle(NativeTheme.isDark(context) ? 0x14FFFFFF : 0x0D000000));
        button.setOnClickListener(click);
        ViewGroup.LayoutParams raw = button.getLayoutParams();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(28), dp(28));
        button.setLayoutParams(lp);
        return button;
    }

    private View hairline() {
        View line = new View(context);
        line.setBackgroundColor(NativeTheme.hairline(context));
        return line;
    }

    private void applyAccentCard(View view) {
        GradientDrawable bg = NativeTheme.rounded(isDark() ? 0x262F5BEA : 0xFFEEF2FF, dp(14));
        bg.setStroke(Math.max(1, dp(0.7f)), isDark() ? 0x3D8AA7FF : 0x242F5BEA);
        view.setBackground(bg);
    }

    // ------------------------------------------------------------------ modes

    void openHistory() {
        if (engine == null) engine = lazyEngine();
        if (engine == null) return;
        desiredChatId = "";
        setMode(MODE_HISTORY, true);
    }

    void openChat(String chatId) {
        if (engine == null) engine = lazyEngine();
        if (engine == null || chatId == null || chatId.isEmpty()) return;
        selectedConversation(chatId);
    }

    private AgentEngine lazyEngine() {
        return AgentEngine.sharedInstance();
    }

    void showAsk(String bvid, String title, double seconds) {
        if (engine == null) engine = lazyEngine();
        this.askBvid = bvid == null ? "" : bvid.trim();
        this.askTitle = title == null ? "" : title.trim();
        this.askSeconds = Math.max(0.0, seconds);
        this.askFramePath = "";
        this.askFrameLabel = "";
        this.askSubmitting = false;
        this.pendingAskQuestion = "";
        this.askThumb.removeAllViews();
        this.askThumb.addView(this.askThumbLabel, new FrameLayout.LayoutParams(-1, -1));
        this.askThumbLabel.setText("截取中…");
        this.askThumbLabel.setVisibility(VISIBLE);
        this.askMetaTitle.setText("正在截取圈选画面…");
        this.askMetaSub.setText("松手自动截取，作为本次提问的图片输入");
        this.askInput.setText("");
        updateAskStatus();
        setMode(MODE_ASK, true);
        main.removeCallbacks(phaseRunnable);
        main.post(phaseRunnable);
    }

    void setAskFrame(String path, String label) {
        this.askFramePath = path == null ? "" : path;
        this.askFrameLabel = label == null ? "" : label;
        this.askThumb.removeAllViews();
        if (!askFramePath.isEmpty()) {
            ImageView image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(NativeTheme.rounded(isDark() ? 0xFF24262D : 0xFFEDE8DF, dp(10)));
            image.setClipToOutline(true);
            this.askThumb.addView(image, new FrameLayout.LayoutParams(-1, -1));
            Glide.with(context).load(new File(askFramePath)).centerCrop().into(image);
            View ring = new View(context);
            GradientDrawable ringBg = new GradientDrawable();
            ringBg.setColor(0);
            ringBg.setCornerRadius(dp(10));
            ringBg.setStroke(Math.max(1, dp(1.4f)), isDark() ? 0x998AA7FF : 0x882F5BEA);
            ring.setBackground(ringBg);
            this.askThumb.addView(ring, new FrameLayout.LayoutParams(-1, -1));
            this.askMetaTitle.setText("已圈选的画面 · " + mmss(askSeconds));
            this.askMetaSub.setText("松手自动截取，作为本次提问的图片输入");
        } else {
            this.askThumb.addView(this.askThumbLabel, new FrameLayout.LayoutParams(-1, -1));
            this.askThumbLabel.setText("截取失败");
            this.askMetaTitle.setText("画面截取失败");
            this.askMetaSub.setText("可以关闭后重新双指画圈");
        }
        updateAskStatus();
        if (!pendingAskQuestion.isEmpty() && !askFramePath.isEmpty()) {
            String q = pendingAskQuestion;
            pendingAskQuestion = "";
            submitAsk(q);
        }
    }

    void markAskFrameFailed() {
        this.askFramePath = "";
        this.pendingAskQuestion = "";
        this.askThumb.removeAllViews();
        this.askThumb.addView(this.askThumbLabel, new FrameLayout.LayoutParams(-1, -1));
        this.askThumbLabel.setText("截取失败");
        this.askMetaTitle.setText("画面截取失败");
        this.askMetaSub.setText("可以关闭后重新双指画圈");
        updateAskStatus();
    }

    void closeDrawer() {
        if (mode == MODE_COLLAPSED || mode == MODE_HIDDEN) return;
        hideKeyboard();
        if (!peekAllowedByHost || peekHidden) {
            setMode(MODE_HIDDEN, true);
        } else {
            setMode(MODE_COLLAPSED, true);
        }
        if (host != null) host.onDrawerClosed();
    }

    private boolean isExpandedMode(int value) {
        return value == MODE_HISTORY || value == MODE_CHAT || value == MODE_ASK;
    }

    private int targetHeightFor(int value) {
        if (value == MODE_HISTORY) return historyHeight();
        if (value == MODE_CHAT) return chatHeight();
        if (value == MODE_ASK) return askHeight();
        if (value == MODE_COLLAPSED) return peekHeight();
        return 0;
    }

    private int sheetHeight() {
        ViewGroup.LayoutParams lp = sheet.getLayoutParams();
        if (lp != null && lp.height > 0) return lp.height;
        return sheet.getVisibility() == VISIBLE ? sheet.getHeight() : 0;
    }

    private void applyModePanels(int value) {
        peekSlot.setVisibility(value == MODE_COLLAPSED ? VISIBLE : GONE);
        historyPanel.setVisibility(value == MODE_HISTORY ? VISIBLE : GONE);
        chatPanel.setVisibility(value == MODE_CHAT ? VISIBLE : GONE);
        askPanel.setVisibility(value == MODE_ASK ? VISIBLE : GONE);
    }

    private void animateSheetY(final float fromY, final float toY, final float fromAlpha, final float toAlpha,
                               long duration, final Runnable endAction) {
        if (sheetAnimator != null) {
            sheetAnimator.cancel();
            sheetAnimator = null;
        }
        sheetAnimator = ValueAnimator.ofFloat(0f, 1f);
        sheetAnimator.setDuration(Math.max(80L, duration));
        sheetAnimator.setInterpolator(DrawerMotion.easeOut());
        sheetAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float t = ((Float) animation.getAnimatedValue()).floatValue();
                float y = fromY + (toY - fromY) * t;
                sheet.setTranslationY(y);
                float alpha = fromAlpha + (toAlpha - fromAlpha) * t;
                scrimAlpha = alpha;
                if (alpha > 0.001f && scrim.getVisibility() != VISIBLE) scrim.setVisibility(VISIBLE);
                scrim.setAlpha(alpha);
                updateShadowForSheet();
            }
        });
        sheetAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (sheetAnimator == animation) sheetAnimator = null;
                if (!cancelled && endAction != null) endAction.run();
            }
        });
        sheetAnimator.start();
    }

    void setMode(int nextMode, boolean animate) {
        if (killed) return;
        if (nextMode == MODE_COLLAPSED && (!peekAllowedByHost || peekHidden)) nextMode = MODE_HIDDEN;
        int previous = mode;
        mode = nextMode;
        boolean expanded = isExpandedMode(nextMode);
        if (expanded) {
            ViewParent p = getParent();
            if (p instanceof ViewGroup) ((ViewGroup) p).bringChildToFront(this);
        }
        int target = targetHeightFor(nextMode);
        int oldHeight = sheetHeight();
        if (sheetAnimator != null) {
            sheetAnimator.cancel();
            sheetAnimator = null;
        }
        boolean animateNow = animate && previous != nextMode && (oldHeight != target || previous == MODE_COLLAPSED || nextMode == MODE_COLLAPSED || nextMode == MODE_HIDDEN);
        if (!animateNow) {
            applyModePanels(nextMode);
            applySheetHeight(target);
            sheet.setTranslationY(0f);
            sheet.setVisibility(target <= 0 ? GONE : VISIBLE);
            scrimAlpha = expanded ? 1f : 0f;
            scrim.setAlpha(scrimAlpha);
            scrim.setVisibility(expanded ? VISIBLE : GONE);
            updateShadowForSheet();
        } else if (nextMode == MODE_COLLAPSED || nextMode == MODE_HIDDEN) {
            // Slide the current expanded sheet down, then settle on the peek/hidden state.
            final int slideHeight = Math.max(oldHeight, target);
            applySheetHeight(slideHeight);
            sheet.setVisibility(VISIBLE);
            float startY = Math.max(0f, sheet.getTranslationY());
            scrim.setVisibility(VISIBLE);
            scrim.setAlpha(Math.max(scrimAlpha, 0.35f));
            float closeFraction = (slideHeight - startY) / Math.max(1f, slideHeight);
            animateSheetY(startY, slideHeight, scrimAlpha, 0f,
                DrawerMotion.durationFor(false, closeFraction), new Runnable() {
                @Override
                public void run() {
                    applyModePanels(mode);
                    int finalHeight = targetHeightFor(mode);
                    applySheetHeight(finalHeight);
                    sheet.setTranslationY(0f);
                    sheet.setVisibility(finalHeight <= 0 ? GONE : VISIBLE);
                    scrimAlpha = 0f;
                    scrim.setAlpha(0f);
                    scrim.setVisibility(GONE);
                    updateShadowForSheet();
                }
            });
        } else {
            // Opening or switching expanded modes: lay out the new panel at its full height,
            // start it translated below so the sheet slides up cleanly from the previous height.
            applyModePanels(nextMode);
            applySheetHeight(target);
            sheet.setVisibility(VISIBLE);
            float delta = Math.max(0f, target - oldHeight);
            float startY = (previous == MODE_COLLAPSED || previous == MODE_HIDDEN) ? delta : Math.max(delta, Math.max(0f, sheet.getTranslationY()));
            sheet.setTranslationY(startY);
            scrim.setVisibility(VISIBLE);
            scrim.setAlpha(scrimAlpha);
            updateShadowForSheet();
            float openFraction = (startY - 0f) / Math.max(1f, target);
            animateSheetY(startY, 0f, scrimAlpha, 1f,
                DrawerMotion.durationFor(true, openFraction), new Runnable() {
                @Override
                public void run() {
                    scrimAlpha = 1f;
                    scrim.setAlpha(1f);
                    scrim.setVisibility(VISIBLE);
                    sheet.setTranslationY(0f);
                    updateShadowForSheet();
                }
            });
        }
        if (nextMode == MODE_HISTORY) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (mode == MODE_HISTORY) refreshHistory(true);
                }
            });
        }
        if (nextMode == MODE_CHAT) {
            main.removeCallbacks(pollRunnable);
            schedulePoll(0L);
        } else {
            main.removeCallbacks(pollRunnable);
        }
        if (nextMode == MODE_ASK || nextMode == MODE_CHAT) {
            main.removeCallbacks(phaseRunnable);
            main.post(phaseRunnable);
        } else {
            main.removeCallbacks(phaseRunnable);
        }
        if (host != null) host.onDrawerModeChanged(nextMode);
    }

    private void updateSheetHeightInstant(int target) {
        if (mode == MODE_COLLAPSED || mode == MODE_HIDDEN) applySheetHeight(target <= 0 && mode == MODE_HIDDEN ? 0 : target);
        if (target <= 0) sheet.setVisibility(GONE);
    }

    private void applySheetHeight(int height) {
        ViewGroup.LayoutParams lp = sheet.getLayoutParams();
        int bounded = Math.max(0, Math.min(rootHeight(), height));
        if (lp.height != bounded) {
            lp.height = bounded;
            sheet.setLayoutParams(lp);
        }
        updateShadowForSheet();
    }

    private void updateShadowForSheet() {
        int h = sheetHeight();
        float translation = sheet.getTranslationY();
        boolean visible = sheet.getVisibility() == VISIBLE && h > 0 && translation < h - 1f;
        topShadow.setVisibility(visible ? VISIBLE : GONE);
        if (visible) {
            topShadow.setTranslationY(translation - h);
            float reveal = Math.max(0f, Math.min(1f, 1f - Math.abs(translation) / Math.max(1f, h)));
            topShadow.setAlpha((mode == MODE_COLLAPSED ? 0.75f : 1f) * Math.max(0.2f, reveal));
        }
    }

    private int rootHeight() {
        if (getHeight() > 0) return getHeight();
        if (overlayHeightCache > 0) return overlayHeightCache;
        return context.getResources().getDisplayMetrics().heightPixels;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (h > 0) {
            overlayHeightCache = h;
            if (mode == MODE_COLLAPSED || mode == MODE_HIDDEN) {
                applySheetHeight(mode == MODE_HIDDEN ? 0 : peekHeight());
            } else if (mode == MODE_HISTORY) applySheetHeight(historyHeight());
            else if (mode == MODE_CHAT) applySheetHeight(chatHeight());
            else if (mode == MODE_ASK) applySheetHeight(askHeight());
        }
    }

    private int peekHeight() {
        int h = NativeTheme.dp(context, 22.0f) + navInset;
        if (peekView != null) {
            peekView.measure(MeasureSpec.makeMeasureSpec(Math.max(1, getWidth() > 0 ? getWidth() : context.getResources().getDisplayMetrics().widthPixels), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int measured = peekView.getMeasuredHeight();
            if (measured <= 0 && peekView.getLayoutParams() != null && peekView.getLayoutParams().height > 0) {
                measured = peekView.getLayoutParams().height;
            }
            if (measured <= 0) measured = NativeTheme.dp(context, 68.0f);
            h += measured;
        } else {
            h += NativeTheme.dp(context, 68.0f);
        }
        return h;
    }

    private int historyHeight() {
        return Math.min(Math.round(rootHeight() * 0.46f), rootHeight() - dp(140));
    }

    private int chatHeight() {
        return Math.round(rootHeight() * 0.88f);
    }

    private int askHeight() {
        return Math.round(rootHeight() * 0.68f);
    }

    private int dp(float value) {
        return NativeTheme.dp(context, value);
    }

    private boolean isDark() {
        return NativeTheme.isDark(context);
    }

    private int accent() {
        return isDark() ? ACCENT_DARK : ACCENT_LIGHT;
    }

    private static int navBarHeight(Context context) {
        int id = context.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id) : 0;
    }

    private String mmss(double seconds) {
        long total = Math.max(0L, Math.round(seconds));
        return String.format(Locale.US, "%02d:%02d", total / 60, total % 60);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            View focus = findFocus();
            if (imm != null && focus != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ history

    private void scheduleHistoryRefresh() {
        if (historyRefreshPosted || mode != MODE_HISTORY) return;
        historyRefreshPosted = true;
        main.postDelayed(historyRefreshRunnable, 650L);
    }

    private void refreshHistory(boolean force) {
        if (engine == null) engine = lazyEngine();
        if (engine == null || historyList == null) return;
        List<AgentModels.Chat> chats = engine.listChats();
        StringBuilder sig = new StringBuilder();
        for (AgentModels.Chat chat : chats) {
            if (chat == null) continue;
            sig.append(chat.id).append('|').append(chat.updatedAt).append('|').append(chat.title).append('|')
                .append(chat.openedTitle).append('|').append(chat.state).append(';');
        }
        String nextSig = sig.toString();
        if (!force && nextSig.equals(historySignature)) {
            scheduleHistoryRefresh();
            return;
        }
        historySignature = nextSig;
        historyList.removeAllViews();
        if (chats.isEmpty()) {
            historyEmpty.setVisibility(VISIBLE);
            historyList.addView(historyEmpty, new LinearLayout.LayoutParams(-1, -2));
            scheduleHistoryRefresh();
            return;
        }
        historyEmpty.setVisibility(GONE);
        String currentVideo = host == null ? "" : host.currentVideoBvid();
        String activeDb = dbChatId == null ? "" : dbChatId;
        for (final AgentModels.Chat chat : chats) {
            if (chat == null || chat.id == null || chat.id.isEmpty()) continue;
            historyList.addView(buildHistoryRow(chat, currentVideo, activeDb));
        }
        scheduleHistoryRefresh();
    }

    private View buildHistoryRow(final AgentModels.Chat chat, String currentVideo, String activeDb) {
        boolean isCurrentVideo = !currentVideo.isEmpty()
            && (currentVideo.equals(chat.openedBvid) || SidebarAiService.chatIdFor(currentVideo).equals(chat.id));
        boolean active = isCurrentVideo || chat.id.equals(activeDb);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable bg = NativeTheme.rounded(active
            ? (isDark() ? 0x334C9BFF : 0xFFEEF2FF)
            : 0, dp(15));
        if (active && !isDark()) bg.setStroke(Math.max(1, dp(0.7f)), 0x292F5BEA);
        row.setBackground(bg);
        row.setClickable(true);
        row.setFocusable(true);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.bottomMargin = dp(2);
        row.setLayoutParams(rowLp);
        row.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tap(v);
                selectedConversation(chat.id);
            }
        });

        FrameLayout thumb = new FrameLayout(context);
        GradientDrawable thumbBg = NativeTheme.rounded(isDark() ? 0xFF272A31 : 0xFFF1ECE2, dp(10));
        thumb.setBackground(thumbBg);
        TextView play = new TextView(context);
        play.setText("▶");
        play.setTextColor(accent());
        play.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        play.setGravity(Gravity.CENTER);
        thumb.addView(play, new FrameLayout.LayoutParams(-1, -1));
        row.addView(thumb, new LinearLayout.LayoutParams(dp(62), dp(42)));

        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(0, -2, 1f);
        bodyLp.leftMargin = dp(10);
        row.addView(body, bodyLp);

        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(context);
        title.setText(conversationTitle(chat));
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        title.setTypeface(NativeTheme.titleTypeface());
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        if (isCurrentVideo) {
            TextView badge = new TextView(context);
            badge.setText("当前视频");
            badge.setTextColor(accent());
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f);
            badge.setTypeface(NativeTheme.titleTypeface());
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            badge.setBackground(NativeTheme.rounded(isDark() ? SOFT_DARK : 0xFFE1E8FF, dp(9)));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
            bLp.leftMargin = dp(6);
            titleRow.addView(badge, bLp);
        }
        body.addView(titleRow, new LinearLayout.LayoutParams(-1, -2));

        TextView preview = new TextView(context);
        preview.setText(chatPreview(chat));
        preview.setTextColor(NativeTheme.secondary(context));
        preview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        preview.setSingleLine(true);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, -2);
        pLp.topMargin = dp(3);
        body.addView(preview, pLp);

        TextView meta = new TextView(context);
        String time = relativeTime(chat.updatedAt);
        JSONObject bundle = chat.sidebarBundle;
        String phase = bundle == null ? "" : bundle.optString("phase", "");
        String extra = "";
        if (chat.id.startsWith("sidebar-")) {
            if ("ready".equals(phase) || phase.isEmpty()) extra = " · 视频上下文已就绪";
            else extra = " · 分析进行中";
        }
        meta.setText(time + extra);
        meta.setTextColor(NativeTheme.tertiary(context));
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(-1, -2);
        mLp.topMargin = dp(3);
        body.addView(meta, mLp);
        return row;
    }

    private String conversationTitle(AgentModels.Chat chat) {
        if (chat == null) return "新对话";
        String title = chat.openedTitle == null ? "" : chat.openedTitle.trim();
        if (title.isEmpty() && chat.title != null) {
            title = chat.title.trim();
            if (title.startsWith("生成-")) title = title.substring(3);
        }
        if (title.isEmpty() && chat.openedBvid != null && !chat.openedBvid.trim().isEmpty()) {
            title = "视频 " + chat.openedBvid.trim();
        }
        if (title.isEmpty()) title = "新对话";
        return title;
    }

    private String chatPreview(AgentModels.Chat chat) {
        if (chat == null || chat.steps == null) return "开始新的对话";
        for (int i = chat.steps.size() - 1; i >= 0; i -= 1) {
            AgentModels.Step step = chat.steps.get(i);
            if (step == null) continue;
            if ("user".equals(step.kind) && step.id != null && !step.id.startsWith("side-prompt")) {
                String text = !isEmpty(step.thinking) ? step.thinking : step.detail;
                if (!isEmpty(text)) return AgentModels.clip(AgentModels.collapseWs(text), 60);
            }
            if ("assistant".equals(step.kind) && step.id != null && (step.id.startsWith("side-reply-") || "side-overview".equals(step.id))) {
                String text = !isEmpty(step.thinking) ? step.thinking : step.detail;
                if (!isEmpty(text)) return "AI · " + AgentModels.clip(AgentModels.collapseWs(text), 54);
            }
        }
        return !isEmpty(chat.note) ? AgentModels.clip(AgentModels.collapseWs(chat.note), 60) : "开始新的对话";
    }

    private String relativeTime(long tsSec) {
        if (tsSec <= 0) return "";
        long now = System.currentTimeMillis() / 1000L;
        long delta = Math.max(0L, now - tsSec);
        if (delta < 60) return "刚刚";
        if (delta < 3600) return (delta / 60) + " 分钟前";
        if (delta < 86400) return (delta / 3600) + " 小时前";
        if (delta < 172800) return "昨天";
        if (delta < 2592000) return (delta / 86400) + " 天前";
        return (tsSec * 1000L > 0) ? new java.text.SimpleDateFormat("M月d日", Locale.CHINA).format(new java.util.Date(tsSec * 1000L)) : "";
    }

    private void selectedConversation(String chatId) {
        if (engine == null) engine = lazyEngine();
        if (engine == null) return;
        if (engine.isBusy()) {
            Toast.makeText(context, "AI 正在回复，等它说完", Toast.LENGTH_SHORT).show();
            return;
        }
        engine.selectChat(chatId);
        desiredChatId = chatId;
        dbChatId = "";
        dbRevision = 0L;
        dbOrder.clear();
        dbSteps.clear();
        dbMeta = null;
        dbMetaSig = "";
        pollHasResult = false;
        setMode(MODE_CHAT, true);
    }

    // ------------------------------------------------------------------ chat polling

    private boolean isSidebarChat(String chatId) {
        return chatId != null && chatId.startsWith("sidebar-");
    }

    private String sidebarBvid(String chatId, JSONObject meta) {
        if (meta != null) {
            String b = meta.optString("opened_bvid", "");
            if (!b.isEmpty()) return b;
        }
        return SidebarAiService.bvidFromChatId(chatId);
    }

    private void schedulePoll(long delay) {
        if (killed || mode != MODE_CHAT) return;
        main.removeCallbacks(pollRunnable);
        if (delay <= 0L) main.post(pollRunnable);
        else main.postDelayed(pollRunnable, delay);
    }

    private void runPoll() {
        if (killed || mode != MODE_CHAT || pollInFlight) return;
        if (engine == null) engine = lazyEngine();
        final AgentStore store = engine == null ? null : engine.storeRef();
        if (store == null) return;
        pollInFlight = true;
        final String known = dbChatId;
        final long since = dbRevision;
        try {
            pollPool.execute(new Runnable() {
                @Override
                public void run() {
                    JSONObject result = null;
                    try {
                        result = store.pollCurrentChat(known, since);
                    } catch (Throwable ignored) {
                    }
                    final JSONObject res = result;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            pollInFlight = false;
                            if (killed || mode != MODE_CHAT) return;
                            applyPoll(res);
                        }
                    });
                }
            });
        } catch (Throwable ignored) {
            pollInFlight = false;
        }
    }

    private void applyPoll(JSONObject res) {
        if (res == null) {
            schedulePoll(350L);
            return;
        }
        String current = res.optString("current", "");
        String chatId = res.optString("chat_id", "");
        if (!desiredChatId.isEmpty() && !desiredChatId.equals(current) && !desiredChatId.equals(chatId)) {
            schedulePoll(120L);
            return;
        }
        boolean changed = false;
        if (current.isEmpty() || chatId.isEmpty()) {
            if (!dbChatId.isEmpty()) {
                dbChatId = "";
                dbRevision = 0L;
                dbOrder.clear();
                dbSteps.clear();
                dbMeta = null;
                changed = true;
            }
            pollHasResult = true;
            schedulePoll(250L);
            if (changed) renderChat();
            return;
        }
        boolean serverReset = res.optBoolean("reset", false);
        if (!chatId.equals(dbChatId)) {
            dbChatId = chatId;
            dbRevision = 0L;
            dbOrder.clear();
            dbSteps.clear();
            dbMetaSig = "";
            serverReset = true;
            changed = true;
        }
        if (serverReset) {
            dbOrder.clear();
            dbSteps.clear();
            changed = true;
        }
        JSONArray deleted = res.optJSONArray("deleted");
        if (deleted != null) {
            for (int i = 0; i < deleted.length(); i += 1) {
                String id = deleted.optString(i, "");
                if (!id.isEmpty() && dbSteps.remove(id) != null) changed = true;
            }
        }
        JSONArray upserts = res.optJSONArray("upserts");
        if (upserts != null) {
            for (int i = 0; i < upserts.length(); i += 1) {
                JSONObject obj = upserts.optJSONObject(i);
                if (obj == null) continue;
                try {
                    AgentModels.Step step = AgentModels.Step.fromJson(obj);
                    if (step != null && step.id != null && !step.id.isEmpty()) {
                        dbSteps.put(step.id, step);
                        changed = true;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        JSONArray orderArr = res.optJSONArray("order");
        if (orderArr != null) {
            List<String> nextOrder = new ArrayList<>(orderArr.length());
            for (int i = 0; i < orderArr.length(); i += 1) {
                String id = orderArr.optString(i, "");
                if (id != null && !id.isEmpty()) nextOrder.add(id);
            }
            if (!nextOrder.equals(dbOrder)) {
                dbOrder.clear();
                dbOrder.addAll(nextOrder);
                changed = true;
            }
        }
        JSONObject meta = res.optJSONObject("meta");
        String metaSig = meta == null ? "" : meta.toString();
        if (!metaSig.equals(dbMetaSig)) {
            dbMetaSig = metaSig;
            dbMeta = meta;
            changed = true;
        }
        long rev = res.optLong("revision", 0L);
        if (rev != dbRevision) dbRevision = rev;
        if (changed || !pollHasResult) {
            pollHasResult = true;
            renderChat();
        }
        updatePhaseUi();
        long delay = changed || (meta != null && meta.optInt("busy", 0) != 0) ? 160L : 320L;
        schedulePoll(delay);
    }

    private void renderChat() {
        if (chatStack == null) return;
        if (chatScroll == null) return;
        boolean wasAtBottom = true;
        // rebuild conversation cards
        chatStack.removeAllViews();
        JSONObject meta = dbMeta;
        String title = meta == null ? "" : meta.optString("opened_title", "");
        if (title == null || title.trim().isEmpty()) {
            title = meta == null ? "" : meta.optString("title", "");
            if (title.startsWith("生成-")) title = title.substring(3);
        }
        chatTitle.setText(title.isEmpty() ? "对话" : title);
        boolean sidebar = isSidebarChat(dbChatId);
        chatBadge.setVisibility(sidebar ? VISIBLE : GONE);

        boolean first = true;
        String lastVisibleKind = "";
        for (int i = 0; i < dbOrder.size(); i += 1) {
            AgentModels.Step step = dbSteps.get(dbOrder.get(i));
            if (step == null) continue;
            if (!isVisibleStep(step, sidebar)) continue;
            if (first) {
                TextView day = new TextView(context);
                day.setText("今天");
                day.setGravity(Gravity.CENTER);
                day.setTextColor(NativeTheme.tertiary(context));
                day.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
                dLp.topMargin = dp(4);
                dLp.bottomMargin = dp(10);
                chatStack.addView(day, dLp);
                first = false;
            }
            if ("user".equals(step.kind)) {
                chatStack.addView(buildUserMessage(step), new LinearLayout.LayoutParams(-1, -2));
                lastVisibleKind = "user";
            } else {
                chatStack.addView(buildAssistantMessage(step), new LinearLayout.LayoutParams(-1, -2));
                lastVisibleKind = "assistant";
            }
        }
        if (first) {
            TextView placeholder = new TextView(context);
            placeholder.setText(sidebar ? "正在准备这条视频的对话…" : "开始新的对话");
            placeholder.setTextColor(NativeTheme.secondary(context));
            placeholder.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            placeholder.setGravity(Gravity.CENTER);
            placeholder.setPadding(0, dp(40), 0, dp(40));
            chatStack.addView(placeholder, new LinearLayout.LayoutParams(-1, -2));
        }
        updateChatHeader();
        chatPending.setVisibility(sidebar && !isVideoAnalysisReady(sidebarBvid(dbChatId, meta)) ? VISIBLE : GONE);
        chatPending.setText(isVideoAnalysisReady(sidebarBvid(dbChatId, meta))
            ? "" : "视频进阶分析进行中 · 完成后自动回答");
        chatScroll.post(new Runnable() {
            @Override
            public void run() {
                chatScroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private boolean isVisibleStep(AgentModels.Step step, boolean sidebar) {
        if (step == null || step.kind == null) return false;
        if ("user".equals(step.kind)) {
            if (step.id != null && step.id.startsWith("side-prompt")) return false;
            return !isEmpty(step.thinking) || !isEmpty(step.detail) || (step.images != null && !step.images.isEmpty());
        }
        if ("assistant".equals(step.kind)) {
            String id = step.id == null ? "" : step.id;
            if (id.startsWith("side-prompt") || id.startsWith("side-follow-")) return false;
            if (sidebar) {
                if (!"side-overview".equals(id) && !id.startsWith("side-reply-")) return false;
            }
            String text = !isEmpty(step.thinking) ? step.thinking : step.detail;
            return !isEmpty(text);
        }
        return "error".equals(step.kind) && !isEmpty(step.thinking);
    }

    private View buildUserMessage(AgentModels.Step step) {
        LinearLayout wrap = new LinearLayout(context);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.END);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(-1, -2);
        wrapLp.bottomMargin = dp(11);
        wrap.setLayoutParams(wrapLp);

        if (step.images != null && !step.images.isEmpty()) {
            for (AgentModels.ImageRef ref : step.images) {
                File file = null;
                if (engine != null && engine.storeRef() != null) file = engine.storeRef().imageFile(dbChatId, ref);
                if (file == null || !file.exists()) continue;
                ImageView image = new ImageView(context);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                GradientDrawable bg = NativeTheme.rounded(isDark() ? 0xFF24262D : 0xFFEDE8DF, dp(11));
                bg.setStroke(Math.max(1, dp(1.2f)), isDark() ? 0x998AA7FF : 0x882F5BEA);
                image.setBackground(bg);
                image.setClipToOutline(true);
                Glide.with(context).load(file).centerCrop().into(image);
                LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(dp(156), dp(56));
                imgLp.bottomMargin = dp(6);
                wrap.addView(image, imgLp);
            }
        }
        TextView bubble = new TextView(context);
        bubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f);
        bubble.setLineSpacing(dp(2f), 1.35f);
        bubble.setTextColor(isDark() ? 0xFFDDE5FF : 0xFF1A2440);
        GradientDrawable bg = new GradientDrawable();
        int fill = isDark() ? 0xFF263254 : 0xFFE8ECFF;
        bg.setColor(fill);
        float r = dp(16);
        bg.setCornerRadii(new float[]{r, r, r, r, dp(4), dp(4), r, r});
        bubble.setBackground(bg);
        bubble.setPadding(dp(12), dp(9), dp(12), dp(9));
        String text = !isEmpty(step.thinking) ? step.thinking : step.detail;
        bubble.setText(formatInline(text));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
        bLp.gravity = Gravity.END;
        wrap.addView(bubble, bLp);
        return wrap;
    }

    private View buildAssistantMessage(AgentModels.Step step) {
        LinearLayout wrap = new LinearLayout(context);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(-1, -2);
        wrapLp.bottomMargin = dp(12);
        wrap.setLayoutParams(wrapLp);

        LinearLayout labelRow = new LinearLayout(context);
        labelRow.setOrientation(LinearLayout.HORIZONTAL);
        labelRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = new TextView(context);
        String id = step.id == null ? "" : step.id;
        String labelText = "✦ AI 陪看";
        if (id.startsWith("side-reply-")) {
            // follow-up answer with an image question can be labeled as a frame answer
            boolean hasImage = false;
            for (int i = 0; i < dbOrder.size(); i += 1) {
                AgentModels.Step s = dbSteps.get(dbOrder.get(i));
                if (s != null && "user".equals(s.kind) && s.images != null && !s.images.isEmpty()) {
                    hasImage = true;
                }
            }
            if (hasImage) labelText = "✦ 画面解读";
        }
        label.setText(labelText);
        label.setTextColor(accent());
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        label.setTypeface(NativeTheme.titleTypeface());
        labelRow.addView(label, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-1, -2);
        labelLp.bottomMargin = dp(5);
        wrap.addView(labelRow, labelLp);

        TextView card = new TextView(context);
        GradientDrawable cardBg = NativeTheme.rounded(NativeTheme.card(context), dp(16));
        cardBg.setStroke(Math.max(1, dp(0.7f)), NativeTheme.hairline(context));
        card.setBackground(cardBg);
        card.setPadding(dp(12), dp(11), dp(12), dp(11));
        card.setTextColor(isDark() ? 0xFFC8CEDB : 0xFF4B5563);
        card.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        card.setLineSpacing(dp(2.2f), 1.25f);
        String text = !isEmpty(step.thinking) ? step.thinking : step.detail;
        card.setText(formatMarkdown(text));
        wrap.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return wrap;
    }

    private void updateChatHeader() {
        if (dbMeta == null) {
            chatSub.setText("");
            return;
        }
        boolean sidebar = isSidebarChat(dbChatId);
        if (sidebar) {
            String bvid = sidebarBvid(dbChatId, dbMeta);
            boolean ready = isVideoAnalysisReady(bvid);
            chatSub.setText(ready ? "● 视频唯一对话 · 视频上下文已就绪" : "● 视频唯一对话 · 进阶分析进行中，完成后自动回答");
            chatSub.setTextColor(ready ? accent() : NativeTheme.secondary(context));
        } else {
            chatSub.setText("对话历史 · 继续追问");
            chatSub.setTextColor(NativeTheme.secondary(context));
        }
    }

    private void updatePhaseUi() {
        updateChatHeader();
        if (mode == MODE_CHAT) {
            boolean sidebar = isSidebarChat(dbChatId);
            boolean ready = !sidebar || isVideoAnalysisReady(sidebarBvid(dbChatId, dbMeta));
            chatPending.setVisibility(sidebar && !ready ? VISIBLE : GONE);
        }
        if (mode == MODE_ASK) updateAskStatus();
    }

    private boolean isVideoAnalysisReady(String bvid) {
        if (bvid == null || bvid.isEmpty() || engine == null || engine.sidebar() == null) return true;
        String phase = engine.sidebar().phaseOf(bvid);
        return "ready".equals(phase) && !engine.sidebar().isLoopActive(bvid);
    }

    private void sendChatMessage() {
        if (engine == null) engine = lazyEngine();
        if (engine == null) return;
        String text = chatInput.getText() == null ? "" : chatInput.getText().toString().trim();
        if (text.isEmpty()) return;
        chatInput.setText("");
        hideKeyboard();
        try {
            engine.send(text);
        } catch (Throwable error) {
            Toast.makeText(context, AgentEngine.messageOf(error), Toast.LENGTH_SHORT).show();
        }
        schedulePoll(0L);
    }

    // ------------------------------------------------------------------ ask flow

    private void updateAskStatus() {
        if (askStatusMain == null) return;
        String phase = engine == null || engine.sidebar() == null ? "missing" : engine.sidebar().phaseOf(askBvid);
        boolean loopActive = engine != null && engine.sidebar() != null && engine.sidebar().isLoopActive(askBvid);
        boolean ready = "ready".equals(phase) && !loopActive;
        if (askFramePath.isEmpty()) {
            askStatusMain.setText("正在截取圈选画面…");
            askStatusSub.setText("马上把圈住的这一帧作为图片输入，不用重新画。");
            askProgress.setProgress(18);
        } else if (ready) {
            askStatusMain.setText("视频分析已完成 · 可以直接提问");
            askStatusSub.setText("已带上这个视频的完整上下文；发送后回答会直接进入本视频唯一对话。");
            askProgress.setProgress(100);
        } else if ("enriching".equals(phase)) {
            askStatusMain.setText("视频进阶分析进行中 · 2 / 3");
            askStatusSub.setText("完成后自动发送这条提问并带视频上下文回答，不用重新画圈。");
            askProgress.setProgress(66);
        } else if ("draft".equals(phase)) {
            askStatusMain.setText("视频进阶分析进行中 · 1 / 3");
            askStatusSub.setText("完成后自动发送这条提问并带视频上下文回答，不用重新画圈。");
            askProgress.setProgress(36);
        } else {
            askStatusMain.setText("正在准备当前视频的上下文…");
            askStatusSub.setText("分析完成后会在本视频唯一对话中自动处理这条提问。");
            askProgress.setProgress(10);
        }
        boolean waiting = !ready;
        askStatusMain.setTextColor(waiting ? accent() : (isDark() ? 0xFF7ED6A8 : 0xFF1F7A58));
    }

    private void submitAsk(String rawQuestion) {
        if (askSubmitting) return;
        if (engine == null) engine = lazyEngine();
        if (engine == null) return;
        String question = rawQuestion == null ? "" : rawQuestion.trim();
        if (question.isEmpty()) question = "解释我圈出的画面";
        if (askFramePath.isEmpty()) {
            pendingAskQuestion = question;
            askStatusSub.setText("画面截取完成后会自动提交这条提问。");
            return;
        }
        final String bvid = askBvid;
        final String text = question;
        final String path = askFramePath;
        final String label = askFrameLabel;
        final double seconds = askSeconds;
        askSubmitting = true;
        askSend.setAlpha(0.5f);
        hideKeyboard();
        actionPool.execute(new Runnable() {
            @Override
            public void run() {
                String failure = "";
                try {
                    engine.sidebar().sayFrame(bvid, text, path, label, seconds);
                } catch (Throwable t) {
                    failure = AgentEngine.messageOf(t);
                }
                final String error = failure;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        askSubmitting = false;
                        askSend.setAlpha(1f);
                        if (!error.isEmpty()) {
                            Toast.makeText(context, error, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        String chatId = SidebarAiService.chatIdFor(bvid);
                        desiredChatId = chatId;
                        dbChatId = "";
                        dbRevision = 0L;
                        dbOrder.clear();
                        dbSteps.clear();
                        dbMeta = null;
                        dbMetaSig = "";
                        pollHasResult = false;
                        engine.focusSidebarChat(chatId);
                        setMode(MODE_CHAT, true);
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------ text helpers

    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private CharSequence formatInline(String raw) {
        String text = raw == null ? "" : raw;
        SpannableStringBuilder out = new SpannableStringBuilder();
        int i = 0;
        while (i < text.length()) {
            int b = text.indexOf("**", i);
            int c = text.indexOf('`', i);
            int next;
            boolean bold = false;
            boolean code = false;
            if (b >= 0 && (c < 0 || b < c)) {
                next = b;
                bold = true;
            } else if (c >= 0) {
                next = c;
                code = true;
            } else {
                out.append(text.substring(i));
                break;
            }
            if (next > i) out.append(text.substring(i, next));
            int close = text.indexOf(bold ? "**" : "`", next + (bold ? 2 : 1));
            if (close < 0) {
                out.append(text.substring(next));
                break;
            }
            int start = out.length();
            out.append(text, next + (bold ? 2 : 1), close);
            if (bold) out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (code) out.setSpan(new TypefaceSpan("monospace"), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            i = close + (bold ? 2 : 1);
        }
        return out;
    }

    private CharSequence formatMarkdown(String raw) {
        String text = raw == null ? "" : raw.replace("\r\n", "\n");
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] lines = text.split("\n", -1);
        boolean first = true;
        for (String rawLine : lines) {
            String line = rawLine;
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) {
                continue;
            }
            boolean heading = false;
            while (trimmed.startsWith("#")) {
                trimmed = trimmed.substring(1).trim();
                heading = true;
            }
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                trimmed = "• " + trimmed.substring(2);
            }
            if (!first) out.append('\n');
            first = false;
            int start = out.length();
            CharSequence styled = formatInline(trimmed);
            out.append(styled);
            if (heading) {
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(isDark() ? 0xFFF2F4F8 : 0xFF14161A), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        killed = true;
        main.removeCallbacks(pollRunnable);
        main.removeCallbacks(historyRefreshRunnable);
        main.removeCallbacks(phaseRunnable);
        if (sheetAnimator != null) sheetAnimator.cancel();
        pollPool.shutdownNow();
        actionPool.shutdownNow();
    }

    // ------------------------------------------------------------------ gesture sheet

    private final class DrawerSheet extends LinearLayout {
        private float downX;
        private float downY;
        private long downAt;
        private boolean dragging;
        private float dragDy;

        DrawerSheet(Context ctx) {
            super(ctx);
            setClickable(true);
            setFocusable(false);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getRawX();
                downY = ev.getRawY();
                downAt = SystemClock.uptimeMillis();
                dragging = false;
                dragDy = 0f;
                return false;
            }
            if (action == MotionEvent.ACTION_MOVE && !dragging && mode != MODE_HIDDEN) {
                float dy = ev.getRawY() - downY;
                float dx = ev.getRawX() - downX;
                if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                    if (mode == MODE_COLLAPSED && dy < 0f) {
                        startDrag();
                        return true;
                    }
                    if (mode != MODE_COLLAPSED && dy > 0f) {
                        startDrag();
                        return true;
                    }
                }
            }
            return false;
        }

        private void startDrag() {
            dragging = true;
            dragDy = 0f;
            if (sheetAnimator != null) {
                sheetAnimator.cancel();
                sheetAnimator = null;
            }
            hideKeyboard();
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getRawX();
                downY = ev.getRawY();
                downAt = SystemClock.uptimeMillis();
                dragging = false;
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                float dy = ev.getRawY() - downY;
                if (!dragging) {
                    if (mode == MODE_COLLAPSED && dy < -touchSlop) startDrag();
                    else if (mode != MODE_COLLAPSED && dy > touchSlop) startDrag();
                }
                if (dragging) {
                    dragDy = dy;
                    float applied;
                    if (mode == MODE_COLLAPSED) {
                        // Keep the peek anchored to the bottom edge while swiping up;
                        // the opening slide starts once the gesture is released.
                        applied = 0f;
                    } else {
                        applied = Math.max(0f, dy);
                    }
                    sheet.setTranslationY(applied);
                    updateShadowForSheet();
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (!dragging) {
                    return true;
                }
                dragging = false;
                float dy = ev.getRawY() - downY;
                long elapsed = Math.max(1L, SystemClock.uptimeMillis() - downAt);
                float velocity = dy / (elapsed / 1000.0f);
                if (mode == MODE_COLLAPSED) {
                    if (action == MotionEvent.ACTION_UP && (-dy > dp(30) || velocity < -420f)) {
                        openHistory();
                    } else {
                        updateShadowForSheet();
                    }
                } else {
                    if (action == MotionEvent.ACTION_UP && (dy > dp(64) || velocity > 520f)) {
                        // Keep the drag offset so setMode's closing animation continues from the finger.
                        closeDrawer();
                    } else {
                        sheet.animate().translationY(0f).setDuration(DrawerMotion.SETTLE_MS)
                            .setInterpolator(DrawerMotion.easeOut()).withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                updateShadowForSheet();
                            }
                        }).start();
                    }
                }
                dragDy = 0f;
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }
}
