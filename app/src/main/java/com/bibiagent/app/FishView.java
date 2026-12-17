package com.bibiagent.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;
import android.text.style.URLSpan;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Full-screen Agent page opened from the bottom tab bar's Agent entry.
 * Mirrors the desktop Agent chat: foldable thinking / tool-call / tool-result /
 * reply blocks, markdown replies, streaming cursor, usage header, quick
 * prompts, saved history and OpenCode Go settings.
 */
final class FishView extends FrameLayout {
    interface Host {
        void onClose();

        void onOpenVideo(VideoItem item);
    }

    private static final int COLOR_OK = 0xFF30A46C;
    private static final int COLOR_ERR = 0xFFE5484D;
    private static final int COLOR_WARN = 0xFFD97706;
    private static final int COLOR_TOOL_CALL = 0xFFC08A3E;

    /** Inline markdown spans: bold, strikethrough, code, links and italics. */
    private static final Pattern INLINE_MARKDOWN = Pattern.compile(
        "\\*\\*([^*\\n]+)\\*\\*|__([^_\\n]+)__|~~([^~\\n]+)~~|`([^`\\n]+)`"
            + "|\\[([^\\]\\n]*)\\]\\(([^)\\s]+)\\)"
            + "|(?<![A-Za-z0-9])\\*([^*\\n]+)\\*|(?<![A-Za-z0-9])_([^_\\n]+)_(?![A-Za-z0-9])");

    private static final String[] QUICK_LABELS = {"今日推荐", "全站排行", "稍后再看", "我的动态", "整理收藏夹"};
    private static final String[] QUICK_PROMPTS = {
        "从首页推荐里挑 3 个值得看的视频，各给一句话理由。",
        "看看全站排行榜，挑 3 个值得看的视频。",
        "看看我的稍后再看，按值得看的顺序排列。",
        "看看我关注的人最近发了什么。",
        "帮我审计收藏夹：列出分类和数量，找出重复、失效和长期未分类的视频，先给我整理方案，不要执行。"
    };

    private final Context context;
    private final AgentEngine engine;
    private final Host host;
    private final CookieStore cookies;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final int headerHeight;
    private final int navBarHeight;

    // Root children
    private final LinearLayout column;
    private final ScrollView threadScroll;
    private final LinearLayout threadStack;
    private final LinearLayout composerWrap;
    private final TextView sendButton;
    private final EditText composer;
    private final View headerBar;
    private TextView usageView;

    // Pages / overlays
    private FrameLayout historyPage;
    private LinearLayout historyList;
    private TextView historySummary;
    private TextView historyClearButton;
    private String clearConfirmArmed = "";
    private final FrameLayout settingsOverlay;
    private EditText settingsKey;
    private EditText settingsModel;
    private View lightbox;
    private PopupWindow quickMenu;

    // Rendering state
    private final Map<String, RowHolder> rows = new HashMap<>();
    // Fold keys: "r:<turn>" top-level reply, "t:<turn>" thinking/tool section,
    // and plain error step ids. Replies are auto-folded per latest turn.
    private final Set<String> expanded = new HashSet<>();
    private final LruCache<String, Bitmap> bitmaps = new LruCache<>(24);
    private View welcomeView;
    private TextView waitingView;
    private String renderedChatId = "";
    private String latestReplyAnchor = "";
    private boolean historyOpen;
    private boolean stick = true;
    private boolean renderScheduled;
    private boolean destroyed;
    private AgentModels.Chat historySnapshotChat;
    private String deleteConfirmId = "";
    private Runnable deleteConfirmReset;

    // ---- video card markdown (```video ... ```) ----
    private static final Pattern BVID_PATTERN = Pattern.compile("BV[0-9A-Za-z]{10}");
    private final Map<String, VideoItem> cardCache = new HashMap<>();
    private final Set<String> loadingCards = new HashSet<>();
    private final Set<String> failedCards = new HashSet<>();
    private int cardVersion;
    private final ExecutorService cardPool = Executors.newFixedThreadPool(2, new ThreadFactory() {
        @Override
        public Thread newThread(Runnable task) {
            Thread thread = new Thread(task, "bibiagent-video-card");
            thread.setDaemon(true);
            return thread;
        }
    });

    private static final class RowHolder {
        View view;
        String signature;
    }

    private static final class RenderItem {
        String key = "";
        String kind = "";
        String anchor = "";
        AgentModels.Step step;
        final List<AgentModels.Step> steps = new ArrayList<>();
    }

    /** Small filled circle used for header / fold status dots. */
    private static final class DotView extends View {
        int color = 0xFF888888;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float radius;

        DotView(Context context, float radiusDp) {
            super(context);
            radius = NativeTheme.dp(context, radiusDp);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setDotColor(int value) {
            if (color != value) {
                color = value;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            paint.setColor(color);
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, radius, paint);
        }
    }

    FishView(Context context, CookieStore cookies, BiliApi api, BiliExtras extras, Host host) {
        super(context);
        this.context = context;
        this.host = host;
        this.cookies = cookies;
        this.prefs = context.getSharedPreferences("bibiagent_native_ui", 0);
        setBackgroundColor(NativeTheme.background(context));
        setClickable(true);
        int topInset = TopBlur.insetTop(this);
        this.headerHeight = topInset + dp(52);
        this.navBarHeight = navBar();
        this.engine = new AgentEngine(context, cookies, api, extras);
        this.engine.setListener(new AgentEngine.Listener() {
            @Override
            public void onAgentChanged() {
                scheduleRender();
            }

            @Override
            public void onChatsChanged() {
                if (historyOpen) scheduleRender();
            }

            @Override
            public void onToast(String message, boolean error) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!destroyed) Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });

        // ---- column: top spacer + thread + composer ----
        this.column = new LinearLayout(context);
        this.column.setOrientation(LinearLayout.VERTICAL);
        this.column.setBackgroundColor(NativeTheme.background(context));
        addView(column, new FrameLayout.LayoutParams(-1, -1));
        View spacer = new View(context);
        column.addView(spacer, new LinearLayout.LayoutParams(-1, headerHeight));

        this.threadScroll = new ScrollView(context);
        threadScroll.setClipToPadding(false);
        threadScroll.setFillViewport(true);
        threadScroll.setVerticalScrollBarEnabled(false);
        threadScroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        this.threadStack = new LinearLayout(context);
        threadStack.setOrientation(LinearLayout.VERTICAL);
        threadStack.setPadding(dp(14), dp(8), dp(14), dp(24));
        threadScroll.addView(threadStack, new FrameLayout.LayoutParams(-1, -2));
        threadScroll.setOnScrollChangeListener(new OnScrollChangeListener() {
            @Override
            public void onScrollChange(View view, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                stick = !threadScroll.canScrollVertically(1);
            }
        });
        column.addView(threadScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        // ---- composer ----
        this.composerWrap = new LinearLayout(context);
        composerWrap.setOrientation(LinearLayout.VERTICAL);
        composerWrap.setBackground(NativeTheme.glassHeader(context));
        column.addView(composerWrap, new LinearLayout.LayoutParams(-1, -2));
        View hairline = new View(context);
        hairline.setBackgroundColor(NativeTheme.hairline(context));
        composerWrap.addView(hairline, new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f))));
        LinearLayout composerRow = new LinearLayout(context);
        composerRow.setOrientation(LinearLayout.HORIZONTAL);
        composerRow.setGravity(Gravity.BOTTOM | Gravity.CENTER_VERTICAL);
        composerRow.setPadding(dp(10), dp(8), dp(10), dp(8) + navBarHeight);
        composerWrap.addView(composerRow, new LinearLayout.LayoutParams(-1, -2));

        TextView plus = new TextView(context);
        plus.setText("+");
        plus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        plus.setTextColor(NativeTheme.foreground(context));
        plus.setTypeface(NativeTheme.bodyTypeface());
        plus.setGravity(Gravity.CENTER);
        plus.setBackground(NativeTheme.rounded(NativeTheme.inputGlass(context), dp(19)));
        plus.setContentDescription("快捷功能");
        plus.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                showQuickMenu(view);
            }
        });
        LinearLayout.LayoutParams plusParams = new LinearLayout.LayoutParams(dp(38), dp(38));
        plusParams.rightMargin = dp(8);
        composerRow.addView(plus, plusParams);

        this.composer = new EditText(context);
        composer.setHint("给 AI 发消息…");
        composer.setHintTextColor(NativeTheme.tertiary(context));
        composer.setTextColor(NativeTheme.foreground(context));
        composer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        composer.setTypeface(NativeTheme.bodyTypeface());
        composer.setSingleLine(false);
        composer.setMaxLines(5);
        composer.setMinHeight(dp(38));
        composer.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        composer.setPadding(dp(12), dp(8), dp(12), dp(8));
        composer.setBackground(NativeTheme.rounded(NativeTheme.inputGlass(context), dp(19)));
        composer.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        composer.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateComposerButton();
            }
        });
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(0, -2, 1f);
        composerRow.addView(composer, inputParams);

        this.sendButton = new TextView(context);
        sendButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        sendButton.setTypeface(NativeTheme.titleTypeface());
        sendButton.setTextColor(0xFFFFFFFF);
        sendButton.setGravity(Gravity.CENTER);
        sendButton.setBackground(NativeTheme.rounded(NativeTheme.navBlue(context), dp(20)));
        sendButton.setContentDescription("发送");
        sendButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                if (engine.isBusy()) {
                    engine.cancel();
                } else {
                    sendCurrent();
                }
            }
        });
        LinearLayout.LayoutParams sendParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        sendParams.leftMargin = dp(8);
        composerRow.addView(sendButton, sendParams);

        // ---- header ----
        this.headerBar = buildHeader(topInset);
        addView(headerBar, new FrameLayout.LayoutParams(-1, headerHeight));

        // ---- settings overlay ----
        this.settingsOverlay = buildSettingsOverlay();
        settingsOverlay.setVisibility(GONE);
        addView(settingsOverlay, new FrameLayout.LayoutParams(-1, -1));

        updateComposerButton();
        scheduleRender();
    }

    private View buildHeader(int topInset) {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(NativeTheme.glassHeader(context));
        bar.setPadding(0, topInset, 0, 0);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(6), 0);
        bar.addView(row, new LinearLayout.LayoutParams(-1, dp(52)));

        this.usageView = new TextView(context);
        usageView.setTextColor(NativeTheme.secondary(context));
        usageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        usageView.setTypeface(NativeTheme.bodyTypeface());
        usageView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        usageView.setSingleLine(true);
        usageView.setEllipsize(TextUtils.TruncateAt.END);
        usageView.setPadding(0, 0, dp(4), 0);
        usageView.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                AgentModels.Snapshot snap = engine.snapshot();
                long in = snap.tokensIn;
                long out = snap.tokensOut;
                long cached = snap.tokensCached;
                String detail = "输入 " + in + "（缓存命中 " + cached + " / 未命中 " + Math.max(0, in - cached)
                    + "）\n输出 " + out + " · 合计 " + (in + out) + " tokens\n用时 "
                    + AgentModels.usageDuration(snap.modelMs)
                    + "（模型调用累计）\n按 DeepSeek V4.1 Flash 官网价（峰/闲）估算 ¥"
                    + String.format(Locale.US, "%.4f", snap.costCny) + "，未扣法定节假日。";
                Toast.makeText(context, detail, Toast.LENGTH_LONG).show();
            }
        });
        row.addView(usageView, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageButton history = iconButton(R.drawable.ic_nav_history, "历史记录", new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                openHistory();
            }
        });
        row.addView(history, new LinearLayout.LayoutParams(dp(38), dp(38)));

        ImageButton newChat = iconButton(android.R.drawable.ic_input_add, "新对话", new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                if (engine.isBusy()) {
                    Toast.makeText(context, "AI 正在回复，等它说完", Toast.LENGTH_SHORT).show();
                    return;
                }
                engine.newChat();
                stick = true;
                closeHistory();
            }
        });
        row.addView(newChat, new LinearLayout.LayoutParams(dp(38), dp(38)));

        ImageButton settings = iconButton(R.drawable.ic_nav_settings, "AI 设置", new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                showSettings();
            }
        });
        row.addView(settings, new LinearLayout.LayoutParams(dp(38), dp(38)));
        return bar;
    }

    private ImageButton iconButton(int resId, String description, OnClickListener listener) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(resId);
        button.setColorFilter(NativeTheme.foreground(context));
        button.setBackgroundColor(0);
        button.setPadding(dp(9), dp(9), dp(9), dp(9));
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        button.setContentDescription(description);
        button.setOnClickListener(listener);
        return button;
    }

    private FrameLayout buildSettingsOverlay() {
        FrameLayout overlay = new FrameLayout(context);
        overlay.setBackgroundColor(0xB3000000);
        overlay.setClickable(true);
        overlay.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                hideSettings();
            }
        });
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(NativeTheme.glassPanel(context, dp(20)));
        card.setPadding(dp(20), dp(18), dp(20), dp(16));
        card.setClickable(true);
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(-1, -2);
        cardParams.gravity = Gravity.CENTER;
        cardParams.leftMargin = dp(24);
        cardParams.rightMargin = dp(24);
        overlay.addView(card, cardParams);

        TextView title = new TextView(context);
        title.setText("Agent 设置");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        title.setTypeface(NativeTheme.titleTypeface());
        card.addView(title);

        TextView hint = new TextView(context);
        hint.setText("使用 OpenCode Go 网关，默认模型 deepseek-v4.1-flash。API Key 只保存在本机设置里。");
        hint.setTextColor(NativeTheme.secondary(context));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        hint.setLineSpacing(dp(2), 1.25f);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
        hintParams.topMargin = dp(6);
        hintParams.bottomMargin = dp(10);
        card.addView(hint, hintParams);

        card.addView(fieldLabel("OpenCode Go API Key"));
        this.settingsKey = new EditText(context);
        settingsKey.setHint("sk-…");
        settingsKey.setHintTextColor(NativeTheme.tertiary(context));
        settingsKey.setTextColor(NativeTheme.foreground(context));
        settingsKey.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        settingsKey.setTypeface(Typeface.MONOSPACE);
        settingsKey.setSingleLine(true);
        settingsKey.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        settingsKey.setPadding(dp(12), dp(9), dp(12), dp(9));
        settingsKey.setBackground(NativeTheme.rounded(NativeTheme.inputGlass(context), dp(14)));
        card.addView(settingsKey, new LinearLayout.LayoutParams(-1, -2));

        TextView modelLabel = fieldLabel("模型");
        card.addView(modelLabel);
        this.settingsModel = new EditText(context);
        settingsModel.setHint(AgentAssets.DEFAULT_MODEL);
        settingsModel.setHintTextColor(NativeTheme.tertiary(context));
        settingsModel.setTextColor(NativeTheme.foreground(context));
        settingsModel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        settingsModel.setTypeface(Typeface.MONOSPACE);
        settingsModel.setSingleLine(true);
        settingsModel.setPadding(dp(12), dp(9), dp(12), dp(9));
        settingsModel.setBackground(NativeTheme.rounded(NativeTheme.inputGlass(context), dp(14)));
        card.addView(settingsModel, new LinearLayout.LayoutParams(-1, -2));

        TextView endpoint = new TextView(context);
        endpoint.setText("接口：https://opencode.ai/zen/go/v1/chat/completions");
        endpoint.setTextColor(NativeTheme.tertiary(context));
        endpoint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        endpoint.setTypeface(Typeface.MONOSPACE);
        endpoint.setTextIsSelectable(true);
        LinearLayout.LayoutParams endpointParams = new LinearLayout.LayoutParams(-1, -2);
        endpointParams.topMargin = dp(10);
        card.addView(endpoint, endpointParams);

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
        actionsParams.topMargin = dp(14);
        card.addView(actions, actionsParams);

        TextView cancel = actionButton("取消", false);
        cancel.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                hideSettings();
            }
        });
        actions.addView(cancel, new LinearLayout.LayoutParams(-2, dp(38)));

        TextView save = actionButton("保存", true);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-2, dp(38));
        saveParams.leftMargin = dp(8);
        save.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                saveSettings();
            }
        });
        actions.addView(save, saveParams);
        return overlay;
    }

    private TextView fieldLabel(String text) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextColor(NativeTheme.secondary(context));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        label.setTypeface(NativeTheme.bodyTypeface());
        label.setPadding(0, dp(8), 0, dp(4));
        return label;
    }

    private TextView actionButton(String text, boolean primary) {
        TextView button = new TextView(context);
        button.setText(text);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        button.setTypeface(NativeTheme.titleTypeface());
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(16), 0, dp(16), 0);
        if (primary) {
            button.setTextColor(0xFFFFFFFF);
            button.setBackground(NativeTheme.rounded(NativeTheme.navBlue(context), dp(19)));
        } else {
            button.setTextColor(NativeTheme.foreground(context));
            button.setBackground(NativeTheme.rounded(NativeTheme.glass(context), dp(19)));
        }
        return button;
    }

    private void showSettings() {
        settingsKey.setText(prefs.getString("ai_key", ""));
        String model = prefs.getString("ai_model", "");
        settingsModel.setText(model.isEmpty() ? AgentAssets.DEFAULT_MODEL : model);
        settingsOverlay.setVisibility(VISIBLE);
        settingsOverlay.bringToFront();
    }

    private void hideSettings() {
        settingsOverlay.setVisibility(GONE);
        try {
            android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(settingsKey.getWindowToken(), 0);
        } catch (Throwable ignored) {
        }
    }

    private void saveSettings() {
        String key = settingsKey.getText().toString().trim();
        String model = settingsModel.getText().toString().trim();
        if (model.isEmpty()) model = AgentAssets.DEFAULT_MODEL;
        prefs.edit()
            .putString("ai_key", key)
            .putString("ai_model", model)
            .putString("ai_endpoint", AgentAssets.OPENCODE_GO_URL)
            .apply();
        hideSettings();
        Toast.makeText(context, key.isEmpty() ? "已保存模型设置（还没有填写 Key）" : "Agent 设置已保存", Toast.LENGTH_SHORT).show();
        if (welcomeView != null && welcomeView.getParent() == threadStack) threadStack.removeView(welcomeView);
        welcomeView = null;
        scheduleRender();
    }

    // ------------------------------------------------------------- composer

    private void updateComposerButton() {
        boolean busy = engine.isBusy();
        if (busy) {
            sendButton.setText("■");
            sendButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            sendButton.setBackground(NativeTheme.rounded(NativeTheme.isDark(context) ? 0xFF3A3A3C : 0xFFD1D1D6, dp(20)));
            sendButton.setTextColor(NativeTheme.isDark(context) ? 0xFFFFFFFF : 0xFF1C1C1E);
            sendButton.setContentDescription("停止");
            sendButton.setEnabled(true);
            sendButton.setAlpha(1f);
        } else {
            sendButton.setText("↑");
            sendButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
            sendButton.setBackground(NativeTheme.rounded(NativeTheme.navBlue(context), dp(20)));
            sendButton.setTextColor(0xFFFFFFFF);
            sendButton.setContentDescription("发送");
            boolean ready = composer.getText().toString().trim().length() > 0;
            sendButton.setEnabled(ready);
            sendButton.setAlpha(ready ? 1f : 0.45f);
        }
    }

    private void sendCurrent() {
        String text = composer.getText().toString().trim();
        if (text.isEmpty() || engine.isBusy()) return;
        if (prefs.getString("ai_key", "").trim().isEmpty()) {
            showSettings();
            Toast.makeText(context, "先填写 OpenCode Go API Key", Toast.LENGTH_SHORT).show();
            return;
        }
        composer.setText("");
        stick = true;
        engine.send(text);
        scheduleRender();
    }

    private void showQuickMenu(View anchor) {
        LinearLayout menu = new LinearLayout(context);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(6), dp(6), dp(6), dp(6));
        menu.setBackground(NativeTheme.rounded(NativeTheme.isDark(context) ? 0xF21C1C1E : 0xF2FFFFFF, dp(14)));
        menu.setElevation(dp(12));
        int width = dp(190);
        for (int i = 0; i < QUICK_LABELS.length; i += 1) {
            final String prompt = QUICK_PROMPTS[i];
            TextView item = new TextView(context);
            item.setText(QUICK_LABELS[i]);
            item.setTextColor(NativeTheme.foreground(context));
            item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            item.setTypeface(NativeTheme.bodyTypeface());
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(12), dp(10), dp(12), dp(10));
            item.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (quickMenu != null) quickMenu.dismiss();
                    if (engine.isBusy()) {
                        Toast.makeText(context, "AI 正在回复，等它说完", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    composer.setText(prompt);
                    composer.setSelection(composer.getText().length());
                    composer.requestFocus();
                }
            });
            menu.addView(item, new LinearLayout.LayoutParams(width - dp(12), -2));
        }
        quickMenu = new PopupWindow(menu, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        quickMenu.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        quickMenu.setOutsideTouchable(true);
        quickMenu.setElevation(dp(12));
        quickMenu.showAtLocation(this, Gravity.BOTTOM | Gravity.START, dp(12), dp(74) + navBarHeight);
    }

    // -------------------------------------------------------------- history

    private void ensureHistoryPage() {
        if (historyPage != null) return;
        FrameLayout page = new FrameLayout(context);
        page.setBackgroundColor(NativeTheme.background(context));
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        page.addView(body, new FrameLayout.LayoutParams(-1, -1));

        ScrollView scroll = new ScrollView(context);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(24));
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout headRow = new LinearLayout(context);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(headRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout headCopy = new LinearLayout(context);
        headCopy.setOrientation(LinearLayout.VERTICAL);
        headRow.addView(headCopy, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView title = new TextView(context);
        title.setText("历史记录");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        title.setTypeface(NativeTheme.titleTypeface());
        headCopy.addView(title);
        TextView subtitle = new TextView(context);
        subtitle.setText("已保存的对话按更新时间排列，点开即可继续聊；也可以删除单个对话或清空全部记录。");
        subtitle.setTextColor(NativeTheme.secondary(context));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subtitle.setLineSpacing(dp(2), 1.25f);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(-1, -2);
        subtitleParams.topMargin = dp(4);
        headCopy.addView(subtitle, subtitleParams);

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-2, -2);
        actionsParams.leftMargin = dp(8);
        headRow.addView(actions, actionsParams);

        TextView refresh = smallPill("刷新");
        refresh.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                if (historyOpen) renderHistory(engine.snapshot());
            }
        });
        actions.addView(refresh, new LinearLayout.LayoutParams(-2, dp(32)));

        TextView newChat = smallPill("新对话");
        LinearLayout.LayoutParams newChatParams = new LinearLayout.LayoutParams(-2, dp(32));
        newChatParams.leftMargin = dp(6);
        newChat.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                if (engine.isBusy()) {
                    Toast.makeText(context, "AI 正在回复，等它说完", Toast.LENGTH_SHORT).show();
                    return;
                }
                engine.newChat();
                stick = true;
                closeHistory();
            }
        });
        actions.addView(newChat, newChatParams);

        this.historyClearButton = smallPill("清空");
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(-2, dp(32));
        clearParams.leftMargin = dp(6);
        historyClearButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                if (engine.isBusy()) {
                    Toast.makeText(context, "AI 正在回复，等它说完", Toast.LENGTH_SHORT).show();
                    return;
                }
                long now = System.currentTimeMillis();
                if (clearConfirmArmed.equals("armed") && now - clearArmedAt < 3200) {
                    clearConfirmArmed = "";
                    engine.clearChats();
                    stick = true;
                    if (historyOpen) renderHistory(engine.snapshot());
                } else {
                    clearConfirmArmed = "armed";
                    clearArmedAt = now;
                    historyClearButton.setText("确认清空");
                    historyClearButton.setTextColor(COLOR_ERR);
                }
            }
        });
        actions.addView(historyClearButton, clearParams);

        this.historySummary = new TextView(context);
        historySummary.setTextColor(NativeTheme.secondary(context));
        historySummary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        historySummary.setLineSpacing(dp(2), 1.2f);
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(-1, -2);
        summaryParams.topMargin = dp(12);
        summaryParams.bottomMargin = dp(6);
        content.addView(historySummary, summaryParams);

        this.historyList = new LinearLayout(context);
        historyList.setOrientation(LinearLayout.VERTICAL);
        content.addView(historyList, new LinearLayout.LayoutParams(-1, -2));

        this.historyPage = page;
        addView(historyPage, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) historyPage.getLayoutParams();
        params.topMargin = headerHeight;
        historyPage.setLayoutParams(params);
        historyPage.setVisibility(GONE);
    }

    private long clearArmedAt = 0;

    private TextView smallPill(String text) {
        TextView pill = new TextView(context);
        pill.setText(text);
        pill.setTextColor(NativeTheme.foreground(context));
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        pill.setTypeface(NativeTheme.bodyTypeface());
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(10), 0, dp(10), 0);
        pill.setBackground(NativeTheme.rounded(NativeTheme.glass(context), dp(16)));
        return pill;
    }

    private void openHistory() {
        ensureHistoryPage();
        historyOpen = true;
        historyPage.setVisibility(VISIBLE);
        historyPage.bringToFront();
        clearConfirmArmed = "";
        deleteConfirmId = "";
        renderHistory(engine.snapshot());
    }

    private void closeHistory() {
        historyOpen = false;
        if (historyPage != null) historyPage.setVisibility(GONE);
        stick = true;
    }

    private String chatTime(long tsSec) {
        if (tsSec <= 0) return "";
        Calendar date = Calendar.getInstance();
        date.setTimeInMillis(tsSec * 1000L);
        Calendar now = Calendar.getInstance();
        boolean sameDay = date.get(Calendar.YEAR) == now.get(Calendar.YEAR)
            && date.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR);
        if (sameDay) {
            return String.format(Locale.US, "%02d:%02d", date.get(Calendar.HOUR_OF_DAY), date.get(Calendar.MINUTE));
        }
        return (date.get(Calendar.MONTH) + 1) + "/" + date.get(Calendar.DAY_OF_MONTH);
    }

    private void renderHistory(AgentModels.Snapshot snap) {
        if (historyList == null) return;
        historySnapshotChat = null;
        List<AgentModels.Chat> chats = engine.listChats();
        historyList.removeAllViews();
        boolean busy = snap.busy;
        if (clearConfirmArmed.isEmpty()) {
            historyClearButton.setText("清空");
            historyClearButton.setTextColor(NativeTheme.foreground(context));
            historyClearButton.setEnabled(!busy && !chats.isEmpty());
            historyClearButton.setAlpha(!busy && !chats.isEmpty() ? 1f : 0.45f);
        } else {
            historyClearButton.setText("确认清空");
            historyClearButton.setTextColor(COLOR_ERR);
            historyClearButton.setEnabled(!busy);
        }
        if (chats.isEmpty()) {
            historySummary.setText("");
            TextView empty = new TextView(context);
            empty.setText("还没有对话记录");
            empty.setTextColor(NativeTheme.secondary(context));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(48), 0, dp(48));
            historyList.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        long totalTokens = 0;
        long totalCost = 0;
        long totalElapsed = 0;
        for (AgentModels.Chat chat : chats) {
            totalTokens += chat.tokensIn + chat.tokensOut;
            totalCost += Math.round(chat.costCny * 10000);
            long span = Math.max(0, chat.updatedAt - chat.createdAt) * 1000L;
            totalElapsed += chat.modelMs > 0 ? chat.modelMs : span;
        }
        historySummary.setText(chats.size() + " 个对话 · 用时 " + AgentModels.usageDuration(totalElapsed)
            + " · " + AgentModels.formatCount(totalTokens) + " tok · ¥"
            + String.format(Locale.US, "%.4f", totalCost / 10000.0));

        for (int i = 0; i < chats.size(); i += 1) {
            final AgentModels.Chat chat = chats.get(i);
            boolean active = chat.id != null && chat.id.equals(snap.chatId);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(2), dp(4), dp(2));

            LinearLayout body = new LinearLayout(context);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(12), dp(10), dp(12), dp(10));
            GradientDrawable bg = NativeTheme.rounded(active
                ? (NativeTheme.isDark(context) ? 0x224C9BFF : 0x1A4C9BFF)
                : NativeTheme.isDark(context) ? 0x0AFFFFFF : 0x05000000, dp(14));
            body.setBackground(bg);
            body.setClickable(true);
            body.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (busy) {
                        Toast.makeText(context, "AI 正在回复，等它说完", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (deleteConfirmId.equals(chat.id)) return;
                    engine.selectChat(chat.id);
                    stick = true;
                    closeHistory();
                }
            });
            LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(0, -2, 1f);
            bodyParams.topMargin = dp(5);
            bodyParams.bottomMargin = dp(5);
            row.addView(body, bodyParams);

            TextView title = new TextView(context);
            title.setText(chat.title == null || chat.title.trim().isEmpty() ? "新对话" : chat.title);
            title.setTextColor(NativeTheme.foreground(context));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            title.setTypeface(NativeTheme.titleTypeface());
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            body.addView(title);

            TextView meta = new TextView(context);
            meta.setText(AgentEngine.messageCount(chat) + " 条 · " + chatTime(chat.updatedAt));
            meta.setTextColor(NativeTheme.secondary(context));
            meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            meta.setTypeface(NativeTheme.bodyTypeface());
            LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(-1, -2);
            metaParams.topMargin = dp(3);
            body.addView(meta, metaParams);

            long elapsed = chat.modelMs > 0 ? chat.modelMs : Math.max(0, chat.updatedAt - chat.createdAt) * 1000L;
            TextView usage = new TextView(context);
            usage.setText(AgentModels.usageDuration(elapsed) + " · "
                + AgentModels.formatCount(chat.tokensIn + chat.tokensOut) + " tok · ¥"
                + String.format(Locale.US, "%.4f", chat.costCny));
            usage.setTextColor(NativeTheme.tertiary(context));
            usage.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            usage.setTypeface(NativeTheme.bodyTypeface());
            LinearLayout.LayoutParams usageParams = new LinearLayout.LayoutParams(-1, -2);
            usageParams.topMargin = dp(3);
            body.addView(usage, usageParams);

            final boolean confirmingDelete = chat.id != null && chat.id.equals(deleteConfirmId);
            TextView delete = new TextView(context);
            delete.setText(confirmingDelete ? "确认" : "删除");
            delete.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            delete.setTypeface(NativeTheme.bodyTypeface());
            delete.setGravity(Gravity.CENTER);
            delete.setTextColor(confirmingDelete ? 0xFFFFFFFF : (busy ? NativeTheme.tertiary(context) : COLOR_ERR));
            delete.setBackground(NativeTheme.rounded(confirmingDelete ? COLOR_ERR : NativeTheme.glass(context), dp(15)));
            delete.setPadding(dp(10), 0, dp(10), 0);
            delete.setEnabled(!busy);
            delete.setAlpha(busy ? 0.5f : 1f);
            delete.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (busy) return;
                    if (chat.id != null && chat.id.equals(deleteConfirmId)) {
                        deleteConfirmId = "";
                        engine.deleteChat(chat.id);
                        if (historyOpen) renderHistory(engine.snapshot());
                        return;
                    }
                    deleteConfirmId = chat.id == null ? "" : chat.id;
                    renderHistory(engine.snapshot());
                    if (deleteConfirmReset != null) main.removeCallbacks(deleteConfirmReset);
                    deleteConfirmReset = new Runnable() {
                        @Override
                        public void run() {
                            if (deleteConfirmId.equals(chat.id)) {
                                deleteConfirmId = "";
                                if (historyOpen) renderHistory(engine.snapshot());
                            }
                        }
                    };
                    main.postDelayed(deleteConfirmReset, 3000L);
                }
            });
            LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(-2, dp(34));
            deleteParams.leftMargin = dp(8);
            row.addView(delete, deleteParams);
            historyList.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    // ------------------------------------------------------------- rendering

    private void scheduleRender() {
        if (destroyed) return;
        if (renderScheduled) return;
        renderScheduled = true;
        main.post(new Runnable() {
            @Override
            public void run() {
                renderScheduled = false;
                if (!destroyed) renderNow();
            }
        });
    }

    private void renderNow() {
        AgentModels.Snapshot snap = engine.snapshot();
        if (!renderedChatId.equals(snap.chatId)) {
            renderedChatId = snap.chatId;
            rows.clear();
            expanded.clear();
            latestReplyAnchor = "";
            welcomeView = null;
            waitingView = null;
            threadStack.removeAllViews();
            stick = true;
        }
        updateHeader(snap);
        updateComposerButton();
        prefetchVideoCards(snap.steps);
        renderSteps(snap);
        if (historyOpen) renderHistory(snap);
    }

    private void updateHeader(AgentModels.Snapshot snap) {
        long total = snap.tokensIn + snap.tokensOut;
        if (total > 0 || snap.modelMs > 0) {
            usageView.setText("成本 ¥" + String.format(Locale.US, "%.4f", snap.costCny)
                + " · " + AgentModels.formatCount(total) + " tok · "
                + AgentModels.usageDuration(snap.modelMs));
        } else {
            usageView.setText("成本 ¥0.0000");
        }
    }

    private void renderSteps(AgentModels.Snapshot snap) {
        List<AgentModels.Step> steps = snap.steps;
        if (steps.isEmpty()) {
            removeAllRowViews();
            if (welcomeView == null) {
                welcomeView = buildWelcome();
                threadStack.addView(welcomeView, new LinearLayout.LayoutParams(-1, -2));
            } else if (welcomeView.getParent() == null) {
                threadStack.addView(welcomeView, new LinearLayout.LayoutParams(-1, -2));
            }
            return;
        }
        if (welcomeView != null) {
            if (welcomeView.getParent() == threadStack) threadStack.removeView(welcomeView);
            welcomeView = null;
        }
        List<RenderItem> items = buildRenderItems(steps);
        String latestAnchor = "";
        for (RenderItem item : items) {
            if ("reply".equals(item.kind)) latestAnchor = item.anchor;
        }
        if (!latestAnchor.isEmpty() && !latestAnchor.equals(latestReplyAnchor)) {
            Iterator<String> expandedIterator = expanded.iterator();
            while (expandedIterator.hasNext()) {
                String key = expandedIterator.next();
                if (key != null && key.startsWith("r:")) expandedIterator.remove();
            }
            expanded.add("r:" + latestAnchor);
            latestReplyAnchor = latestAnchor;
        }
        boolean orderOk = true;
        int expected = 0;
        Set<String> alive = new HashSet<>();
        for (int i = 0; i < items.size(); i += 1) {
            RenderItem item = items.get(i);
            alive.add(item.key);
            boolean replyOpen = "reply".equals(item.kind) && expanded.contains("r:" + item.anchor);
            boolean traceOpen = "reply".equals(item.kind) && expanded.contains("t:" + item.anchor);
            String signature = itemSignature(item, replyOpen, traceOpen);
            RowHolder holder = rows.get(item.key);
            if (holder == null || !signature.equals(holder.signature)) {
                View built = buildRenderItem(item, replyOpen, traceOpen);
                if (holder != null && holder.view.getParent() == threadStack) {
                    int index = threadStack.indexOfChild(holder.view);
                    threadStack.removeViewAt(index);
                    threadStack.addView(built, Math.min(index, threadStack.getChildCount()));
                } else {
                    threadStack.addView(built);
                }
                holder = new RowHolder();
                holder.view = built;
                holder.signature = signature;
                rows.put(item.key, holder);
            }
            if (expected < threadStack.getChildCount() && threadStack.getChildAt(expected) == holder.view) {
                expected += 1;
            } else {
                orderOk = false;
            }
        }
        // Remove rows that no longer exist in the transcript.
        Iterator<Map.Entry<String, RowHolder>> iterator = rows.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, RowHolder> entry = iterator.next();
            if (!alive.contains(entry.getKey())) {
                View view = entry.getValue().view;
                if (view.getParent() == threadStack) threadStack.removeView(view);
                iterator.remove();
            }
        }
        if (!orderOk) {
            reorderRows(items);
        }
        // Waiting footer while busy and no live streaming block is running.
        boolean hasLive = false;
        for (AgentModels.Step step : steps) {
            if (step != null && "running".equals(step.state)
                && ("thinking".equals(step.kind) || "assistant".equals(step.kind) || "tool_result".equals(step.kind))) {
                hasLive = true;
                break;
            }
        }
        if (snap.busy && !hasLive) {
            if (waitingView == null) {
                waitingView = buildWaitingFooter(snap.note);
                threadStack.addView(waitingView, new LinearLayout.LayoutParams(-1, -2));
            } else {
                waitingView.setText("● " + (snap.note == null || snap.note.isEmpty() ? "正在思考…" : snap.note));
            }
        } else if (waitingView != null) {
            if (waitingView.getParent() == threadStack) threadStack.removeView(waitingView);
            waitingView = null;
        }
        if (stick) {
            threadScroll.post(new Runnable() {
                @Override
                public void run() {
                    if (!destroyed) threadScroll.scrollTo(0, Math.max(0, threadStack.getHeight() - threadScroll.getHeight()));
                }
            });
        }
    }

    private List<RenderItem> buildRenderItems(List<AgentModels.Step> steps) {
        List<RenderItem> items = new ArrayList<>();
        String anchor = "";
        RenderItem reply = null;
        for (AgentModels.Step step : steps) {
            if (step == null) continue;
            String kind = step.kind == null ? "" : step.kind;
            if ("user".equals(kind)) {
                reply = null;
                anchor = step.id == null ? "" : step.id;
                RenderItem item = new RenderItem();
                item.key = "user:" + anchor;
                item.kind = "user";
                item.step = step;
                items.add(item);
            } else if ("error".equals(kind)) {
                reply = null;
                String errorId = step.id == null ? String.valueOf(items.size()) : step.id;
                anchor = "err:" + errorId;
                RenderItem item = new RenderItem();
                item.key = "error:" + errorId;
                item.kind = "error";
                item.step = step;
                items.add(item);
            } else {
                if (reply == null) {
                    reply = new RenderItem();
                    reply.kind = "reply";
                    reply.anchor = anchor.isEmpty()
                        ? "start:" + (step.id == null ? items.size() : step.id) : anchor;
                    reply.key = "reply:" + reply.anchor;
                    items.add(reply);
                }
                reply.steps.add(step);
            }
        }
        return items;
    }

    private View buildRenderItem(RenderItem item, boolean replyOpen, boolean traceOpen) {
        if ("user".equals(item.kind)) return buildUserRow(item.step);
        if ("error".equals(item.kind)) return buildErrorRow(item.step);
        return buildReplyGroup(item, replyOpen, traceOpen);
    }

    private void removeAllRowViews() {
        if (waitingView != null && waitingView.getParent() == threadStack) threadStack.removeView(waitingView);
        for (RowHolder holder : rows.values()) {
            if (holder.view != null && holder.view.getParent() == threadStack) threadStack.removeView(holder.view);
        }
        rows.clear();
    }

    private void reorderRows(List<RenderItem> items) {
        if (waitingView != null && waitingView.getParent() == threadStack) threadStack.removeView(waitingView);
        for (RowHolder holder : rows.values()) {
            if (holder.view != null && holder.view.getParent() == threadStack) threadStack.removeView(holder.view);
        }
        for (RenderItem item : items) {
            RowHolder holder = rows.get(item.key);
            if (holder != null && holder.view.getParent() == null) {
                threadStack.addView(holder.view);
            }
        }
        if (waitingView != null) threadStack.addView(waitingView, new LinearLayout.LayoutParams(-1, -2));
    }

    private String itemSignature(RenderItem item, boolean replyOpen, boolean traceOpen) {
        StringBuilder out = new StringBuilder();
        out.append(item.key).append('|').append(item.kind);
        if ("user".equals(item.kind) || "error".equals(item.kind)) {
            if ("error".equals(item.kind)) out.append('|').append(expanded.contains(item.step.id));
            out.append('|').append(stepSignature(item.step, false));
        } else {
            out.append('|').append(replyOpen).append('|').append(traceOpen);
            for (AgentModels.Step step : item.steps) {
                if (step != null) out.append('|').append(stepSignature(step, false));
            }
        }
        return out.toString();
    }

    private String stepSignature(AgentModels.Step step, boolean open) {
        return step.id + "|" + open + "|" + step.kind + "|" + step.state + "|" + step.detail + "|"
            + (step.thinking == null ? 0 : step.thinking.length()) + "|"
            + (step.output == null ? 0 : step.output.length()) + "|"
            + (step.arguments == null ? 0 : step.arguments.length()) + "|"
            + (step.images == null ? 0 : step.images.size()) + "|" + step.ms + "|" + step.tokens
            + "|" + cardVersion;
    }

    private TextView buildWaitingFooter(String note) {
        TextView footer = new TextView(context);
        footer.setText("● " + (note == null || note.isEmpty() ? "正在思考…" : note));
        footer.setTextColor(NativeTheme.secondary(context));
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        footer.setTypeface(NativeTheme.bodyTypeface());
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(10), 0, dp(10));
        return footer;
    }

    private View buildWelcome() {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(8), dp(42), dp(8), dp(16));

        TextView title = new TextView(context);
        title.setText("和 AI 说点什么");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        title.setTypeface(NativeTheme.titleTypeface());
        title.setGravity(Gravity.CENTER);
        box.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView desc = new TextView(context);
        desc.setText("OpenCode Go · " + displayModel() + "\n搜视频、读字幕 / 弹幕 / 评论、抽帧看画面、整理收藏夹、生成画报。");
        desc.setTextColor(NativeTheme.secondary(context));
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        desc.setTypeface(NativeTheme.bodyTypeface());
        desc.setGravity(Gravity.CENTER);
        desc.setLineSpacing(dp(3), 1.35f);
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(-1, -2);
        descParams.topMargin = dp(10);
        box.addView(desc, descParams);

        boolean hasKey = !prefs.getString("ai_key", "").trim().isEmpty();
        if (!hasKey) {
            TextView warn = new TextView(context);
            warn.setText("还没有配置 OpenCode Go API Key");
            warn.setTextColor(COLOR_WARN);
            warn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            warn.setTypeface(NativeTheme.bodyTypeface());
            warn.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams warnParams = new LinearLayout.LayoutParams(-1, -2);
            warnParams.topMargin = dp(22);
            box.addView(warn, warnParams);
        }

        TextView setup = actionButton(hasKey ? "修改 API 设置" : "填写 API Key", true);
        setup.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                showSettings();
            }
        });
        LinearLayout.LayoutParams setupParams = new LinearLayout.LayoutParams(-2, dp(40));
        setupParams.topMargin = dp(16);
        box.addView(setup, setupParams);

        LinearLayout chips = new LinearLayout(context);
        chips.setOrientation(LinearLayout.VERTICAL);
        chips.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams chipsParams = new LinearLayout.LayoutParams(-1, -2);
        chipsParams.topMargin = dp(22);
        box.addView(chips, chipsParams);
        TextView hint = new TextView(context);
        hint.setText("试试这些问题");
        hint.setTextColor(NativeTheme.tertiary(context));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        hint.setGravity(Gravity.CENTER);
        chips.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        int[] picks = {0, 1, 2, 4};
        for (int i = 0; i < picks.length; i += 1) {
            final int index = picks[i];
            TextView chip = new TextView(context);
            chip.setText(QUICK_LABELS[index] + "  ·  " + QUICK_PROMPTS[index]);
            chip.setTextColor(NativeTheme.foreground(context));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            chip.setTypeface(NativeTheme.bodyTypeface());
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(14), dp(9), dp(14), dp(9));
            chip.setBackground(NativeTheme.rounded(NativeTheme.glass(context), dp(14)));
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(-1, -2);
            chipParams.topMargin = dp(8);
            chip.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (engine.isBusy()) return;
                    composer.setText(QUICK_PROMPTS[index]);
                    composer.setSelection(composer.getText().length());
                    composer.requestFocus();
                }
            });
            chips.addView(chip, chipParams);
        }
        return box;
    }

    private String displayModel() {
        String model = prefs.getString("ai_model", "").trim();
        return model.isEmpty() ? AgentAssets.DEFAULT_MODEL : model;
    }

    // ---------------------------------------------------------- row builders

    private View buildUserRow(AgentModels.Step step) {
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.HORIZONTAL);
        wrapper.setGravity(Gravity.END);
        wrapper.setPadding(0, dp(5), 0, dp(5));
        TextView bubble = new TextView(context);
        String text = step.thinking != null && !step.thinking.isEmpty() ? step.thinking : step.detail;
        bubble.setText(text == null ? "" : text);
        bubble.setTextColor(NativeTheme.foreground(context));
        bubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        bubble.setTypeface(NativeTheme.bodyTypeface());
        bubble.setLineSpacing(dp(2), 1.3f);
        bubble.setPadding(dp(13), dp(9), dp(13), dp(9));
        bubble.setBackground(NativeTheme.rounded(NativeTheme.isDark(context) ? 0x24FFFFFF : 0x0F000000, dp(16)));
        bubble.setTextIsSelectable(true);
        int maxWidth = (int) (context.getResources().getDisplayMetrics().widthPixels * 0.82f);
        bubble.setMaxWidth(maxWidth);
        wrapper.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        return wrapper;
    }

    private LinearLayout buildFoldHeader(int dotColor, String title, int badgeColor, String badgeText,
                                         String preview, String timing, boolean open, final String stepId) {
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(36));
        header.setPadding(dp(2), dp(4), dp(2), dp(4));
        header.setClickable(true);
        header.setBackgroundColor(0);
        header.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                // A manual fold toggle stops tail-following so a live turn does
                // not yank the newly opened content away.
                stick = false;
                if (expanded.contains(stepId)) expanded.remove(stepId);
                else expanded.add(stepId);
                scheduleRender();
            }
        });

        DotView dot = new DotView(context, 3.5f);
        dot.setDotColor(dotColor);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(14), dp(20));
        header.addView(dot, dotParams);

        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextColor(NativeTheme.foreground(context));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        titleView.setTypeface(NativeTheme.titleTypeface());
        titleView.setSingleLine(true);
        header.addView(titleView, new LinearLayout.LayoutParams(-2, -2));

        TextView badge = new TextView(context);
        badge.setText(badgeText);
        badge.setTextColor(badgeColor);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        badge.setTypeface(NativeTheme.bodyTypeface());
        badge.setSingleLine(true);
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(-2, -2);
        badgeParams.leftMargin = dp(6);
        header.addView(badge, badgeParams);

        if (!open && preview != null && !preview.isEmpty()) {
            TextView previewView = new TextView(context);
            previewView.setText(preview.replaceAll("\\s+", " ").trim());
            previewView.setTextColor(NativeTheme.tertiary(context));
            previewView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            previewView.setTypeface(NativeTheme.bodyTypeface());
            previewView.setSingleLine(true);
            previewView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(0, -2, 1f);
            previewParams.leftMargin = dp(8);
            header.addView(previewView, previewParams);
        } else {
            header.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        }

        if (timing != null && !timing.isEmpty()) {
            TextView timingView = new TextView(context);
            timingView.setText(timing);
            timingView.setTextColor(NativeTheme.tertiary(context));
            timingView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            timingView.setTypeface(NativeTheme.bodyTypeface());
            LinearLayout.LayoutParams timingParams = new LinearLayout.LayoutParams(-2, -2);
            timingParams.leftMargin = dp(6);
            header.addView(timingView, timingParams);
        }

        TextView chevron = new TextView(context);
        chevron.setText("▾");
        chevron.setTextColor(NativeTheme.tertiary(context));
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        chevron.setGravity(Gravity.CENTER);
        chevron.setRotation(open ? 180f : 0f);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(dp(20), dp(24));
        chevronParams.leftMargin = dp(4);
        header.addView(chevron, chevronParams);
        return header;
    }

    private void toggleFold(String key) {
        stick = false;
        if (expanded.contains(key)) expanded.remove(key);
        else expanded.add(key);
        scheduleRender();
    }

    private LinearLayout buildReplyGroup(final RenderItem item, boolean replyOpen, boolean traceOpen) {
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(0, dp(2), 0, dp(2));
        AgentModels.Step finalReply = null;
        int finalIndex = -1;
        for (int i = item.steps.size() - 1; i >= 0; i -= 1) {
            AgentModels.Step step = item.steps.get(i);
            if (step != null && "assistant".equals(step.kind)) {
                finalReply = step;
                finalIndex = i;
                break;
            }
        }
        List<AgentModels.Step> traceSteps = new ArrayList<>();
        boolean running = false;
        long totalMs = 0;
        for (int i = 0; i < item.steps.size(); i += 1) {
            AgentModels.Step step = item.steps.get(i);
            if (step == null) continue;
            if ("running".equals(step.state)) running = true;
            if (step.ms > 0) totalMs += step.ms;
            if (i != finalIndex) traceSteps.add(step);
        }
        String text = finalReply == null ? ""
            : (finalReply.thinking != null && !finalReply.thinking.isEmpty()
                ? finalReply.thinking : (finalReply.detail == null ? "" : finalReply.detail));
        String trimmed = text.trim();
        boolean finalRunning = finalReply != null && "running".equals(finalReply.state);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(36));
        header.setPadding(dp(2), dp(4), dp(2), dp(4));
        header.setClickable(true);
        header.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                toggleFold("r:" + item.anchor);
            }
        });
        header.addView(headerText("回复", 12f, NativeTheme.foreground(context), true));
        if (running) {
            TextView state = headerText("正在生成", 11f, NativeTheme.BLUE, false);
            LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(-2, -2);
            stateParams.leftMargin = dp(6);
            header.addView(state, stateParams);
        }
        if (!trimmed.isEmpty()) {
            TextView chars = headerText(trimmed.length() + " 字符", 11f, NativeTheme.tertiary(context), false);
            LinearLayout.LayoutParams charsParams = new LinearLayout.LayoutParams(-2, -2);
            charsParams.leftMargin = dp(6);
            header.addView(chars, charsParams);
        }
        header.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        if (totalMs > 0) {
            TextView timing = headerText(AgentModels.formatMs(totalMs), 11f, NativeTheme.tertiary(context), false);
            LinearLayout.LayoutParams timingParams = new LinearLayout.LayoutParams(-2, -2);
            timingParams.leftMargin = dp(6);
            header.addView(timing, timingParams);
        }
        header.addView(chevron(replyOpen), chevronParams());
        wrapper.addView(header, new LinearLayout.LayoutParams(-1, -2));

        if (replyOpen) {
            LinearLayout body = new LinearLayout(context);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(14), 0, dp(2), dp(8));
            if (!traceSteps.isEmpty()) {
                long traceMs = 0;
                boolean traceRunning = false;
                for (AgentModels.Step trace : traceSteps) {
                    if (trace.ms > 0) traceMs += trace.ms;
                    if ("running".equals(trace.state)) traceRunning = true;
                }
                LinearLayout traceHeader = new LinearLayout(context);
                traceHeader.setOrientation(LinearLayout.HORIZONTAL);
                traceHeader.setGravity(Gravity.CENTER_VERTICAL);
                traceHeader.setMinimumHeight(dp(32));
                traceHeader.setPadding(dp(2), dp(4), dp(2), dp(4));
                traceHeader.setClickable(true);
                traceHeader.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        Haptics.tap(view);
                        toggleFold("t:" + item.anchor);
                    }
                });
                traceHeader.addView(headerText("思考和工具调用", 12f,
                    NativeTheme.secondary(context), true));
                TextView count = headerText(traceSteps.size() + " 项", 11f,
                    NativeTheme.tertiary(context), false);
                LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(-2, -2);
                countParams.leftMargin = dp(6);
                traceHeader.addView(count, countParams);
                if (traceRunning) {
                    TextView live = headerText("进行中", 11f, NativeTheme.BLUE, false);
                    LinearLayout.LayoutParams liveParams = new LinearLayout.LayoutParams(-2, -2);
                    liveParams.leftMargin = dp(6);
                    traceHeader.addView(live, liveParams);
                }
                traceHeader.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
                if (traceMs > 0) {
                    TextView timing = headerText(AgentModels.formatMs(traceMs), 11f,
                        NativeTheme.tertiary(context), false);
                    LinearLayout.LayoutParams timingParams = new LinearLayout.LayoutParams(-2, -2);
                    timingParams.leftMargin = dp(6);
                    traceHeader.addView(timing, timingParams);
                }
                traceHeader.addView(chevron(traceOpen), chevronParams());
                body.addView(traceHeader, new LinearLayout.LayoutParams(-1, -2));
                if (traceOpen) {
                    LinearLayout traceBody = new LinearLayout(context);
                    traceBody.setOrientation(LinearLayout.VERTICAL);
                    traceBody.setPadding(dp(8), 0, 0, dp(4));
                    for (AgentModels.Step trace : traceSteps) {
                        addTraceContent(traceBody, trace);
                    }
                    body.addView(traceBody, new LinearLayout.LayoutParams(-1, -2));
                }
            }
            if (finalReply != null) {
                if (finalRunning && trimmed.isEmpty()) {
                    body.addView(buildStreamWait("正在生成回复…"));
                } else {
                    body.addView(buildRichText(trimmed.isEmpty() ? "（空回复）" : trimmed));
                    if (finalRunning) body.addView(buildCursor());
                }
            } else if (running) {
                body.addView(buildStreamWait("正在生成回复…"));
            } else if (traceSteps.isEmpty()) {
                body.addView(buildMuted("（没有内容）"));
            }
            wrapper.addView(body, new LinearLayout.LayoutParams(-1, -2));
        }
        View divider = new View(context);
        divider.setBackgroundColor(NativeTheme.hairline(context));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f)));
        dividerParams.topMargin = dp(4);
        wrapper.addView(divider, dividerParams);
        return wrapper;
    }

    private void addTraceContent(LinearLayout parent, AgentModels.Step step) {
        if (step == null) return;
        String kind = step.kind == null ? "" : step.kind;
        boolean running = "running".equals(step.state);
        if ("thinking".equals(kind)) {
            String label = step.title == null || step.title.isEmpty() ? "思考" : step.title;
            parent.addView(traceLabelRow(label, step.ms > 0 ? AgentModels.formatMs(step.ms) : ""));
            String thought = step.thinking == null ? "" : step.thinking.trim();
            if (running && thought.isEmpty()) {
                parent.addView(buildStreamWait(step.detail == null || step.detail.isEmpty() ? "正在思考…" : step.detail));
            } else {
                parent.addView(buildRichText(thought.isEmpty() ? "（这一轮没有思考文本）" : thought));
                if (running) parent.addView(buildCursor());
            }
        } else if ("tool_call".equals(kind)) {
            String label = step.title == null || step.title.isEmpty() ? AgentAssets.label(step.tool) : step.title;
            parent.addView(traceLabelRow("工具调用：" + label, step.ms > 0 ? AgentModels.formatMs(step.ms) : ""));
            String args = step.arguments == null ? "" : step.arguments.trim();
            if (args.isEmpty()) parent.addView(buildMuted("没有调用参数"));
            else parent.addView(buildCodeBlock(args));
        } else if ("tool_result".equals(kind)) {
            String label = step.title == null || step.title.isEmpty() ? AgentAssets.label(step.tool) : step.title;
            parent.addView(traceLabelRow("工具结果：" + label, step.ms > 0 ? AgentModels.formatMs(step.ms) : ""));
            addToolResultContent(parent, step, running);
        } else if ("error".equals(kind)) {
            String message = step.thinking != null && !step.thinking.isEmpty() ? step.thinking : step.detail;
            parent.addView(traceLabelRow(step.title == null || step.title.isEmpty() ? "运行出错" : step.title, ""));
            if (message != null && !message.isEmpty()) parent.addView(buildErrorText(message));
        } else {
            String content = step.thinking != null && !step.thinking.isEmpty()
                ? step.thinking : (step.detail == null ? "" : step.detail);
            String trimmed = content == null ? "" : content.trim();
            parent.addView(traceLabelRow("回复", step.ms > 0 ? AgentModels.formatMs(step.ms) : ""));
            if (running && trimmed.isEmpty()) {
                parent.addView(buildStreamWait("正在生成回复…"));
            } else {
                parent.addView(buildRichText(trimmed.isEmpty() ? "（空回复）" : trimmed));
                if (running) parent.addView(buildCursor());
            }
        }
    }

    private void addToolResultContent(LinearLayout body, AgentModels.Step step, boolean running) {
        String output = step.output == null ? "" : step.output.trim();
        if (running && output.isEmpty()) {
            body.addView(buildStreamWait(step.detail == null || step.detail.isEmpty() ? "等待工具返回…" : step.detail));
            return;
        }
        if (output.isEmpty()) {
            body.addView(buildMuted(step.detail == null || step.detail.isEmpty() ? "工具没有返回内容" : step.detail));
            return;
        }
        String errorText = "";
        boolean isJson = false;
        try {
            JSONObject parsed = new JSONObject(output);
            isJson = true;
            if (parsed.has("error") && !parsed.isNull("error")) {
                errorText = parsed.optString("error", "");
            }
            if (!errorText.isEmpty()) {
                body.addView(buildErrorText(errorText));
            } else {
                body.addView(buildCodeBlock(AgentModels.pretty(parsed)));
            }
        } catch (Throwable ignored) {
        }
        if (!isJson) {
            body.addView(buildCodeBlock(output));
        }
        if (step.images != null && !step.images.isEmpty() && errorText.isEmpty()) {
            for (AgentModels.ImageRef image : step.images) {
                if (image != null) body.addView(buildImageBlock(image));
            }
        }
    }

    private LinearLayout traceLabelRow(String text, String timing) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(2));
        TextView label = headerText(text, 11.5f, NativeTheme.secondary(context), true);
        row.addView(label, new LinearLayout.LayoutParams(-2, -2));
        if (timing != null && !timing.isEmpty()) {
            TextView time = headerText(timing, 10.5f, NativeTheme.tertiary(context), false);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.leftMargin = dp(6);
            row.addView(time, tp);
        }
        return row;
    }

    private TextView headerText(String text, float sp, int color, boolean title) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTypeface(title ? NativeTheme.titleTypeface() : NativeTheme.bodyTypeface());
        view.setSingleLine(true);
        return view;
    }

    private TextView chevron(boolean open) {
        TextView chevron = new TextView(context);
        chevron.setText("▾");
        chevron.setTextColor(NativeTheme.tertiary(context));
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        chevron.setGravity(Gravity.CENTER);
        chevron.setRotation(open ? 180f : 0f);
        return chevron;
    }

    private LinearLayout.LayoutParams chevronParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(20), dp(24));
        params.leftMargin = dp(4);
        return params;
    }

    private LinearLayout buildErrorRow(AgentModels.Step step) {
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(0, dp(4), 0, dp(6));
        boolean open = expanded.contains(step.id);
        String message = step.thinking != null && !step.thinking.isEmpty() ? step.thinking : step.detail;
        if (message == null) message = "未知错误";
        LinearLayout header = buildFoldHeader(COLOR_ERR,
            step.title == null || step.title.isEmpty() ? "运行出错" : step.title,
            COLOR_ERR, "失败", message, AgentModels.formatMs(step.ms), open, step.id);
        wrapper.addView(header, new LinearLayout.LayoutParams(-1, -2));
        if (open) {
            LinearLayout body = new LinearLayout(context);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(16), 0, dp(2), dp(6));
            TextView error = new TextView(context);
            error.setText(message);
            error.setTextColor(COLOR_ERR);
            error.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            error.setTypeface(NativeTheme.bodyTypeface());
            error.setLineSpacing(dp(2), 1.3f);
            error.setTextIsSelectable(true);
            body.addView(error, new LinearLayout.LayoutParams(-1, -2));
            wrapper.addView(body, new LinearLayout.LayoutParams(-1, -2));
        }
        return wrapper;
    }

    private LinearLayout buildTraceRow(AgentModels.Step step, boolean open, String kind) {
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(0, dp(1), 0, dp(1));
        boolean thinking = "thinking".equals(kind);
        boolean call = "tool_call".equals(kind);
        boolean result = "tool_result".equals(kind);
        boolean running = "running".equals(step.state);
        String label = step.title == null || step.title.isEmpty()
            ? AgentAssets.label(step.tool) : step.title;
        String titleText = thinking ? "思考" : call ? ("工具调用：" + label) : result ? ("工具调用结果：" + label) : label;
        int dotColor;
        if (thinking) dotColor = running ? NativeTheme.BLUE : NativeTheme.tertiary(context);
        else if (call) dotColor = COLOR_TOOL_CALL;
        else if (result) dotColor = "failed".equals(step.state) ? COLOR_ERR : (running ? NativeTheme.BLUE : NativeTheme.BLUE);
        else dotColor = NativeTheme.tertiary(context);
        String thought = step.thinking == null ? "" : step.thinking.trim();
        String preview;
        if (thinking) {
            preview = !thought.isEmpty() ? thought : (running ? "正在思考…" : "（这一轮没有思考文本）");
        } else {
            preview = step.detail == null ? "" : step.detail;
        }
        LinearLayout header = buildFoldHeader(dotColor, titleText, stateColor(step.state), stateLabel(step.state),
            preview, AgentModels.formatMs(step.ms), open, step.id);
        wrapper.addView(header, new LinearLayout.LayoutParams(-1, -2));
        if (open) {
            LinearLayout body = new LinearLayout(context);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(16), 0, dp(2), dp(8));
            if (thinking) {
                if (running && thought.isEmpty()) {
                    body.addView(buildStreamWait(step.detail == null || step.detail.isEmpty() ? "正在思考…" : step.detail));
                } else {
                    body.addView(buildRichText(thought.isEmpty() ? "（这一轮没有思考文本）" : thought));
                    if (running) body.addView(buildCursor());
                }
            } else if (call) {
                String args = step.arguments == null ? "" : step.arguments.trim();
                if (args.isEmpty()) {
                    body.addView(buildMuted("没有调用参数"));
                } else {
                    body.addView(buildCodeBlock(args));
                }
            } else if (result) {
                String output = step.output == null ? "" : step.output.trim();
                if (running && output.isEmpty()) {
                    body.addView(buildStreamWait(step.detail == null || step.detail.isEmpty() ? "等待工具返回…" : step.detail));
                } else if (output.isEmpty()) {
                    body.addView(buildMuted(step.detail == null || step.detail.isEmpty() ? "工具没有返回内容" : step.detail));
                } else {
                    String errorText = "";
                    boolean isJson = false;
                    try {
                        JSONObject parsed = new JSONObject(output);
                        isJson = true;
                        if (parsed.has("error") && !parsed.isNull("error")) {
                            errorText = parsed.optString("error", "");
                        }
                        if (!errorText.isEmpty()) {
                            body.addView(buildErrorText(errorText));
                        } else {
                            body.addView(buildCodeBlock(AgentModels.pretty(parsed)));
                        }
                    } catch (Throwable ignored) {
                    }
                    if (!isJson) {
                        body.addView(buildCodeBlock(output));
                    } else if (errorText.isEmpty()) {
                        // Tool result images (contact sheets) are appended below the raw JSON.
                    }
                    if (step.images != null && !step.images.isEmpty() && errorText.isEmpty()) {
                        for (AgentModels.ImageRef image : step.images) {
                            if (image != null) body.addView(buildImageBlock(image));
                        }
                    }
                }
            }
            wrapper.addView(body, new LinearLayout.LayoutParams(-1, -2));
        }
        View divider = new View(context);
        divider.setBackgroundColor(NativeTheme.hairline(context));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f)));
        dividerParams.topMargin = dp(2);
        wrapper.addView(divider, dividerParams);
        return wrapper;
    }

    private LinearLayout buildStreamWait(String text) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(3), 0, dp(3));
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextColor(NativeTheme.tertiary(context));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        label.setTypeface(NativeTheme.bodyTypeface());
        row.addView(label);
        View cursor = new View(context);
        cursor.setBackground(NativeTheme.rounded(NativeTheme.BLUE, dp(1.5f)));
        LinearLayout.LayoutParams cursorParams = new LinearLayout.LayoutParams(dp(6), dp(13));
        cursorParams.leftMargin = dp(6);
        row.addView(cursor, cursorParams);
        return row;
    }

    private View buildCursor() {
        View cursor = new View(context);
        cursor.setBackground(NativeTheme.rounded(NativeTheme.BLUE, dp(1.5f)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(7), dp(14));
        params.topMargin = dp(2);
        cursor.setLayoutParams(params);
        return cursor;
    }

    private TextView buildMuted(String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(NativeTheme.tertiary(context));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        view.setTypeface(NativeTheme.bodyTypeface());
        view.setPadding(0, dp(3), 0, dp(3));
        return view;
    }

    private TextView buildErrorText(String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(COLOR_ERR);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        view.setTypeface(NativeTheme.bodyTypeface());
        view.setLineSpacing(dp(2), 1.3f);
        view.setPadding(dp(10), dp(8), dp(10), dp(8));
        view.setBackground(NativeTheme.rounded(ColorMix.errorBg(context), dp(8)));
        view.setTextIsSelectable(true);
        return view;
    }

    private TextView buildCodeBlock(String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(NativeTheme.secondary(context));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        view.setTypeface(Typeface.MONOSPACE);
        view.setLineSpacing(dp(2), 1.35f);
        view.setPadding(dp(11), dp(9), dp(11), dp(9));
        GradientDrawable bg = NativeTheme.rounded(NativeTheme.isDark(context) ? 0x12FFFFFF : 0x08000000, dp(8));
        view.setBackground(bg);
        view.setTextIsSelectable(true);
        view.setHorizontallyScrolling(false);
        return view;
    }

    private View buildImageBlock(AgentModels.ImageRef ref) {
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wrapperParams = new LinearLayout.LayoutParams(-1, -2);
        wrapperParams.topMargin = dp(8);
        wrapper.setLayoutParams(wrapperParams);
        Bitmap bitmap = loadBitmap(ref);
        if (bitmap == null) {
            wrapper.addView(buildMuted("画面拼图不可用"));
            return wrapper;
        }
        ImageView image = new ImageView(context);
        image.setImageBitmap(bitmap);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackground(NativeTheme.rounded(0xFF0C0C0E, dp(10)));
        image.setClipToOutline(true);
        image.setContentDescription(ref.label);
        image.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                showLightbox(bitmap);
            }
        });
        wrapper.addView(image, new LinearLayout.LayoutParams(-1, -2));
        TextView caption = new TextView(context);
        caption.setText(ref.label == null ? "" : ref.label);
        caption.setTextColor(NativeTheme.tertiary(context));
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        caption.setTypeface(NativeTheme.bodyTypeface());
        caption.setPadding(0, dp(4), 0, 0);
        wrapper.addView(caption);
        return wrapper;
    }

    private Bitmap loadBitmap(AgentModels.ImageRef ref) {
        String key = ref.key == null ? "" : ref.key;
        Bitmap cached = bitmaps.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        String path = ref.path;
        File file = path == null ? null : new File(path);
        if (file == null || !file.exists()) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            int sample = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxDim / sample > 1400) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            if (bitmap != null) bitmaps.put(key, bitmap);
            return bitmap;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void showLightbox(Bitmap bitmap) {
        hideLightbox();
        FrameLayout box = new FrameLayout(context);
        box.setBackgroundColor(0xE6000000);
        box.setClickable(true);
        box.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                hideLightbox();
            }
        });
        ImageView image = new ImageView(context);
        image.setImageBitmap(bitmap);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams imageParams = new FrameLayout.LayoutParams(-1, -1);
        imageParams.leftMargin = dp(12);
        imageParams.rightMargin = dp(12);
        imageParams.topMargin = dp(48);
        imageParams.bottomMargin = dp(48);
        box.addView(image, imageParams);
        lightbox = box;
        addView(box, new FrameLayout.LayoutParams(-1, -1));
        box.bringToFront();
    }

    private void hideLightbox() {
        if (lightbox != null) {
            removeView(lightbox);
            lightbox = null;
        }
    }

    // ---------------------------------------------------------- rich text

    private View buildRichText(String text) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        String normalized = (text == null ? "" : text).replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        List<String> paragraph = new ArrayList<>();
        List<String> bulletItems = new ArrayList<>();
        List<String> orderedItems = new ArrayList<>();
        boolean ordered = false;
        List<String> code = null;
        List<String> videoLines = null;

        int i = 0;
        while (i < lines.length) {
            String raw = lines[i];
            String line = raw.replaceAll("[ \\t]+$", "");
            String trimmed = line.trim();
            if (videoLines != null) {
                if (trimmed.startsWith("```")) {
                    addVideoFence(column, videoLines);
                    videoLines = null;
                } else {
                    videoLines.add(raw);
                }
                i += 1;
                continue;
            }
            if (trimmed.startsWith("```")) {
                if (code != null) {
                    addCodeBlock(column, code);
                    code = null;
                } else {
                    addParagraph(column, paragraph);
                    addList(column, bulletItems, orderedItems, ordered);
                    bulletItems = new ArrayList<>();
                    orderedItems = new ArrayList<>();
                    String info = trimmed.length() > 3
                        ? trimmed.substring(3).trim().toLowerCase(Locale.ROOT) : "";
                    if (isVideoFenceLanguage(info)) videoLines = new ArrayList<>();
                    else code = new ArrayList<>();
                }
                i += 1;
                continue;
            }
            if (code != null) {
                code.add(raw);
                i += 1;
                continue;
            }
            if (line.trim().isEmpty()) {
                addParagraph(column, paragraph);
                addList(column, bulletItems, orderedItems, ordered);
                bulletItems = new ArrayList<>();
                orderedItems = new ArrayList<>();
                i += 1;
                continue;
            }
            if (isTableStart(lines, i)) {
                addParagraph(column, paragraph);
                addList(column, bulletItems, orderedItems, ordered);
                bulletItems = new ArrayList<>();
                orderedItems = new ArrayList<>();
                i = addTable(column, lines, i);
                continue;
            }
            if (isHorizontalRule(line)) {
                addParagraph(column, paragraph);
                addList(column, bulletItems, orderedItems, ordered);
                bulletItems = new ArrayList<>();
                orderedItems = new ArrayList<>();
                addHorizontalRule(column);
                i += 1;
                continue;
            }
            Matcher heading = Pattern.compile("^\\s{0,3}#{1,6}\\s+(.+?)\\s*#*\\s*$").matcher(line);
            if (heading.find()) {
                addParagraph(column, paragraph);
                addList(column, bulletItems, orderedItems, ordered);
                bulletItems = new ArrayList<>();
                orderedItems = new ArrayList<>();
                addHeading(column, heading.group(1));
                i += 1;
                continue;
            }
            Matcher bullet = Pattern.compile("^(\\s*)[-*+•]\\s+(.+)$").matcher(line);
            if (bullet.find()) {
                addParagraph(column, paragraph);
                if (!orderedItems.isEmpty()) {
                    addList(column, new ArrayList<>(), orderedItems, true);
                    orderedItems = new ArrayList<>();
                }
                ordered = false;
                bulletItems.add(indentPrefix(bullet.group(1)) + bullet.group(2));
                i += 1;
                continue;
            }
            Matcher numbered = Pattern.compile("^(\\s*)\\d+[.)]\\s+(.+)$").matcher(line);
            if (numbered.find()) {
                addParagraph(column, paragraph);
                if (!bulletItems.isEmpty()) {
                    addList(column, bulletItems, new ArrayList<>(), false);
                    bulletItems = new ArrayList<>();
                }
                ordered = true;
                orderedItems.add(indentPrefix(numbered.group(1)) + numbered.group(2));
                i += 1;
                continue;
            }
            Matcher quote = Pattern.compile("^\\s*>\\s?(.*)$").matcher(line);
            if (quote.find()) {
                addParagraph(column, paragraph);
                addList(column, bulletItems, orderedItems, ordered);
                bulletItems = new ArrayList<>();
                orderedItems = new ArrayList<>();
                addQuote(column, quote.group(1));
                i += 1;
                continue;
            }
            addList(column, bulletItems, orderedItems, ordered);
            bulletItems = new ArrayList<>();
            orderedItems = new ArrayList<>();
            paragraph.add(line);
            i += 1;
        }
        if (videoLines != null) addVideoFence(column, videoLines);
        if (code != null) addCodeBlock(column, code);
        addParagraph(column, paragraph);
        addList(column, bulletItems, orderedItems, ordered);
        return column;
    }

    // ---- ```video markdown blocks -> native search-style video rows ----

    private static boolean isVideoFenceLanguage(String info) {
        if (info == null) return false;
        String value = info.trim().toLowerCase(Locale.ROOT);
        return value.startsWith("video") || value.startsWith("bvid")
            || value.startsWith("bili") || value.equals("bv");
    }

    private static void collectBvids(String text, List<String> out) {
        if (text == null || text.isEmpty()) return;
        Matcher matcher = BVID_PATTERN.matcher(text);
        while (matcher.find()) {
            String bvid = matcher.group();
            if (!out.contains(bvid)) out.add(bvid);
        }
    }

    /** All bvids inside closed (or still streaming) ```video blocks of a markdown text. */
    private List<String> extractVideoBvids(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.indexOf("```") < 0) return out;
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        boolean inVideo = false;
        boolean inOtherFence = false;
        for (String raw : lines) {
            String t = raw.trim();
            if (t.startsWith("```")) {
                if (inVideo) {
                    inVideo = false;
                } else if (inOtherFence) {
                    inOtherFence = false;
                } else {
                    String info = t.length() > 3 ? t.substring(3).trim().toLowerCase(Locale.ROOT) : "";
                    if (isVideoFenceLanguage(info)) inVideo = true;
                    else inOtherFence = true;
                }
                continue;
            }
            if (inVideo) collectBvids(t, out);
        }
        return out;
    }

    private void prefetchVideoCards(List<AgentModels.Step> steps) {
        if (steps == null) return;
        for (AgentModels.Step step : steps) {
            if (step == null) continue;
            if (step.thinking != null && step.thinking.indexOf("```") >= 0) {
                for (String bvid : extractVideoBvids(step.thinking)) ensureVideoCard(bvid);
            }
            if (step.detail != null && step.detail.indexOf("```") >= 0) {
                for (String bvid : extractVideoBvids(step.detail)) ensureVideoCard(bvid);
            }
        }
    }

    private void ensureVideoCard(final String bvid) {
        if (bvid == null || bvid.isEmpty()) return;
        if (cardCache.containsKey(bvid) || loadingCards.contains(bvid) || failedCards.contains(bvid)) return;
        if (cookies == null) {
            failedCards.add(bvid);
            return;
        }
        loadingCards.add(bvid);
        cardPool.execute(new Runnable() {
            @Override
            public void run() {
                VideoItem loaded = null;
                try {
                    String url = "https://api.bilibili.com/x/web-interface/view?bvid="
                        + URLEncoder.encode(bvid, "UTF-8");
                    String raw = cookies.request(url, null, null);
                    if (raw != null && !raw.trim().isEmpty()) {
                        JSONObject json = new JSONObject(raw);
                        JSONObject data = json.optJSONObject("data");
                        if (json.optInt("code", -1) == 0 && data != null) {
                            loaded = toVideoItem(data, bvid);
                        }
                    }
                } catch (Throwable ignored) {
                }
                final VideoItem item = loaded;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed) return;
                        loadingCards.remove(bvid);
                        if (item != null) cardCache.put(bvid, item);
                        else failedCards.add(bvid);
                        cardVersion += 1;
                        scheduleRender();
                    }
                });
            }
        });
    }

    private static VideoItem toVideoItem(JSONObject data, String fallbackBvid) {
        VideoItem item = new VideoItem();
        item.bvid = data.optString("bvid", fallbackBvid);
        if (item.bvid == null || item.bvid.isEmpty()) item.bvid = fallbackBvid;
        item.aid = data.optLong("aid", 0);
        item.cid = data.optLong("cid", 0);
        JSONObject owner = data.optJSONObject("owner");
        if (owner != null) {
            item.mid = owner.optLong("mid", 0);
            String ownerName = htmlToText(owner.optString("name", ""));
            item.owner = ownerName.isEmpty() ? "UP 主" : ownerName;
            item.ownerFace = httpsUrl(owner.optString("face", ""));
        }
        String title = htmlToText(data.optString("title", ""));
        item.title = title.isEmpty() ? fallbackBvid : title;
        item.pic = httpsUrl(data.optString("pic", ""));
        item.durationSec = data.optInt("duration", 0);
        item.duration = formatCardDuration(item.durationSec);
        JSONObject stat = data.optJSONObject("stat");
        if (stat != null) {
            item.play = stat.optLong("view", 0);
            item.like = stat.optLong("like", 0);
            item.coin = stat.optLong("coin", 0);
            item.favorite = stat.optLong("favorite", 0);
            item.reply = stat.optLong("reply", 0);
        }
        item.pubdate = data.optLong("pubdate", 0);
        item.desc = htmlToText(data.optString("desc", ""));
        return item;
    }

    private static String formatCardDuration(int seconds) {
        int s = Math.max(0, seconds);
        int h = s / 3600;
        int m = (s % 3600) / 60;
        int r = s % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, r);
        return String.format(Locale.US, "%02d:%02d", m, r);
    }

    private static String htmlToText(String html) {
        if (html == null) return "";
        String text = html.replaceAll("<[^>]+>", "");
        return text.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").trim();
    }

    private static String httpsUrl(String url) {
        if (url == null) return "";
        if (url.startsWith("//")) return "https:" + url;
        if (url.startsWith("http://")) return "https://" + url.substring(7);
        return url;
    }

    private void addVideoFence(LinearLayout column, List<String> lines) {
        List<String> bvids = new ArrayList<>();
        if (lines != null) {
            for (String raw : lines) collectBvids(raw, bvids);
        }
        for (String bvid : bvids) {
            VideoItem item = cardCache.get(bvid);
            if (item != null) {
                column.addView(buildVideoCard(item));
            } else if (failedCards.contains(bvid)) {
                column.addView(buildVideoFailed(bvid));
            } else {
                ensureVideoCard(bvid);
                column.addView(buildVideoLoading(bvid));
            }
        }
    }

    private View buildVideoCard(final VideoItem item) {
        final VideoRowView row = new VideoRowView(context);
        row.setItem(item, new Runnable() {
            @Override
            public void run() {
                Haptics.tap(row);
                hideKeyboard();
                if (host != null) host.onOpenVideo(item);
            }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(6);
        params.bottomMargin = dp(2);
        row.setLayoutParams(params);
        return row;
    }

    private View buildVideoLoading(String bvid) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setMinimumHeight(dp(86));
        box.setPadding(dp(4), dp(6), dp(4), dp(6));
        TextView label = new TextView(context);
        label.setText("正在加载视频 " + bvid + "…");
        label.setTextColor(NativeTheme.tertiary(context));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        label.setTypeface(NativeTheme.bodyTypeface());
        box.addView(label, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(4);
        params.bottomMargin = dp(2);
        box.setLayoutParams(params);
        return box;
    }

    private View buildVideoFailed(final String bvid) {
        TextView view = new TextView(context);
        view.setText("视频 " + bvid + " 信息加载失败，点击重试");
        view.setTextColor(NativeTheme.tertiary(context));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        view.setTypeface(NativeTheme.bodyTypeface());
        view.setPadding(dp(12), dp(10), dp(12), dp(10));
        view.setBackground(NativeTheme.rounded(NativeTheme.inputGlass(context), dp(10)));
        view.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tap(v);
                failedCards.remove(bvid);
                scheduleRender();
            }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(4);
        params.bottomMargin = dp(2);
        view.setLayoutParams(params);
        return view;
    }

    private void hideKeyboard() {
        try {
            composer.clearFocus();
            android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(composer.getWindowToken(), 0);
        } catch (Throwable ignored) {
        }
    }

    private static String indentPrefix(String indent) {
        if (indent == null) return "";
        String expanded = indent.replace("\t", "  ");
        return expanded.length() >= 2 ? "\u0001" : "";
    }

    private static boolean isHorizontalRule(String line) {
        String t = line.trim();
        if (t.length() < 3) return false;
        return t.matches("(\\*\\s*){3,}") || t.matches("(-\\s*){3,}") || t.matches("(_\\s*){3,}");
    }

    private void addHorizontalRule(LinearLayout column) {
        View rule = new View(context);
        rule.setBackgroundColor(NativeTheme.hairline(context));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f)));
        params.topMargin = dp(8);
        params.bottomMargin = dp(8);
        column.addView(rule, params);
    }

    // ---- GitHub-flavoured Markdown tables ----

    private static boolean isTableStart(String[] lines, int index) {
        if (index + 1 >= lines.length) return false;
        String header = lines[index];
        if (!header.contains("|")) return false;
        String separator = lines[index + 1];
        String t = separator.trim();
        if (t.isEmpty() || !t.contains("-")) return false;
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|")) t = t.substring(0, t.length() - 1);
        String[] cells = t.split("\\|", -1);
        if (cells.length == 0) return false;
        for (String cell : cells) {
            String c = cell.trim();
            if (!c.matches(":?-+:?")) return false;
        }
        return true;
    }

    private static String[] splitTableRow(String line) {
        String t = line.trim();
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|") && !t.endsWith("\\|")) t = t.substring(0, t.length() - 1);
        t = t.replace("\\|", "\u0002");
        String[] parts = t.split("\\|", -1);
        for (int i = 0; i < parts.length; i += 1) {
            parts[i] = parts[i].replace("\u0002", "|").trim();
        }
        return parts;
    }

    private static int[] parseTableAligns(String separator, int cols) {
        int[] aligns = new int[cols];
        String t = separator.trim();
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|")) t = t.substring(0, t.length() - 1);
        String[] cells = t.split("\\|", -1);
        for (int i = 0; i < cols; i += 1) {
            String c = i < cells.length ? cells[i].trim() : "";
            if (c.startsWith(":") && c.endsWith(":")) aligns[i] = Gravity.CENTER_HORIZONTAL;
            else if (c.endsWith(":")) aligns[i] = Gravity.END;
            else aligns[i] = Gravity.START;
        }
        return aligns;
    }

    /** Renders one markdown table and returns the line index right after it. */
    private int addTable(LinearLayout column, String[] lines, int start) {
        String[] header = splitTableRow(lines[start]);
        int cols = Math.max(1, header.length);
        int[] aligns = parseTableAligns(lines[start + 1], cols);
        List<String[]> rows = new ArrayList<>();
        int i = start + 2;
        while (i < lines.length) {
            String raw = lines[i];
            String t = raw.trim();
            if (t.isEmpty() || !t.contains("|")) break;
            if (t.startsWith("```") || t.startsWith("#")) break;
            if (isTableStart(lines, i)) break;
            String[] parts = splitTableRow(raw);
            if (parts.length > cols) cols = parts.length;
            rows.add(parts);
            i += 1;
        }
        // Normalise every row/alignment to the widest column count.
        String[] headerNorm = new String[cols];
        for (int c = 0; c < cols; c += 1) headerNorm[c] = c < header.length ? header[c] : "";
        int[] alignNorm = new int[cols];
        for (int c = 0; c < cols; c += 1) alignNorm[c] = c < aligns.length ? aligns[c] : Gravity.START;
        List<String[]> rowNorm = new ArrayList<>();
        for (String[] parts : rows) {
            String[] norm = new String[cols];
            for (int c = 0; c < cols; c += 1) norm[c] = c < parts.length ? parts[c] : "";
            rowNorm.add(norm);
        }

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int usable = screenWidth - dp(14) * 2 - dp(18) - dp(12);
        int colWidth = Math.max(dp(96), usable / Math.max(1, cols));
        int tableWidth = colWidth * cols;

        LinearLayout table = new LinearLayout(context);
        table.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable frame = NativeTheme.rounded(NativeTheme.isDark(context) ? 0x10FFFFFF : 0x07000000, dp(10));
        frame.setStroke(Math.max(1, dp(0.5f)), NativeTheme.hairline(context));
        table.setBackground(frame);
        table.setClipToOutline(true);

        addTableRow(table, headerNorm, alignNorm, colWidth, true);
        View headerLine = new View(context);
        headerLine.setBackgroundColor(NativeTheme.hairline(context));
        table.addView(headerLine, new LinearLayout.LayoutParams(tableWidth, Math.max(1, dp(0.5f))));
        for (int r = 0; r < rowNorm.size(); r += 1) {
            if (r > 0) {
                View line = new View(context);
                line.setBackgroundColor(NativeTheme.hairline(context));
                table.addView(line, new LinearLayout.LayoutParams(tableWidth, Math.max(1, dp(0.4f))));
            }
            addTableRow(table, rowNorm.get(r), alignNorm, colWidth, false);
        }

        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        scroll.addView(table, new HorizontalScrollView.LayoutParams(-2, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(6);
        params.bottomMargin = dp(6);
        column.addView(scroll, params);
        return i;
    }

    private void addTableRow(LinearLayout table, String[] cells, int[] aligns, int colWidth, boolean header) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        if (header) {
            row.setBackgroundColor(NativeTheme.isDark(context) ? 0x14FFFFFF : 0x0A000000);
        }
        for (int c = 0; c < cells.length; c += 1) {
            TextView cell = new TextView(context);
            setRichText(cell, cells[c] == null ? "" : cells[c]);
            cell.setTextColor(header ? NativeTheme.foreground(context) : NativeTheme.secondary(context));
            cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, header ? 12.5f : 13f);
            cell.setTypeface(header ? NativeTheme.titleTypeface() : NativeTheme.bodyTypeface());
            cell.setLineSpacing(dp(2), 1.3f);
            cell.setPadding(dp(10), dp(8), dp(10), dp(8));
            int align = aligns[c];
            cell.setGravity(Gravity.TOP | align);
            row.addView(cell, new LinearLayout.LayoutParams(colWidth, -2));
        }
        table.addView(row, new LinearLayout.LayoutParams(-2, -2));
    }

    private void addParagraph(LinearLayout column, List<String> lines) {
        if (lines.isEmpty()) return;
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < lines.size(); i += 1) {
            if (i > 0) joined.append('\n');
            joined.append(lines.get(i));
        }
        lines.clear();
        TextView view = new TextView(context);
        setRichText(view, joined.toString());
        view.setTextColor(NativeTheme.foreground(context));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        view.setTypeface(NativeTheme.bodyTypeface());
        view.setLineSpacing(dp(3), 1.35f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(4);
        params.bottomMargin = dp(2);
        column.addView(view, params);
    }

    private void addHeading(LinearLayout column, String text) {
        TextView view = new TextView(context);
        setRichText(view, text);
        view.setTextColor(NativeTheme.foreground(context));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        view.setTypeface(NativeTheme.titleTypeface());
        view.setLineSpacing(dp(3), 1.3f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        params.bottomMargin = dp(2);
        column.addView(view, params);
    }

    private void addList(LinearLayout column, List<String> bullets, List<String> numbers, boolean ordered) {
        if (bullets == null || numbers == null) return;
        List<String> items = ordered ? numbers : bullets;
        if (items.isEmpty()) return;
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(-1, -2);
        listParams.topMargin = dp(2);
        listParams.bottomMargin = dp(2);
        listParams.leftMargin = dp(2);
        int counter = 0;
        for (int i = 0; i < items.size(); i += 1) {
            String rawItem = items.get(i) == null ? "" : items.get(i);
            boolean nested = rawItem.startsWith("\u0001");
            String itemText = nested ? rawItem.substring(1) : rawItem;
            counter += 1;
            boolean taskOpen = itemText.startsWith("[ ] ") || itemText.equals("[ ]");
            boolean taskDone = itemText.startsWith("[x] ") || itemText.startsWith("[X] ")
                || itemText.equals("[x]") || itemText.equals("[X]");
            if (taskOpen) itemText = itemText.length() > 4 ? itemText.substring(4) : "";
            else if (taskDone) itemText = itemText.length() > 4 ? itemText.substring(4) : "";
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.TOP);
            TextView marker = new TextView(context);
            String markerText;
            if (taskOpen) markerText = "☐";
            else if (taskDone) markerText = "☑";
            else if (ordered) markerText = counter + ".";
            else markerText = nested ? "◦" : "•";
            marker.setText(markerText);
            marker.setTextColor(taskDone ? NativeTheme.BLUE : NativeTheme.secondary(context));
            marker.setTextSize(TypedValue.COMPLEX_UNIT_SP, ordered || taskOpen || taskDone ? 13f : 13f);
            marker.setTypeface(NativeTheme.bodyTypeface());
            marker.setPadding(0, dp(2), dp(8), 0);
            row.addView(marker, new LinearLayout.LayoutParams(dp(ordered ? 24 : 16), -2));
            TextView content = new TextView(context);
            setRichText(content, itemText);
            content.setTextColor(NativeTheme.foreground(context));
            content.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            content.setTypeface(NativeTheme.bodyTypeface());
            content.setLineSpacing(dp(3), 1.32f);
            row.addView(content, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.topMargin = dp(2);
            if (nested) rowParams.leftMargin = dp(16);
            list.addView(row, rowParams);
        }
        column.addView(list, listParams);
        items.clear();
    }

    private void addCodeBlock(LinearLayout column, List<String> lines) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < lines.size(); i += 1) {
            if (i > 0) text.append('\n');
            text.append(lines.get(i));
        }
        TextView code = buildCodeBlock(text.toString());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(6);
        params.bottomMargin = dp(4);
        column.addView(code, params);
        lines.clear();
    }

    private void addQuote(LinearLayout column, String text) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        View bar = new View(context);
        bar.setBackgroundColor(NativeTheme.isDark(context) ? 0x55FFFFFF : 0x33000000);
        row.addView(bar, new LinearLayout.LayoutParams(dp(3), -1));
        TextView view = new TextView(context);
        setRichText(view, text);
        view.setTextColor(NativeTheme.secondary(context));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        view.setTypeface(NativeTheme.bodyTypeface());
        view.setLineSpacing(dp(3), 1.3f);
        view.setPadding(dp(10), dp(2), 0, dp(2));
        row.addView(view, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(4);
        params.bottomMargin = dp(4);
        column.addView(row, params);
    }

    private CharSequence inline(String source) {
        String text = source == null ? "" : source;
        SpannableStringBuilder out = new SpannableStringBuilder();
        Matcher matcher = INLINE_MARKDOWN.matcher(text);
        int last = 0;
        while (matcher.find()) {
            out.append(text, last, matcher.start());
            if (matcher.group(1) != null || matcher.group(2) != null) {
                String value = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
                int start = out.length();
                out.append(value);
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (matcher.group(3) != null) {
                int start = out.length();
                out.append(matcher.group(3));
                out.setSpan(new StrikethroughSpan(), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (matcher.group(4) != null) {
                int start = out.length();
                out.append(matcher.group(4));
                out.setSpan(new TypefaceSpan("monospace"), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(NativeTheme.BLUE), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (matcher.group(5) != null) {
                String label = matcher.group(5);
                String url = matcher.group(6) == null ? "" : matcher.group(6);
                int start = out.length();
                out.append(label.isEmpty() ? url : label);
                if (!url.isEmpty()) {
                    out.setSpan(new URLSpan(url), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    out.setSpan(new UnderlineSpan(), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                out.setSpan(new ForegroundColorSpan(NativeTheme.BLUE), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new StyleSpan(Typeface.NORMAL), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (matcher.group(7) != null || matcher.group(8) != null) {
                String value = matcher.group(7) != null ? matcher.group(7) : matcher.group(8);
                int start = out.length();
                out.append(value);
                out.setSpan(new StyleSpan(Typeface.ITALIC), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            last = matcher.end();
        }
        out.append(text, last, text.length());
        return out;
    }

    /** Set inline markdown on a TextView; link-bearing text gets clickable spans. */
    private void setRichText(TextView view, String text) {
        CharSequence value = inline(text);
        view.setText(value);
        boolean hasLink = false;
        CharSequence raw = view.getText();
        if (raw instanceof Spanned) {
            URLSpan[] links = ((Spanned) raw).getSpans(0, raw.length(), URLSpan.class);
            hasLink = links != null && links.length > 0;
        }
        if (hasLink) {
            view.setTextIsSelectable(false);
            view.setMovementMethod(LinkMovementMethod.getInstance());
            view.setHighlightColor(0x00000000);
        } else {
            view.setMovementMethod(null);
            view.setTextIsSelectable(true);
        }
    }

    // --------------------------------------------------------------- helpers

    private static String stateLabel(String state) {
        if (state == null) return "运行中";
        switch (state) {
            case "running": return "运行中";
            case "waiting": return "等待投喂";
            case "ok": return "完成";
            case "skipped": return "跳过";
            case "failed": return "失败";
            case "done": return "已完成";
            case "cancelled": return "已取消";
            case "error": return "出错";
            default: return "运行中";
        }
    }

    private int stateColor(String state) {
        if (state == null) return NativeTheme.BLUE;
        switch (state) {
            case "running":
            case "waiting":
                return NativeTheme.BLUE;
            case "ok":
            case "done":
                return COLOR_OK;
            case "skipped":
            case "cancelled":
                return NativeTheme.tertiary(context);
            case "failed":
            case "error":
                return COLOR_ERR;
            default:
                return NativeTheme.BLUE;
        }
    }

    private int dp(float value) {
        return NativeTheme.dp(context, value);
    }

    private int navBar() {
        int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

    /** Extra colors that depend on the theme. */
    private static final class ColorMix {
        static int errorBg(Context context) {
            return NativeTheme.isDark(context) ? 0x24E5484D : 0x14E5484D;
        }
    }

    // --------------------------------------------------------------- public

    /** Consume back for internal sub-views; false lets the host close the page. */
    View tourHeader() {
        return this.headerBar;
    }

    View tourThread() {
        return this.threadScroll;
    }

    View tourComposer() {
        return this.composerWrap;
    }

    boolean handleBack() {
        if (lightbox != null) {
            hideLightbox();
            return true;
        }
        if (settingsOverlay.getVisibility() == VISIBLE) {
            hideSettings();
            return true;
        }
        if (quickMenu != null && quickMenu.isShowing()) {
            quickMenu.dismiss();
            return true;
        }
        if (historyOpen) {
            closeHistory();
            return true;
        }
        return false;
    }

    void destroy() {
        if (destroyed) return;
        destroyed = true;
        try {
            if (quickMenu != null) quickMenu.dismiss();
        } catch (Throwable ignored) {
        }
        main.removeCallbacksAndMessages(null);
        try {
            cardPool.shutdownNow();
        } catch (Throwable ignored) {
        }
        engine.destroy();
        bitmaps.evictAll();
    }
}
