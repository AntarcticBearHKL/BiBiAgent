package com.bibiagent.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Video-scoped AI window shown inside the shared bottom drawer.
 *
 * One video -> one window with four tabs (and their persisted records):
 *   0 AI 速览      overview blocks written by the sidebar agent
 *   1 AI 进阶分析  live process + insights + clips
 *   2 AI 时间轴    clips mapped onto a timeline track/list
 *   3 AI 问话      video Q&A transcript + composer
 *
 * All content is read from the video's own sidebar conversation and bundle
 * (SQLite / ai_sidebar cache), so re-opening a video restores immediately.
 */
final class VideoAiPanel extends LinearLayout {
    static final int TAB_OVERVIEW = 0;
    static final int TAB_ADVANCED = 1;
    static final int TAB_TIMELINE = 2;
    static final int TAB_ASK = 3;
    private static final String[] TAB_LABELS = {"AI 速览", "AI 进阶分析", "AI 时间轴", "AI 问话"};
    private static final long POLL_MS = 380L;
    private static final int CACHE_LIMIT = 8;

    interface Callbacks {
        AgentEngine engine();
        void onCloseRequested();
        void onSeekRequested(String bvid, double seconds);
        boolean canSeek(String bvid);
    }

    private static final class Snapshot {
        String bvid = "";
        String title = "";
        String cover = "";
        String upName = "";
        double durationS;
        JSONObject bundle;
        AgentModels.Chat chat;
        boolean analyzing;
        String sig = "";
    }

    private final Context context;
    private final Callbacks callbacks;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pollPool = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable task) {
            Thread t = new Thread(task, "bibiagent-video-ai-poll");
            t.setDaemon(true);
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            return t;
        }
    });
    private final ExecutorService actionPool = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable task) {
            Thread t = new Thread(task, "bibiagent-video-ai-action");
            t.setDaemon(true);
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            return t;
        }
    });
    private final Map<String, Snapshot> cache = new LinkedHashMap<String, Snapshot>(CACHE_LIMIT + 2, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Snapshot> eldest) {
            return size() > CACHE_LIMIT;
        }
    };

    // header + tabs
    private final LinearLayout topBar;
    private final ImageView coverView;
    private final TextView coverFallback;
    private final TextView titleView;
    private final TextView subView;
    private final TextView closeBtn;
    private final TextView[] tabViews = new TextView[4];
    private FrameLayout tabRowWrap;
    private View tabIndicator;
    private ValueAnimator tabStyleAnimator;
    private final android.animation.ArgbEvaluator argbEvaluator = new android.animation.ArgbEvaluator();

    // tab containers
    private final FrameLayout tabHost;
    private final ScrollView overviewScroll;
    private final LinearLayout overviewBox;
    private final ScrollView advancedScroll;
    private final LinearLayout advancedBox;
    private final ScrollView timelineScroll;
    private final LinearLayout timelineBox;
    private final LinearLayout askTab;
    private final ScrollView askScroll;
    private final LinearLayout askBox;
    private final TextView askPending;
    private final EditText askInput;
    private final TextView askSend;
    private final ScrollView[] scrollViews = new ScrollView[4];
    private ValueAnimator tabContentAnimator;

    // state
    private boolean bound;
    private boolean killed;
    private String bvid = "";
    private String chatId = "";
    private String fallbackTitle = "";
    private String fallbackCover = "";
    private int tab = TAB_OVERVIEW;
    private int generation = 0;
    private boolean loading;
    private boolean starting;
    private boolean sending;
    private boolean askAtBottom = true;
    private Snapshot snap;
    private final String[] renderedSigs = {"", "", "", ""};
    private final int[] scrollY = {0, 0, 0, 0};
    private String shownCoverUrl = "";
    private String shownTitle = "";
    private String shownSub = "";
    private int shownSubColor = 0;

    private final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            if (bound && !killed) fetchSnapshot();
        }
    };

    VideoAiPanel(Context context, Callbacks callbacks) {
        super(context);
        this.context = context;
        this.callbacks = callbacks;
        setOrientation(VERTICAL);
        setBackgroundColor(NativeTheme.card(context));
        setClickable(true);

        // ----- header + tabs (also the drag-to-dismiss titlebar)
        this.topBar = new LinearLayout(context);
        this.topBar.setOrientation(VERTICAL);
        this.topBar.setBackgroundColor(NativeTheme.card(context));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(2), dp(10), dp(6));

        FrameLayout coverWrap = new FrameLayout(context);
        GradientDrawable coverBg = NativeTheme.rounded(dark() ? 0xFF24262D : 0xFFEDE8DF, dp(9));
        coverWrap.setBackground(coverBg);
        coverWrap.setClipToOutline(true);
        this.coverView = new ImageView(context);
        this.coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverWrap.addView(this.coverView, new FrameLayout.LayoutParams(-1, -1));
        this.coverFallback = new TextView(context);
        this.coverFallback.setText("AI");
        this.coverFallback.setTextColor(dim());
        this.coverFallback.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        this.coverFallback.setTypeface(NativeTheme.titleTypeface());
        this.coverFallback.setGravity(Gravity.CENTER);
        coverWrap.addView(this.coverFallback, new FrameLayout.LayoutParams(-1, -1));
        header.addView(coverWrap, new LinearLayout.LayoutParams(dp(58), dp(34)));

        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(VERTICAL);
        LinearLayout.LayoutParams titlesLp = new LinearLayout.LayoutParams(0, -2, 1f);
        titlesLp.leftMargin = dp(10);
        header.addView(titles, titlesLp);
        this.titleView = new TextView(context);
        this.titleView.setTextColor(NativeTheme.foreground(context));
        this.titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        this.titleView.setTypeface(NativeTheme.titleTypeface());
        this.titleView.setSingleLine(true);
        this.titleView.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(this.titleView, new LinearLayout.LayoutParams(-1, -2));
        this.subView = new TextView(context);
        this.subView.setTextColor(NativeTheme.secondary(context));
        this.subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.3f);
        this.subView.setSingleLine(true);
        this.subView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(3);
        titles.addView(this.subView, subLp);

        this.closeBtn = new TextView(context);
        this.closeBtn.setText("×");
        this.closeBtn.setTextColor(dim());
        this.closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        this.closeBtn.setGravity(Gravity.CENTER);
        this.closeBtn.setBackground(NativeTheme.circle(dark() ? 0x14FFFFFF : 0x0D111827));
        this.closeBtn.setContentDescription("关闭");
        this.closeBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tap(v);
                if (callbacks != null) callbacks.onCloseRequested();
            }
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        closeLp.leftMargin = dp(8);
        header.addView(this.closeBtn, closeLp);
        this.topBar.addView(header, new LinearLayout.LayoutParams(-1, -2));

        this.tabRowWrap = new FrameLayout(context);
        this.tabRowWrap.setPadding(dp(13), dp(2), dp(13), dp(8));
        this.tabIndicator = new View(context);
        GradientDrawable indicatorBg = NativeTheme.rounded(NativeTheme.tabPill(context), dp(15));
        indicatorBg.setStroke(Math.max(1, dp(0.7f)), NativeTheme.tabPillStroke(context));
        this.tabIndicator.setBackground(indicatorBg);
        this.tabRowWrap.addView(this.tabIndicator,
            new FrameLayout.LayoutParams(0, dp(34), Gravity.TOP | Gravity.START));
        LinearLayout tabRow = new LinearLayout(context);
        tabRow.setOrientation(HORIZONTAL);
        for (int i = 0; i < 4; i += 1) {
            final int index = i;
            TextView tabView = new TextView(context);
            tabView.setText(TAB_LABELS[i]);
            tabView.setGravity(Gravity.CENTER);
            tabView.setSingleLine(true);
            tabView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.4f);
            tabView.setContentDescription(TAB_LABELS[i]);
            tabView.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tap(v);
                    switchTab(index, true);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            lp.leftMargin = dp(2);
            lp.rightMargin = dp(2);
            tabRow.addView(tabView, lp);
            this.tabViews[i] = tabView;
        }
        this.tabRowWrap.addView(tabRow, new FrameLayout.LayoutParams(-1, dp(34)));
        this.tabRowWrap.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if ((right - left) != (oldRight - oldLeft)) positionTabIndicator(tab, false);
            }
        });
        this.topBar.addView(this.tabRowWrap, new LinearLayout.LayoutParams(-1, -2));
        addView(this.topBar, new LinearLayout.LayoutParams(-1, -2));

        View line = new View(context);
        line.setBackgroundColor(NativeTheme.hairline(context));
        addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.6f))));

        // ----- tab body
        this.tabHost = new FrameLayout(context);
        addView(this.tabHost, new LinearLayout.LayoutParams(-1, 0, 1f));

        this.overviewScroll = makeScroll();
        this.overviewBox = new LinearLayout(context);
        this.overviewBox.setOrientation(VERTICAL);
        this.overviewBox.setPadding(dp(16), dp(12), dp(16), dp(20));
        this.overviewScroll.addView(this.overviewBox, new ScrollView.LayoutParams(-1, -2));
        this.tabHost.addView(this.overviewScroll, new FrameLayout.LayoutParams(-1, -1));
        this.scrollViews[TAB_OVERVIEW] = this.overviewScroll;

        this.advancedScroll = makeScroll();
        this.advancedBox = new LinearLayout(context);
        this.advancedBox.setOrientation(VERTICAL);
        this.advancedBox.setPadding(dp(16), dp(12), dp(16), dp(20));
        this.advancedScroll.addView(this.advancedBox, new ScrollView.LayoutParams(-1, -2));
        this.tabHost.addView(this.advancedScroll, new FrameLayout.LayoutParams(-1, -1));
        this.scrollViews[TAB_ADVANCED] = this.advancedScroll;

        this.timelineScroll = makeScroll();
        this.timelineBox = new LinearLayout(context);
        this.timelineBox.setOrientation(VERTICAL);
        this.timelineBox.setPadding(dp(16), dp(12), dp(16), dp(20));
        this.timelineScroll.addView(this.timelineBox, new ScrollView.LayoutParams(-1, -2));
        this.tabHost.addView(this.timelineScroll, new FrameLayout.LayoutParams(-1, -1));
        this.scrollViews[TAB_TIMELINE] = this.timelineScroll;

        // ask tab = scroll transcript + pending banner + composer
        this.askTab = new LinearLayout(context);
        this.askTab.setOrientation(VERTICAL);
        this.askScroll = makeScroll();
        this.askBox = new LinearLayout(context);
        this.askBox.setOrientation(VERTICAL);
        this.askBox.setPadding(dp(16), dp(10), dp(16), dp(12));
        this.askScroll.addView(this.askBox, new ScrollView.LayoutParams(-1, -2));
        this.askScroll.setOnScrollChangeListener(new OnScrollChangeListener() {
            @Override
            public void onScrollChange(View view, int scrollX, int scrollYValue, int oldScrollX, int oldScrollY) {
                if (!askScroll.canScrollVertically(1)) {
                    askAtBottom = true;
                } else if (scrollYValue < oldScrollY) {
                    askAtBottom = false;
                }
            }
        });
        this.askTab.addView(this.askScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        this.scrollViews[TAB_ASK] = this.askScroll;

        this.askPending = new TextView(context);
        this.askPending.setTextColor(accent());
        this.askPending.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        this.askPending.setGravity(Gravity.CENTER);
        this.askPending.setPadding(dp(10), dp(6), dp(10), dp(6));
        this.askPending.setBackground(NativeTheme.rounded(dark() ? 0x332F5BEA : 0x142F5BEA, dp(10)));
        this.askPending.setVisibility(GONE);
        LinearLayout.LayoutParams pendingLp = new LinearLayout.LayoutParams(-1, -2);
        pendingLp.leftMargin = dp(16);
        pendingLp.rightMargin = dp(16);
        pendingLp.bottomMargin = dp(6);
        this.askTab.addView(this.askPending, pendingLp);

        LinearLayout composer = new LinearLayout(context);
        composer.setOrientation(HORIZONTAL);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        composer.setPadding(dp(14), dp(6), dp(14), dp(12));
        GradientDrawable inputBg = NativeTheme.rounded(dark() ? 0xFF22242B : 0xFFFFFFFF, dp(20));
        inputBg.setStroke(Math.max(1, dp(0.8f)), NativeTheme.hairline(context));
        LinearLayout inputWrap = new LinearLayout(context);
        inputWrap.setOrientation(HORIZONTAL);
        inputWrap.setGravity(Gravity.CENTER_VERTICAL);
        inputWrap.setBackground(inputBg);
        inputWrap.setPadding(dp(12), 0, dp(5), 0);
        this.askInput = new EditText(context);
        this.askInput.setBackgroundColor(0);
        this.askInput.setTextColor(NativeTheme.foreground(context));
        this.askInput.setHintTextColor(NativeTheme.tertiary(context));
        this.askInput.setHint("问这个视频的任何问题…");
        this.askInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        this.askInput.setSingleLine(true);
        this.askInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        this.askInput.setPadding(0, 0, 0, 0);
        this.askInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                    sendAskFromInput();
                    return true;
                }
                return false;
            }
        });
        inputWrap.addView(this.askInput, new LinearLayout.LayoutParams(0, dp(40), 1f));
        this.askSend = new TextView(context);
        this.askSend.setText("↑");
        this.askSend.setTextColor(0xFFFFFFFF);
        this.askSend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        this.askSend.setTypeface(NativeTheme.titleTypeface());
        this.askSend.setGravity(Gravity.CENTER);
        this.askSend.setBackground(NativeTheme.circle(accent()));
        this.askSend.setContentDescription("发送");
        this.askSend.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                sendAskFromInput();
            }
        });
        inputWrap.addView(this.askSend, new LinearLayout.LayoutParams(dp(36), dp(36)));
        composer.addView(inputWrap, new LinearLayout.LayoutParams(-1, -2));
        this.askTab.addView(composer, new LinearLayout.LayoutParams(-1, -2));
        this.tabHost.addView(this.askTab, new FrameLayout.LayoutParams(-1, -1));

        styleTabs();
        applyTabVisibility();
    }

    private ScrollView makeScroll() {
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        return scroll;
    }

    // ---------------------------------------------------------------- public API

    /** Shows the window for a video. [forcedTab] < 0 restores the saved tab of that video. */
    void bind(String rawBvid, String title, String cover, int forcedTab) {
        if (killed) return;
        String id = rawBvid == null ? "" : rawBvid.trim();
        if (id.isEmpty()) return;
        boolean same = bound && id.equals(bvid);
        String nextTitle = title == null ? "" : title.trim();
        String nextCover = cover == null ? "" : cover.trim();
        if (same) {
            if (!nextTitle.isEmpty()) fallbackTitle = nextTitle;
            if (!nextCover.isEmpty()) fallbackCover = nextCover;
        }
        boolean forceTab = forcedTab >= TAB_OVERVIEW && forcedTab <= TAB_ASK;
        if (same) {
            if (forceTab) {
                tab = forcedTab;
                if (tab == TAB_ASK) askAtBottom = true;
                saveTab();
                styleTabs();
                applyTabVisibility();
                int keep = tab;
                renderedSigs[keep] = "";
                renderActiveTab();
                if (keep == TAB_ASK) restoreAskScroll();
            }
            schedulePoll(0);
            return;
        }
        this.fallbackTitle = nextTitle;
        this.fallbackCover = nextCover;
        this.bvid = id;
        this.chatId = SidebarAiService.chatIdFor(id);
        this.bound = true;
        cancelTabContentAnimation();
        this.generation += 1;
        this.tab = forceTab ? forcedTab : savedTab(id);
        if (forceTab) saveTab();
        this.snap = cache.get(id);
        this.loading = this.snap == null;
        this.starting = false;
        this.sending = false;
        this.askAtBottom = true;
        this.askInput.setText("");
        for (int i = 0; i < 4; i += 1) {
            renderedSigs[i] = "";
            scrollY[i] = 0;
        }
        shownCoverUrl = "";
        shownTitle = "";
        shownSub = "";
        styleTabs();
        applyTabVisibility();
        renderHeader();
        renderActiveTab();
        schedulePoll(0);
    }

    void unbind() {
        if (!bound) return;
        bound = false;
        generation += 1;
        main.removeCallbacks(pollRunnable);
    }

    void destroy() {
        killed = true;
        unbind();
        if (tabStyleAnimator != null) {
            tabStyleAnimator.cancel();
            tabStyleAnimator = null;
        }
        pollPool.shutdownNow();
        actionPool.shutdownNow();
    }

    int selectedTab() {
        return tab;
    }

    View dragHeader() {
        return topBar;
    }

    // ---------------------------------------------------------------- tabs / polling

    private void styleTabs() {
        styleTabs(false);
    }

    private int blendColor(int from, int to, float t) {
        Integer blended = (Integer) argbEvaluator.evaluate(Math.max(0f, Math.min(1f, t)), from, to);
        return blended == null ? to : blended;
    }

    private void positionTabIndicator(int index, boolean animate) {
        if (tabRowWrap == null || tabIndicator == null) return;
        if (index < 0 || index > 3) return;
        TextView selected = tabViews[index];
        if (selected == null || selected.getWidth() <= 0) return;
        FrameLayout.LayoutParams lp = tabIndicator.getLayoutParams() instanceof FrameLayout.LayoutParams
            ? (FrameLayout.LayoutParams) tabIndicator.getLayoutParams()
            : new FrameLayout.LayoutParams(selected.getWidth(), selected.getHeight(), Gravity.TOP | Gravity.START);
        lp.width = selected.getWidth();
        lp.height = selected.getHeight();
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.leftMargin = 0;
        tabIndicator.setLayoutParams(lp);
        float targetX = selected.getLeft();
        tabIndicator.animate().cancel();
        if (animate) {
            tabIndicator.animate().translationX(targetX)
                .setDuration(240L).setInterpolator(DrawerMotion.easeOut()).start();
        } else {
            tabIndicator.setTranslationX(targetX);
        }
    }

    private void styleTabs(boolean animate) {
        int[] from = new int[4];
        int[] target = new int[4];
        for (int i = 0; i < 4; i += 1) {
            TextView v = tabViews[i];
            from[i] = v == null ? NativeTheme.tabUnselected(context) : v.getCurrentTextColor();
            target[i] = i == tab ? NativeTheme.tabSelected(context) : NativeTheme.tabUnselected(context);
        }
        if (tabStyleAnimator != null) {
            tabStyleAnimator.cancel();
            tabStyleAnimator = null;
        }
        for (int i = 0; i < 4; i += 1) {
            TextView v = tabViews[i];
            if (v == null) continue;
            boolean on = i == tab;
            v.setBackground(null);
            v.setTypeface(on ? NativeTheme.titleTypeface() : NativeTheme.bodyTypeface());
            v.animate().cancel();
            if (on && animate) {
                v.setScaleX(0.94f);
                v.setScaleY(0.94f);
                v.animate().scaleX(1f).scaleY(1f).setDuration(240L)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.8f)).start();
            } else {
                v.setScaleX(1f);
                v.setScaleY(1f);
            }
        }
        positionTabIndicator(tab, animate);
        if (!animate) {
            for (int i = 0; i < 4; i += 1) {
                if (tabViews[i] != null) tabViews[i].setTextColor(target[i]);
            }
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(230L);
        animator.setInterpolator(DrawerMotion.easeOut());
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float t = ((Float) animation.getAnimatedValue()).floatValue();
                for (int i = 0; i < 4; i += 1) {
                    if (tabViews[i] != null) tabViews[i].setTextColor(blendColor(from[i], target[i], t));
                }
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (tabStyleAnimator == animation) tabStyleAnimator = null;
                if (cancelled) return;
                for (int i = 0; i < 4; i += 1) {
                    if (tabViews[i] != null) tabViews[i].setTextColor(target[i]);
                }
            }
        });
        tabStyleAnimator = animator;
        animator.start();
    }

    private void applyTabVisibility() {
        for (int i = 0; i < 4; i += 1) {
            View v = tabHost.getChildAt(i);
            if (v != null) v.setVisibility(i == tab ? VISIBLE : GONE);
        }
    }

    private void switchTab(int index, boolean userAction) {
        if (index < 0 || index > 3 || index == tab) return;
        int oldTab = tab;
        ScrollView current = scrollViews[tab];
        if (current != null) scrollY[tab] = current.getScrollY();
        if (tab == TAB_ASK && askScroll != null) {
            askAtBottom = !askScroll.canScrollVertically(1);
        }
        cancelTabContentAnimation();
        tab = index;
        if (userAction) saveTab();
        styleTabs(true);
        applyTabVisibility();
        renderActiveTab();
        animateTabContent(oldTab, tab, index > oldTab);
        ScrollView next = scrollViews[tab];
        if (next != null) {
            final int targetY = scrollY[tab];
            final boolean toBottom = tab == TAB_ASK && askAtBottom;
            next.post(new Runnable() {
                @Override
                public void run() {
                    if (killed) return;
                    if (toBottom) askScroll.fullScroll(View.FOCUS_DOWN);
                    else next.scrollTo(0, targetY);
                }
            });
        }
    }

    private void cancelTabContentAnimation() {
        if (tabContentAnimator != null) {
            tabContentAnimator.cancel();
            tabContentAnimator = null;
        }
        if (tabHost != null) {
            for (int i = 0; i < tabHost.getChildCount(); i += 1) {
                View child = tabHost.getChildAt(i);
                if (child == null) continue;
                child.setAlpha(1f);
                child.setTranslationX(0f);
            }
        }
    }

    private void animateTabContent(final int oldTab, final int newTab, boolean forward) {
        if (tabHost == null || oldTab == newTab) return;
        final View incoming = tabHost.getChildAt(newTab);
        final View outgoing = tabHost.getChildAt(oldTab);
        if (incoming == null) return;
        final float dist = tabHost.getWidth() > 0
            ? Math.min(dp(18f), tabHost.getWidth() * 0.06f) : dp(16f);
        final float dir = forward ? 1f : -1f;
        incoming.setVisibility(VISIBLE);
        incoming.setAlpha(0f);
        incoming.setTranslationX(dir * dist);
        if (outgoing != null && outgoing != incoming) {
            outgoing.setVisibility(VISIBLE);
            outgoing.setAlpha(1f);
            outgoing.setTranslationX(0f);
        }
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(220L);
        animator.setInterpolator(DrawerMotion.easeOut());
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float t = ((Float) animation.getAnimatedValue()).floatValue();
                incoming.setAlpha(t);
                incoming.setTranslationX(dir * dist * (1f - t));
                if (outgoing != null && outgoing != incoming) {
                    outgoing.setAlpha(1f - t);
                    outgoing.setTranslationX(-dir * dist * 0.35f * t);
                }
            }
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (tabContentAnimator == animation) tabContentAnimator = null;
                incoming.setAlpha(1f);
                incoming.setTranslationX(0f);
                if (outgoing != null && outgoing != incoming) {
                    outgoing.setAlpha(1f);
                    outgoing.setTranslationX(0f);
                    if (!cancelled) outgoing.setVisibility(GONE);
                }
            }
        });
        tabContentAnimator = animator;
        animator.start();
    }

    private void renderActiveTab() {
        if (!bound) return;
        if (tab == TAB_OVERVIEW) renderOverview();
        else if (tab == TAB_ADVANCED) renderAdvanced();
        else if (tab == TAB_TIMELINE) renderTimeline();
        else renderAsk();
    }

    private int savedTab(String id) {
        try {
            int value = NativeTheme.prefs(context).getInt("video_ai_tab_" + id, TAB_OVERVIEW);
            return Math.max(TAB_OVERVIEW, Math.min(TAB_ASK, value));
        } catch (Throwable ignored) {
            return TAB_OVERVIEW;
        }
    }

    private void saveTab() {
        if (bvid == null || bvid.isEmpty()) return;
        try {
            NativeTheme.prefs(context).edit().putInt("video_ai_tab_" + bvid, tab).apply();
        } catch (Throwable ignored) {
        }
    }

    private void schedulePoll(long delay) {
        if (!bound || killed) return;
        main.removeCallbacks(pollRunnable);
        main.postDelayed(pollRunnable, Math.max(0L, delay));
    }

    private void fetchSnapshot() {
        final AgentEngine eng = callbacks == null ? null : callbacks.engine();
        if (eng == null) {
            schedulePoll(POLL_MS);
            return;
        }
        final String id = bvid;
        final String cid = chatId;
        final int gen = generation;
        final Snapshot cached = cache.get(id);
        try {
            pollPool.execute(new Runnable() {
                @Override
                public void run() {
                    final Snapshot fresh = loadSnapshot(eng, id, cid, cached);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!bound || killed || gen != generation || !id.equals(bvid)) return;
                            applySnapshot(fresh);
                            schedulePoll(POLL_MS);
                        }
                    });
                }
            });
        } catch (Throwable ignored) {
            schedulePoll(POLL_MS);
        }
    }

    private Snapshot loadSnapshot(AgentEngine eng, String id, String cid, Snapshot previous) {
        Snapshot out = new Snapshot();
        out.bvid = id;
        JSONObject bundle = null;
        try {
            bundle = eng.sidebar() == null ? null : eng.sidebar().cachedBundle(id);
        } catch (Throwable ignored) {
        }
        AgentModels.Chat chat = null;
        try {
            chat = eng.storeRef() == null ? null : eng.storeRef().copyChatForUi(cid);
        } catch (Throwable ignored) {
        }
        if (bundle == null && chat != null && chat.sidebarBundle != null) {
            bundle = chat.sidebarBundle;
        }
        out.bundle = bundle;
        out.chat = chat;
        String title = chat != null ? safe(chat.openedTitle).trim() : "";
        if (title.isEmpty() && bundle != null) title = safe(bundle.optString("title", "")).trim();
        if (title.isEmpty() && previous != null) title = safe(previous.title);
        out.title = title;
        String cover = bundle == null ? "" : safe(bundle.optString("cover", "")).trim();
        if (cover.isEmpty() && previous != null) cover = safe(previous.cover);
        out.cover = cover;
        out.upName = bundle == null ? "" : safe(bundle.optString("up_name", "")).trim();
        if (out.upName.isEmpty() && previous != null) out.upName = safe(previous.upName);
        out.durationS = bundle == null ? (previous == null ? 0.0 : previous.durationS)
            : bundle.optDouble("duration_s", previous == null ? 0.0 : previous.durationS);
        boolean loop = false;
        try {
            loop = eng.sidebar() != null && eng.sidebar().isLoopActive(id);
        } catch (Throwable ignored) {
        }
        String phase = bundle == null ? "" : safe(bundle.optString("phase", ""));
        out.analyzing = loop || "draft".equals(phase) || "enriching".equals(phase);
        out.sig = snapshotSig(chat, bundle, out.analyzing);
        return out;
    }

    private static String snapshotSig(AgentModels.Chat chat, JSONObject bundle, boolean analyzing) {
        StringBuilder sb = new StringBuilder();
        if (chat != null) {
            sb.append(chat.updatedAt).append('|').append(safe(chat.openedTitle)).append('|');
            List<AgentModels.Step> steps = chat.steps;
            sb.append(steps == null ? 0 : steps.size()).append('|');
            if (steps != null) {
                for (int i = 0; i < steps.size(); i += 1) sb.append(stepHash(steps.get(i))).append(',');
            }
        } else {
            sb.append("no-chat");
        }
        sb.append('|').append(analyzing ? '1' : '0').append('|');
        if (bundle != null) {
            sb.append(bundle.optLong("revision", 0L)).append('|')
                .append(bundle.optLong("process_revision", 0L)).append('|')
                .append(safe(bundle.optString("phase", ""))).append('|')
                .append(bundle.toString().hashCode());
        } else {
            sb.append("no-bundle");
        }
        return sb.toString();
    }

    private void applySnapshot(Snapshot fresh) {
        if (fresh == null) {
            loading = false;
            renderHeader();
            renderActiveTab();
            return;
        }
        cache.put(bvid, fresh);
        Snapshot old = snap;
        snap = fresh;
        loading = false;
        boolean changed = old == null || !fresh.sig.equals(old.sig);
        renderHeader();
        if (changed) renderActiveTab();
    }

    // ---------------------------------------------------------------- header

    private void renderHeader() {
        String title = snap != null ? safe(snap.title) : "";
        if (title.trim().isEmpty()) title = safe(fallbackTitle).trim();
        if (title.isEmpty()) title = bvid;
        if (!title.equals(shownTitle)) {
            shownTitle = title;
            titleView.setText(title);
        }
        String cover = snap != null ? safe(snap.cover) : "";
        if (cover.trim().isEmpty()) cover = safe(fallbackCover).trim();
        if (!cover.equals(shownCoverUrl)) {
            shownCoverUrl = cover;
            if (cover.isEmpty()) {
                Glide.with(context).clear(coverView);
                coverView.setVisibility(GONE);
                coverFallback.setVisibility(VISIBLE);
            } else {
                coverView.setVisibility(VISIBLE);
                coverFallback.setVisibility(GONE);
                Glide.with(context).load(cover).centerCrop().into(coverView);
            }
        }
        boolean busy = starting || (snap != null && snap.analyzing);
        String sub = "";
        if (snap != null) {
            if (!safe(snap.upName).trim().isEmpty()) sub = snap.upName.trim();
            if (snap.durationS > 0.5) {
                String d = fmt(snap.durationS);
                sub = sub.isEmpty() ? d : sub + " · " + d;
            }
            String status;
            if (snap.bundle != null) status = busy ? "AI 分析中…" : "AI 分析完成";
            else if (busy) status = "AI 分析中…";
            else if (snap.chat != null) status = "还没有 AI 记录";
            else status = loading ? "正在加载 AI 记录…" : "还没有 AI 记录";
            sub = sub.isEmpty() ? status : sub + " · " + status;
        } else {
            sub = loading ? "正在加载 AI 记录…" : "还没有 AI 记录";
        }
        int subColor = busy ? accent() : NativeTheme.secondary(context);
        if (!sub.equals(shownSub) || subColor != shownSubColor) {
            shownSub = sub;
            shownSubColor = subColor;
            subView.setText(sub);
            subView.setTextColor(subColor);
        }
    }

    // ---------------------------------------------------------------- tab 0: overview

    private void renderOverview() {
        boolean hasSnap = snap != null;
        JSONObject bundle = hasSnap ? snap.bundle : null;
        List<String> blocks = overviewBlocks(bundle);
        String fallback = hasSnap ? overviewFallbackText(snap.chat) : "";
        if (blocks.isEmpty() && !fallback.isEmpty()) blocks = splitParagraphs(fallback);
        boolean busy = starting || (hasSnap && snap.analyzing);
        String phase = bundle == null ? "" : safe(bundle.optString("phase", ""));
        String warning = bundle == null ? "" : safe(bundle.optString("agent_warning", "")).trim();
        String sig = "o|" + hasSnap + "|" + busy + "|" + loading + "|" + phase + "|" + warning.hashCode()
            + "|" + blocks.hashCode();
        if (sig.equals(renderedSigs[TAB_OVERVIEW])) return;
        renderedSigs[TAB_OVERVIEW] = sig;

        overviewBox.removeAllViews();
        if (!hasSnap) {
            addLoadingView(overviewBox, loading ? "正在加载这个视频的 AI 记录…" : "还没有 AI 记录");
            restoreTabScroll(TAB_OVERVIEW);
            return;
        }
        if (!warning.isEmpty()) addWarningCard(overviewBox, warning);
        if (busy) {
            addStatusLine(overviewBox, "draft".equals(phase) ? "AI 正在写速览…" : "AI 正在完善速览…", accent());
        }
        if (!blocks.isEmpty()) {
            for (int i = 0; i < blocks.size(); i += 1) {
                String text = blocks.get(i);
                if (text == null || text.trim().isEmpty()) continue;
                TextView para = new TextView(context);
                para.setText(text.trim());
                para.setTextColor(NativeTheme.foreground(context));
                para.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                para.setTypeface(NativeTheme.bodyTypeface());
                applyLineHeight(para, 13.5f, 1.8f);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                if (overviewBox.getChildCount() > 0) lp.topMargin = dp(15);
                overviewBox.addView(para, lp);
            }
        } else if (busy) {
            addSkeletonLines(overviewBox, 4);
        } else {
            addEmptyState(overviewBox, "这个视频还没有 AI 速览",
                "AI 会先读字幕和弹幕，生成一份速览；进阶分析完成后再补充信息点与片段。", true);
        }
        restoreTabScroll(TAB_OVERVIEW);
    }

    private static List<String> overviewBlocks(JSONObject bundle) {
        List<String> out = new ArrayList<>();
        if (bundle == null) return out;
        JSONArray arr = bundle.optJSONArray("overview");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i += 1) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                String text = safe(item.optString("text", "")).trim();
                if (!text.isEmpty()) out.add(text);
            }
        }
        return out;
    }

    private static String overviewFallbackText(AgentModels.Chat chat) {
        if (chat == null || chat.steps == null) return "";
        String draft = "";
        for (int i = 0; i < chat.steps.size(); i += 1) {
            AgentModels.Step s = chat.steps.get(i);
            if (s == null || !"assistant".equals(s.kind)) continue;
            String text = nonEmpty(s.thinking, s.detail).trim();
            if (text.isEmpty()) continue;
            if ("side-overview".equals(s.id)) return text;
            if ("side-draft".equals(s.id)) draft = text;
        }
        return draft;
    }

    private static List<String> splitParagraphs(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String[] parts = text.replace("\r\n", "\n").split("\n\\s*\n");
        for (int i = 0; i < parts.length; i += 1) {
            String part = parts[i].trim();
            if (!part.isEmpty()) out.add(part);
        }
        return out;
    }

    // ---------------------------------------------------------------- tab 1: advanced

    private void renderAdvanced() {
        boolean hasSnap = snap != null;
        JSONObject bundle = hasSnap ? snap.bundle : null;
        List<AgentModels.Step> steps = hasSnap && snap.chat != null ? snap.chat.steps : new ArrayList<AgentModels.Step>();
        List<AgentModels.Step> process = new ArrayList<>();
        if (steps != null) {
            for (int i = 0; i < steps.size(); i += 1) {
                AgentModels.Step s = steps.get(i);
                if (s != null && isAdvancedStep(s)) process.add(s);
            }
        }
        JSONObject insights = bundle == null ? null : bundle.optJSONObject("insights");
        boolean hasInsights = hasInsightsContent(insights);
        List<JSONObject> clips = clipsOf(bundle);
        boolean busy = starting || (hasSnap && snap.analyzing);
        String phase = bundle == null ? "" : safe(bundle.optString("phase", ""));
        String warning = bundle == null ? "" : safe(bundle.optString("agent_warning", "")).trim();
        int processHash = 0;
        for (int i = 0; i < process.size(); i += 1) processHash = processHash * 31 + stepHash(process.get(i));
        int clipsHash = clipsHash(clips);
        int insightHash = hasInsights ? insights.toString().hashCode() : 0;
        String sig = "a|" + hasSnap + "|" + busy + "|" + loading + "|" + phase + "|" + warning.hashCode()
            + "|" + process.size() + ":" + processHash + "|" + insightHash + "|" + clips.size() + ":" + clipsHash;
        if (sig.equals(renderedSigs[TAB_ADVANCED])) return;
        renderedSigs[TAB_ADVANCED] = sig;

        advancedBox.removeAllViews();
        if (!hasSnap) {
            addLoadingView(advancedBox, loading ? "正在加载这个视频的 AI 记录…" : "还没有 AI 记录");
            restoreTabScroll(TAB_ADVANCED);
            return;
        }
        if (!warning.isEmpty()) addWarningCard(advancedBox, warning);
        String status;
        int statusColor;
        if (busy) {
            status = "进阶分析进行中 · 片段与信息点会边想边写";
            statusColor = accent();
        } else if (bundle != null && "ready".equals(phase)) {
            status = "进阶分析已完成";
            statusColor = success();
        } else if (hasInsights || !clips.isEmpty() || !process.isEmpty()) {
            status = "已有阶段结果";
            statusColor = dim();
        } else {
            status = "";
            statusColor = dim();
        }
        if (!status.isEmpty()) addStatusLine(advancedBox, status, statusColor);

        boolean added = false;
        if (!process.isEmpty()) {
            addSectionHeader(advancedBox, "生成过程", process.size() + " 步", added);
            added = true;
            for (int i = 0; i < process.size(); i += 1) {
                addProcessCard(advancedBox, process.get(i), i == 0);
            }
        }
        if (hasInsights) {
            addSectionHeader(advancedBox, sectionLabel(insights, "信息点"), safe(insights.optString("title", "")), added);
            added = true;
            addInsightsBody(advancedBox, insights);
        }
        if (!clips.isEmpty()) {
            addSectionHeader(advancedBox, "片段导引", clips.size() + " 段", added);
            added = true;
            for (int i = 0; i < clips.size(); i += 1) {
                addClipCard(advancedBox, clips.get(i), i == 0);
            }
        }
        if (!added) {
            if (busy) {
                addSkeletonLines(advancedBox, 4);
            } else {
                addEmptyState(advancedBox, "还没有进阶分析",
                    "分析完成后会在这里列出生成过程、信息点和片段导引。", true);
            }
        }
        restoreTabScroll(TAB_ADVANCED);
    }

    private static boolean isProcessKind(String kind) {
        return "prompt".equals(kind) || "thinking".equals(kind) || "tool_call".equals(kind)
            || "tool_result".equals(kind) || "error".equals(kind);
    }

    /** Analysis process rows shown in the advanced tab (exclude follow-up Q&A rows). */
    private static boolean isAdvancedStep(AgentModels.Step s) {
        if (s == null) return false;
        String id = safe(s.id);
        if (id.startsWith("side-follow-")) return false;
        if ("side-draft".equals(id) || "side-overview".equals(id)) return true;
        return isProcessKind(s.kind);
    }

    private static boolean hasInsightsContent(JSONObject insights) {
        if (insights == null) return false;
        JSONArray sections = insights.optJSONArray("sections");
        if (sections == null) return false;
        for (int s = 0; s < sections.length(); s += 1) {
            JSONObject sec = sections.optJSONObject(s);
            if (sec == null) continue;
            JSONArray items = sec.optJSONArray("items");
            if (items != null && items.length() > 0) return true;
        }
        return false;
    }

    private static String sectionLabel(JSONObject insights, String fallback) {
        String label = insights == null ? "" : safe(insights.optString("label", "")).trim();
        return label.isEmpty() ? fallback : label;
    }

    private void addInsightsBody(LinearLayout box, JSONObject insights) {
        JSONArray sections = insights.optJSONArray("sections");
        if (sections == null) return;
        for (int s = 0; s < sections.length(); s += 1) {
            JSONObject sec = sections.optJSONObject(s);
            if (sec == null) continue;
            JSONArray items = sec.optJSONArray("items");
            if (items == null || items.length() == 0) continue;
            String secTitle = safe(sec.optString("title", "")).trim();
            if (!secTitle.isEmpty()) {
                TextView st = new TextView(context);
                st.setText(secTitle);
                st.setTextColor(faint());
                st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f);
                st.setTypeface(NativeTheme.titleTypeface());
                st.setLetterSpacing(0.03f);
                LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(-1, -2);
                stLp.topMargin = dp(s == 0 ? 2 : 14);
                stLp.bottomMargin = dp(5);
                box.addView(st, stLp);
            }
            for (int i = 0; i < items.length(); i += 1) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                String title = safe(item.optString("title", "")).trim();
                String text = safe(item.optString("text", "")).trim();
                if (title.isEmpty() && text.isEmpty()) continue;
                SpannableStringBuilder sb = new SpannableStringBuilder();
                int bulletStart = sb.length();
                sb.append("•  ");
                sb.setSpan(new ForegroundColorSpan(accent()), bulletStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (!title.isEmpty()) {
                    int start = sb.length();
                    sb.append(title);
                    sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new ForegroundColorSpan(NativeTheme.foreground(context)), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (!title.isEmpty() && !text.isEmpty()) {
                    int start = sb.length();
                    sb.append("：");
                    sb.setSpan(new ForegroundColorSpan(faint()), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (!text.isEmpty()) {
                    int start = sb.length();
                    sb.append(text);
                    sb.setSpan(new ForegroundColorSpan(dim()), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                TextView body = new TextView(context);
                body.setText(sb);
                body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f);
                body.setTypeface(NativeTheme.bodyTypeface());
                applyLineHeight(body, 12.6f, 1.65f);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) lp.topMargin = dp(7);
                box.addView(body, lp);
            }
        }
    }

    private void addProcessCard(LinearLayout box, AgentModels.Step step, boolean first) {
        if (step == null) return;
        String kind = safe(step.kind);
        String stepId = safe(step.id);
        boolean running = "running".equals(step.state);
        boolean failed = "failed".equals(step.state);
        String title = safe(step.title).trim();
        if ("side-draft".equals(stepId)) title = "初始对话 · 初稿";
        else if ("side-overview".equals(stepId)) title = "进阶主线 · 定稿";
        if (title.isEmpty()) {
            if ("prompt".equals(kind)) title = "提示词";
            else if ("thinking".equals(kind)) title = "思考";
            else if ("tool_call".equals(kind) || "tool_result".equals(kind)) {
                title = safe(step.tool).trim();
                if (title.isEmpty()) title = "工具";
            } else title = "过程";
        }
        StringBuilder head = new StringBuilder(title);
        String meta = safe(step.meta).trim();
        if (!meta.isEmpty() && !meta.equals(title)) head.append(" · ").append(meta);
        if (running) head.append(" · 进行中");
        else if (failed) head.append(" · 失败");
        if (step.ms > 0 && !running) head.append(" · ").append(step.ms).append("ms");
        if (step.tokens > 0 && !running) head.append(" · ").append(step.tokens).append(" tok");

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(VERTICAL);
        card.setPadding(dp(10), dp(8), dp(10), dp(8));
        card.setBackground(NativeTheme.rounded(card2(), dp(10)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        if (!first) lp.topMargin = dp(7);
        box.addView(card, lp);

        TextView header = new TextView(context);
        header.setText(head.toString());
        header.setTextColor(failed ? danger() : (running ? accent() : dim()));
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        header.setTypeface(NativeTheme.titleTypeface());
        header.setSingleLine(true);
        header.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(header, new LinearLayout.LayoutParams(-1, -2));

        String bodyText;
        if ("prompt".equals(kind) || "thinking".equals(kind)) {
            bodyText = nonEmpty(step.thinking, step.detail);
        } else if ("tool_call".equals(kind)) {
            bodyText = nonEmpty(step.arguments, step.detail);
        } else if ("tool_result".equals(kind)) {
            bodyText = nonEmpty(step.output, step.detail);
            if (bodyText.trim().isEmpty()) bodyText = step.thinking;
        } else {
            bodyText = nonEmpty(step.thinking, nonEmpty(step.detail, step.output));
        }
        bodyText = bodyText == null ? "" : bodyText.trim();
        if (!bodyText.isEmpty()) {
            TextView body = new TextView(context);
            body.setText(clipText(bodyText, running ? 1600 : 1200));
            body.setTextColor(failed ? danger() : (running ? NativeTheme.foreground(context) : dim()));
            body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            body.setTypeface(NativeTheme.bodyTypeface());
            applyLineHeight(body, 11f, 1.5f);
            LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, -2);
            bodyLp.topMargin = dp(3);
            card.addView(body, bodyLp);
        }
    }

    private void addClipCard(LinearLayout box, JSONObject clip, boolean first) {
        if (clip == null) return;
        final double start = clip.optDouble("start_s", 0.0);
        final double end = clip.optDouble("end_s", start);
        String title = safe(clip.optString("title", "")).trim();
        if (title.isEmpty()) title = "重点片段";
        String reason = safe(clip.optString("reason", "")).trim();
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(VERTICAL);
        card.setPadding(dp(10), dp(9), dp(10), dp(9));
        card.setBackground(NativeTheme.rounded(card2(), dp(11)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        if (!first) lp.topMargin = dp(8);
        if (callbacks != null && callbacks.canSeek(bvid)) {
            card.setClickable(true);
            card.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tap(v);
                    if (callbacks != null) callbacks.onSeekRequested(bvid, start);
                }
            });
        }
        box.addView(card, lp);

        LinearLayout headRow = new LinearLayout(context);
        headRow.setOrientation(HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView range = new TextView(context);
        range.setText(fmt(start) + "–" + fmt(end));
        range.setTextColor(accent());
        range.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        range.setTypeface(NativeTheme.numberTypeface());
        range.setSingleLine(true);
        headRow.addView(range, new LinearLayout.LayoutParams(-2, -2));
        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextColor(NativeTheme.foreground(context));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f);
        titleView.setTypeface(NativeTheme.titleTypeface());
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1f);
        titleLp.leftMargin = dp(8);
        headRow.addView(titleView, titleLp);
        card.addView(headRow, new LinearLayout.LayoutParams(-1, -2));

        if (!reason.isEmpty()) {
            TextView body = new TextView(context);
            body.setText(reason);
            body.setTextColor(dim());
            body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            body.setTypeface(NativeTheme.bodyTypeface());
            applyLineHeight(body, 11.2f, 1.55f);
            body.setMaxLines(3);
            body.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, -2);
            bodyLp.topMargin = dp(4);
            card.addView(body, bodyLp);
        }
    }

    // ---------------------------------------------------------------- tab 2: timeline

    private void renderTimeline() {
        boolean hasSnap = snap != null;
        JSONObject bundle = hasSnap ? snap.bundle : null;
        final List<JSONObject> clips = clipsOf(bundle);
        double duration = bundle == null ? 0.0 : bundle.optDouble("duration_s", 0.0);
        for (int i = 0; i < clips.size(); i += 1) {
            JSONObject c = clips.get(i);
            duration = Math.max(duration, c.optDouble("end_s", 0.0));
        }
        boolean busy = starting || (hasSnap && snap.analyzing);
        String sig = "t|" + hasSnap + "|" + busy + "|" + loading + "|" + clipsHash(clips) + "|" + Math.round(duration)
            + "|" + (callbacks != null && callbacks.canSeek(bvid));
        if (sig.equals(renderedSigs[TAB_TIMELINE])) return;
        renderedSigs[TAB_TIMELINE] = sig;

        timelineBox.removeAllViews();
        if (!hasSnap) {
            addLoadingView(timelineBox, loading ? "正在加载这个视频的 AI 记录…" : "还没有 AI 记录");
            restoreTabScroll(TAB_TIMELINE);
            return;
        }
        if (clips.isEmpty()) {
            if (busy) {
                addStatusLine(timelineBox, "AI 正在生成时间轴…", accent());
                addSkeletonLines(timelineBox, 4);
            } else {
                addEmptyState(timelineBox, "时间轴会在进阶分析后生成",
                    "有了片段导引后，这里会按时间排好每一段，点一下就能跳转。", true);
            }
            restoreTabScroll(TAB_TIMELINE);
            return;
        }

        LinearLayout summary = new LinearLayout(context);
        summary.setOrientation(HORIZONTAL);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        TextView count = new TextView(context);
        count.setText("共 " + clips.size() + " 段 · 总时长 " + fmt(duration));
        count.setTextColor(dim());
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f);
        count.setTypeface(NativeTheme.bodyTypeface());
        summary.addView(count, new LinearLayout.LayoutParams(0, -2, 1f));
        if (callbacks != null && callbacks.canSeek(bvid)) {
            TextView hint = new TextView(context);
            hint.setText("点击片段跳转");
            hint.setTextColor(accent());
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            hint.setTypeface(NativeTheme.titleTypeface());
            summary.addView(hint, new LinearLayout.LayoutParams(-2, -2));
        }
        timelineBox.addView(summary, new LinearLayout.LayoutParams(-1, -2));

        // proportional track bar
        LinearLayout track = new LinearLayout(context);
        track.setOrientation(HORIZONTAL);
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(-1, dp(9));
        trackLp.topMargin = dp(9);
        trackLp.bottomMargin = dp(6);
        timelineBox.addView(track, trackLp);
        int[] palette = timelinePalette();
        double total = Math.max(1.0, duration);
        for (int i = 0; i < clips.size(); i += 1) {
            JSONObject c = clips.get(i);
            double len = Math.max(0.6, c.optDouble("end_s", 0.0) - c.optDouble("start_s", 0.0));
            View seg = new View(context);
            seg.setBackground(NativeTheme.rounded(palette[i % palette.length], dp(3)));
            LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(0, dp(7), (float) (len / total));
            segLp.leftMargin = dp(1);
            segLp.rightMargin = dp(1);
            segLp.gravity = Gravity.CENTER_VERTICAL;
            track.addView(seg, segLp);
        }

        for (int i = 0; i < clips.size(); i += 1) {
            final JSONObject c = clips.get(i);
            final double start = c.optDouble("start_s", 0.0);
            double end = c.optDouble("end_s", start);
            String title = safe(c.optString("title", "")).trim();
            if (title.isEmpty()) title = "重点片段";
            String reason = safe(c.optString("reason", "")).trim();
            final int color = palette[i % palette.length];

            LinearLayout row = new LinearLayout(context);
            row.setOrientation(HORIZONTAL);
            row.setPadding(0, dp(7), 0, dp(7));
            if (callbacks != null && callbacks.canSeek(bvid)) {
                row.setClickable(true);
                row.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Haptics.tap(v);
                        if (callbacks != null) callbacks.onSeekRequested(bvid, start);
                    }
                });
            }
            timelineBox.addView(row, new LinearLayout.LayoutParams(-1, -2));

            TextView timeLabel = new TextView(context);
            timeLabel.setText(fmt(start));
            timeLabel.setTextColor(dim());
            timeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.6f);
            timeLabel.setTypeface(NativeTheme.numberTypeface());
            timeLabel.setSingleLine(true);
            timeLabel.setPadding(0, dp(3), 0, 0);
            row.addView(timeLabel, new LinearLayout.LayoutParams(dp(40), -2));

            FrameLayout dotWrap = new FrameLayout(context);
            View dot = new View(context);
            dot.setBackground(NativeTheme.circle(color));
            FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(8), dp(8), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            dotLp.topMargin = dp(6);
            dotWrap.addView(dot, dotLp);
            row.addView(dotWrap, new LinearLayout.LayoutParams(dp(16), dp(22)));

            LinearLayout card = new LinearLayout(context);
            card.setOrientation(VERTICAL);
            card.setPadding(dp(11), dp(9), dp(11), dp(9));
            card.setBackground(NativeTheme.rounded(card2(), dp(12)));
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0, -2, 1f);
            row.addView(card, cardLp);

            LinearLayout head = new LinearLayout(context);
            head.setOrientation(VERTICAL);
            TextView titleView = new TextView(context);
            titleView.setText(title);
            titleView.setTextColor(NativeTheme.foreground(context));
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f);
            titleView.setTypeface(NativeTheme.titleTypeface());
            titleView.setMaxLines(2);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            head.addView(titleView, new LinearLayout.LayoutParams(-1, -2));
            TextView range = new TextView(context);
            range.setText(fmt(start) + " – " + fmt(end));
            range.setTextColor(faint());
            range.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.8f);
            range.setTypeface(NativeTheme.numberTypeface());
            LinearLayout.LayoutParams rangeLp = new LinearLayout.LayoutParams(-1, -2);
            rangeLp.topMargin = dp(2);
            head.addView(range, rangeLp);
            card.addView(head, new LinearLayout.LayoutParams(-1, -2));

            if (!reason.isEmpty()) {
                TextView body = new TextView(context);
                body.setText(reason);
                body.setTextColor(dim());
                body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
                body.setTypeface(NativeTheme.bodyTypeface());
                applyLineHeight(body, 11.2f, 1.55f);
                body.setMaxLines(3);
                body.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, -2);
                bodyLp.topMargin = dp(5);
                card.addView(body, bodyLp);
            }
        }
        restoreTabScroll(TAB_TIMELINE);
    }

    private int[] timelinePalette() {
        if (dark()) {
            return new int[]{0xFF8AA7FF, 0xFFA895FF, 0xFFF2C14E, 0xFF6AD3A2, 0xFFFF8A70};
        }
        return new int[]{0xFF2F5BEA, 0xFF7A5AF8, 0xFFC98A12, 0xFF2D8761, 0xFFE2553D};
    }

    // ---------------------------------------------------------------- tab 3: ask

    private static boolean isAskEntry(AgentModels.Step s) {
        if (s == null || s.kind == null) return false;
        String id = s.id == null ? "" : s.id;
        if ("user".equals(s.kind)) return id.startsWith("side-user-");
        if ("assistant".equals(s.kind)) return id.startsWith("side-reply-");
        return isProcessKind(s.kind) && id.startsWith("side-follow-");
    }

    private List<AgentModels.Step> askEntries() {
        List<AgentModels.Step> out = new ArrayList<>();
        if (snap == null || snap.chat == null || snap.chat.steps == null) return out;
        for (int i = 0; i < snap.chat.steps.size(); i += 1) {
            AgentModels.Step s = snap.chat.steps.get(i);
            if (isAskEntry(s)) out.add(s);
        }
        return out;
    }

    private void renderAsk() {
        boolean hasSnap = snap != null;
        JSONObject bundle = hasSnap ? snap.bundle : null;
        List<AgentModels.Step> entries = askEntries();
        boolean busy = starting || (hasSnap && snap.analyzing);
        boolean canAsk = bundle != null;
        StringBuilder esig = new StringBuilder();
        for (int i = 0; i < entries.size(); i += 1) {
            AgentModels.Step s = entries.get(i);
            esig.append(stepHash(s)).append(':').append(s.kind).append(',');
        }
        String sig = "q|" + hasSnap + "|" + busy + "|" + sending + "|" + starting + "|" + loading
            + "|" + canAsk + "|" + esig;
        if (sig.equals(renderedSigs[TAB_ASK])) return;
        renderedSigs[TAB_ASK] = sig;

        if (askScroll != null && askScroll.getHeight() > 0) {
            if (!askScroll.canScrollVertically(1)) askAtBottom = true;
            else if (!askAtBottom) scrollY[TAB_ASK] = askScroll.getScrollY();
        }
        askBox.removeAllViews();
        if (!hasSnap) {
            addLoadingView(askBox, loading ? "正在加载这个视频的 AI 记录…" : "还没有 AI 记录");
            updateAskComposer(busy, canAsk);
            restoreAskScroll();
            return;
        }
        if (entries.isEmpty()) {
            addAskEmptyState();
        } else {
            for (int i = 0; i < entries.size(); i += 1) {
                AgentModels.Step step = entries.get(i);
                String kind = safe(step.kind);
                String id = safe(step.id);
                if ("user".equals(kind)) {
                    addUserQuestion(step, i == 0);
                } else if ("assistant".equals(kind) && id.startsWith("side-reply-")) {
                    addAssistantAnswer(step, false);
                } else {
                    addProcessCard(askBox, step, false);
                }
            }
        }
        updateAskComposer(busy, canAsk);
        restoreAskScroll();
    }

    private void updateAskComposer(boolean busy, boolean canAsk) {
        if (askPending != null) {
            if (busy) {
                askPending.setVisibility(VISIBLE);
                askPending.setText("视频分析进行中 · 完成后会自动回答排队的提问");
            } else {
                askPending.setVisibility(GONE);
            }
        }
        if (askInput != null) {
            askInput.setEnabled(canAsk);
            askInput.setTextColor(NativeTheme.foreground(context));
            askInput.setHint(canAsk ? "问这个视频的任何问题…" : "AI 分析完成后可以提问");
        }
        if (askSend != null) {
            askSend.setAlpha((canAsk && !sending) ? 1f : 0.45f);
        }
    }

    private void restoreAskScroll() {
        final boolean toBottom = askAtBottom;
        askScroll.post(new Runnable() {
            @Override
            public void run() {
                if (killed) return;
                if (toBottom) askScroll.fullScroll(View.FOCUS_DOWN);
                else askScroll.scrollTo(0, Math.min(scrollY[TAB_ASK], Math.max(0, askBox.getHeight() - askScroll.getHeight())));
            }
        });
    }

    private void addAskEmptyState() {
        LinearLayout wrap = new LinearLayout(context);
        wrap.setOrientation(VERTICAL);
        wrap.setPadding(0, dp(8), 0, dp(6));
        TextView kicker = new TextView(context);
        kicker.setText("✦ AI 问话");
        kicker.setTextColor(accent());
        kicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        kicker.setTypeface(NativeTheme.titleTypeface());
        wrap.addView(kicker, new LinearLayout.LayoutParams(-1, -2));
        TextView title = new TextView(context);
        title.setText("向这个视频提问");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        title.setTypeface(NativeTheme.titleTypeface());
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-1, -2);
        titleLp.topMargin = dp(7);
        wrap.addView(title, titleLp);
        TextView desc = new TextView(context);
        desc.setText("AI 会带着这个视频的完整上下文回答，所有问答都留在这条视频的记录里。");
        desc.setTextColor(dim());
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        desc.setTypeface(NativeTheme.bodyTypeface());
        applyLineHeight(desc, 12f, 1.65f);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(-1, -2);
        descLp.topMargin = dp(6);
        wrap.addView(desc, descLp);
        String[] suggestions = {"这个视频讲了什么？", "最精彩的是哪一段？", "帮我总结核心观点"};
        for (int i = 0; i < suggestions.length; i += 1) {
            final String q = suggestions[i];
            TextView chip = new TextView(context);
            chip.setText(q);
            chip.setTextColor(NativeTheme.foreground(context));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
            chip.setTypeface(NativeTheme.bodyTypeface());
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(12), 0, dp(12), 0);
            GradientDrawable bg = NativeTheme.rounded(card2(), dp(12));
            bg.setStroke(Math.max(1, dp(0.6f)), NativeTheme.hairline(context));
            chip.setBackground(bg);
            chip.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tap(v);
                    sendAskText(q);
                }
            });
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-1, dp(38));
            chipLp.topMargin = dp(i == 0 ? 14 : 8);
            wrap.addView(chip, chipLp);
        }
        askBox.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addUserQuestion(AgentModels.Step step, boolean first) {
        LinearLayout wrap = new LinearLayout(context);
        wrap.setOrientation(VERTICAL);
        wrap.setGravity(Gravity.END);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(-1, -2);
        wrapLp.bottomMargin = dp(11);
        if (!first) wrapLp.topMargin = dp(3);
        askBox.addView(wrap, wrapLp);

        if (step.images != null && !step.images.isEmpty()) {
            AgentStore store = null;
            AgentEngine eng = callbacks == null ? null : callbacks.engine();
            if (eng != null) store = eng.storeRef();
            if (store != null) {
                for (int i = 0; i < step.images.size(); i += 1) {
                    AgentModels.ImageRef ref = step.images.get(i);
                    if (ref == null) continue;
                    File file = store.imageFile(chatId, ref);
                    if (file == null || !file.exists()) continue;
                    ImageView image = new ImageView(context);
                    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    GradientDrawable bg = NativeTheme.rounded(dark() ? 0xFF24262D : 0xFFEDE8DF, dp(11));
                    bg.setStroke(Math.max(1, dp(1.2f)), dark() ? 0x998AA7FF : 0x882F5BEA);
                    image.setBackground(bg);
                    image.setClipToOutline(true);
                    Glide.with(context).load(file).centerCrop().into(image);
                    LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(dp(156), dp(56));
                    imgLp.gravity = Gravity.END;
                    imgLp.bottomMargin = dp(6);
                    wrap.addView(image, imgLp);
                }
            }
        }
        String text = nonEmpty(step.thinking, step.detail).trim();
        if (!text.isEmpty()) {
            TextView bubble = new TextView(context);
            bubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f);
            bubble.setLineSpacing(dp(2f), 1.35f);
            bubble.setTextColor(dark() ? 0xFFDDE5FF : 0xFF1A2440);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(dark() ? 0xFF263254 : 0xFFE8ECFF);
            float r = dp(16);
            bg.setCornerRadii(new float[]{r, r, r, r, dp(4), dp(4), r, r});
            bubble.setBackground(bg);
            bubble.setPadding(dp(12), dp(9), dp(12), dp(9));
            bubble.setText(formatInline(text));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
            bLp.gravity = Gravity.END;
            wrap.addView(bubble, bLp);
        }
    }

    private void addAssistantAnswer(AgentModels.Step step, boolean compact) {
        String text = nonEmpty(step.thinking, step.detail).trim();
        if (text.isEmpty()) return;
        LinearLayout wrap = new LinearLayout(context);
        wrap.setOrientation(VERTICAL);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(-1, -2);
        wrapLp.bottomMargin = dp(12);
        askBox.addView(wrap, wrapLp);
        TextView label = new TextView(context);
        label.setText("✦ AI");
        label.setTextColor(accent());
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        label.setTypeface(NativeTheme.titleTypeface());
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-1, -2);
        labelLp.bottomMargin = dp(5);
        wrap.addView(label, labelLp);
        TextView card = new TextView(context);
        GradientDrawable bg = NativeTheme.rounded(NativeTheme.card(context), dp(16));
        bg.setStroke(Math.max(1, dp(0.7f)), NativeTheme.hairline(context));
        card.setBackground(bg);
        card.setPadding(dp(12), dp(11), dp(12), dp(11));
        card.setTextColor(dim());
        card.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        card.setLineSpacing(dp(2.2f), 1.25f);
        card.setText(formatMarkdown(text));
        wrap.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    private void sendAskFromInput() {
        if (askInput == null) return;
        String text = askInput.getText() == null ? "" : askInput.getText().toString().trim();
        if (text.isEmpty()) return;
        if (sendAskText(text)) askInput.setText("");
    }

    private boolean sendAskText(String text) {
        String q = text == null ? "" : text.trim();
        if (q.isEmpty()) return false;
        if (sending) return false;
        AgentEngine eng = callbacks == null ? null : callbacks.engine();
        if (eng == null || eng.sidebar() == null) return false;
        if (snap == null || snap.bundle == null) {
            Toast.makeText(context, "视频分析完成后才能提问", Toast.LENGTH_SHORT).show();
            return false;
        }
        final String id = bvid;
        final String question = q;
        sending = true;
        hideKeyboard();
        updateAskComposer(snap != null && snap.analyzing, true);
        askSend.setAlpha(0.45f);
        actionPool.execute(new Runnable() {
            @Override
            public void run() {
                String failure = "";
                try {
                    AgentEngine eng2 = callbacks == null ? null : callbacks.engine();
                    if (eng2 == null || eng2.sidebar() == null) throw new Exception("AI 暂不可用");
                    eng2.sidebar().say(id, question);
                } catch (Throwable error) {
                    failure = AgentEngine.messageOf(error);
                }
                final String error = failure;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (killed) return;
                        sending = false;
                        if (!error.isEmpty()) {
                            Toast.makeText(context, error, Toast.LENGTH_SHORT).show();
                        }
                        askAtBottom = true;
                        renderedSigs[TAB_ASK] = "";
                        if (bound) {
                            renderActiveTab();
                            renderHeader();
                            schedulePoll(0);
                        }
                    }
                });
            }
        });
        return true;
    }

    // ---------------------------------------------------------------- shared UI helpers

    private void addSectionHeader(LinearLayout box, String title, String right, boolean hasPrior) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.BOTTOM);
        row.setBaselineAligned(true);
        TextView t = new TextView(context);
        t.setText(title);
        t.setTextColor(NativeTheme.foreground(context));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        t.setTypeface(NativeTheme.titleTypeface());
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        String r = right == null ? "" : right.trim();
        if (!r.isEmpty()) {
            TextView rt = new TextView(context);
            rt.setText(r);
            rt.setTextColor(faint());
            rt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.3f);
            rt.setTypeface(NativeTheme.bodyTypeface());
            rt.setSingleLine(true);
            rt.setEllipsize(TextUtils.TruncateAt.END);
            rt.setMaxWidth(dp(190));
            rt.setGravity(Gravity.END);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
            rlp.leftMargin = dp(8);
            row.addView(rt, rlp);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(hasPrior ? 18 : 4);
        lp.bottomMargin = dp(9);
        box.addView(row, lp);
    }

    private void addStatusLine(LinearLayout box, String text, int color) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
        tv.setTypeface(NativeTheme.titleTypeface());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        box.addView(tv, lp);
    }

    private void addWarningCard(LinearLayout box, String warning) {
        TextView tv = new TextView(context);
        tv.setText(warning);
        tv.setTextColor(danger());
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
        tv.setTypeface(NativeTheme.bodyTypeface());
        tv.setLineSpacing(dp(1.2f), 1.3f);
        tv.setPadding(dp(11), dp(8), dp(11), dp(8));
        GradientDrawable bg = NativeTheme.rounded(dark() ? 0x26E5484D : 0x12E5484D, dp(10));
        tv.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(11);
        box.addView(tv, lp);
    }

    private void addLoadingView(LinearLayout box, String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(dim());
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        tv.setTypeface(NativeTheme.bodyTypeface());
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dp(42), 0, dp(18));
        box.addView(tv, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addSkeletonLines(LinearLayout box, int count) {
        for (int i = 0; i < count; i += 1) {
            View line = new View(context);
            line.setBackground(NativeTheme.rounded(card2(), dp(5)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(11));
            lp.topMargin = dp(i == 0 ? 2 : 10);
            if (i == count - 1) lp.rightMargin = dp(90);
            else if (i == 0) lp.rightMargin = dp(28);
            box.addView(line, lp);
        }
    }

    private void addEmptyState(LinearLayout box, String title, String desc, boolean showStart) {
        LinearLayout wrap = new LinearLayout(context);
        wrap.setOrientation(VERTICAL);
        wrap.setPadding(0, dp(10), 0, 0);
        TextView t = new TextView(context);
        t.setText(title);
        t.setTextColor(NativeTheme.foreground(context));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        t.setTypeface(NativeTheme.titleTypeface());
        wrap.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView d = new TextView(context);
        d.setText(desc);
        d.setTextColor(dim());
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        d.setTypeface(NativeTheme.bodyTypeface());
        applyLineHeight(d, 11.8f, 1.65f);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
        dLp.topMargin = dp(6);
        wrap.addView(d, dLp);
        boolean canStart = showStart && !(snap != null && snap.analyzing) && !starting && callbacks != null && callbacks.engine() != null;
        if (canStart) {
            TextView btn = new TextView(context);
            btn.setText(starting ? "正在开始分析…" : "开始分析");
            btn.setTextColor(accent());
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            btn.setTypeface(NativeTheme.titleTypeface());
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(dp(14), 0, dp(14), 0);
            GradientDrawable bg = NativeTheme.rounded(accentSoft(), dp(15));
            bg.setStroke(Math.max(1, dp(0.7f)), dark() ? 0x558AA7FF : 0x332F5BEA);
            btn.setBackground(bg);
            btn.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tap(v);
                    startAnalyze(false);
                }
            });
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, dp(34));
            bLp.topMargin = dp(14);
            wrap.addView(btn, bLp);
        }
        box.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
    }

    private void startAnalyze(final boolean force) {
        if (starting) return;
        AgentEngine eng = callbacks == null ? null : callbacks.engine();
        if (eng == null || eng.sidebar() == null) return;
        final String id = bvid;
        starting = true;
        renderHeader();
        renderedSigs[0] = "";
        renderedSigs[1] = "";
        renderedSigs[2] = "";
        renderedSigs[3] = "";
        renderActiveTab();
        actionPool.execute(new Runnable() {
            @Override
            public void run() {
                String failure = "";
                try {
                    AgentEngine eng2 = callbacks == null ? null : callbacks.engine();
                    if (eng2 == null || eng2.sidebar() == null) throw new Exception("AI 暂不可用");
                    eng2.sidebar().analyze(id, force);
                } catch (Throwable error) {
                    failure = AgentEngine.messageOf(error);
                }
                final String error = failure;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (killed) return;
                        starting = false;
                        if (!error.isEmpty()) {
                            Toast.makeText(context, error, Toast.LENGTH_SHORT).show();
                        }
                        if (bound) {
                            renderedSigs[TAB_ADVANCED] = "";
                            renderedSigs[TAB_OVERVIEW] = "";
                            renderedSigs[TAB_TIMELINE] = "";
                            renderHeader();
                            renderActiveTab();
                            schedulePoll(0);
                        }
                    }
                });
            }
        });
    }

    private void restoreTabScroll(int index) {
        final ScrollView scroll = scrollViews[index];
        if (scroll == null) return;
        final int y = scrollY[index];
        scroll.post(new Runnable() {
            @Override
            public void run() {
                if (killed) return;
                scroll.scrollTo(0, y);
            }
        });
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            View focus = findFocus();
            if (imm != null && focus != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        } catch (Throwable ignored) {
        }
    }

    // ---------------------------------------------------------------- data helpers

    private static List<JSONObject> clipsOf(JSONObject bundle) {
        List<JSONObject> out = new ArrayList<>();
        if (bundle == null) return out;
        JSONArray arr = bundle.optJSONArray("clips");
        if (arr == null) arr = bundle.optJSONArray("highlights");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i += 1) {
            JSONObject item = arr.optJSONObject(i);
            if (item != null) out.add(item);
        }
        Collections.sort(out, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) {
                return Double.compare(a.optDouble("start_s", 0.0), b.optDouble("start_s", 0.0));
            }
        });
        return out;
    }

    private static int clipsHash(List<JSONObject> clips) {
        if (clips == null) return 0;
        int h = 17;
        for (int i = 0; i < clips.size(); i += 1) {
            JSONObject c = clips.get(i);
            if (c == null) continue;
            h = 31 * h + safe(c.optString("title", "")).hashCode();
            h = 31 * h + safe(c.optString("reason", "")).hashCode();
            h = 31 * h + Double.valueOf(c.optDouble("start_s", 0.0)).hashCode();
            h = 31 * h + Double.valueOf(c.optDouble("end_s", 0.0)).hashCode();
        }
        return h;
    }

    private static int stepHash(AgentModels.Step s) {
        if (s == null) return 0;
        int h = 17;
        h = 31 * h + safe(s.id).hashCode();
        h = 31 * h + safe(s.kind).hashCode();
        h = 31 * h + safe(s.state).hashCode();
        h = 31 * h + safe(s.title).hashCode();
        h = 31 * h + safe(s.meta).hashCode();
        h = 31 * h + safe(s.tool).hashCode();
        h = 31 * h + safe(s.detail).hashCode();
        h = 31 * h + safe(s.thinking).hashCode();
        h = 31 * h + safe(s.output).hashCode();
        h = 31 * h + safe(s.arguments).hashCode();
        h = 31 * h + (int) (s.ms ^ (s.ms >>> 32));
        h = 31 * h + (int) (s.tokens ^ (s.tokens >>> 32));
        h = 31 * h + (s.images == null ? 0 : s.images.size());
        return h;
    }

    private static String nonEmpty(String first, String fallback) {
        if (first != null && !first.trim().isEmpty()) return first;
        return fallback == null ? "" : fallback;
    }

    private static String clipText(String text, int max) {
        if (text == null) return "";
        String value = text.trim();
        if (value.length() <= max) return value;
        return value.substring(0, max) + "…";
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String fmt(double seconds) {
        long total = Math.max(0L, Math.round(seconds));
        long m = total / 60;
        long s = total % 60;
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    private int dp(float value) {
        return NativeTheme.dp(context, value);
    }

    private boolean dark() {
        return NativeTheme.isDark(context);
    }

    private int accent() {
        return dark() ? 0xFF8AA7FF : 0xFF2F5BEA;
    }

    private int accentSoft() {
        return dark() ? 0xFF1D2742 : 0xFFE8ECFF;
    }

    private int dim() {
        return NativeTheme.secondary(context);
    }

    private int faint() {
        return NativeTheme.tertiary(context);
    }

    private int card2() {
        return dark() ? 0xFF22242B : 0xFFF4F5F8;
    }

    private int danger() {
        return dark() ? 0xFFFF7F78 : 0xFFD54848;
    }

    private int success() {
        return dark() ? 0xFF6AD3A2 : 0xFF2C8B62;
    }

    private void applyLineHeight(TextView view, float sp, float multiplier) {
        if (view == null) return;
        float sizePx = sp * context.getResources().getDisplayMetrics().scaledDensity;
        android.text.TextPaint paint = view.getPaint();
        android.graphics.Paint.FontMetrics fm = paint.getFontMetrics();
        float natural = fm.descent - fm.ascent;
        float target = sizePx * multiplier;
        float extra = Math.max(0f, target - natural);
        view.setLineSpacing(extra, 1.0f);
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
            if (trimmed.startsWith("```")) continue;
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
                out.setSpan(new ForegroundColorSpan(NativeTheme.foreground(context)), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return out;
    }
}
