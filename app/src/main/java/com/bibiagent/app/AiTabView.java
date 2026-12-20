package com.bibiagent.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.function.IntConsumer;

/**
 * Full native port of the desktop AI companion sidebar (src/agent/AiSidebar.tsx
 * + aiSidebar.css). Shows the quick-draft summary, structured insights, the
 * chapter clip guide with preview frames and a live timeline head, the rating
 * card, and all loading / legacy / error states on top of {@link SidebarAiService}.
 */
final class AiTabView extends FrameLayout {
    interface SeekListener {
        void onSeek(long positionMs);
    }

    private static final int FRAME_MAX_PER_BATCH = 3;

    // desktop aiSidebar.css tokens (light / dark)
    private final int colBg;
    private final int colSurface;
    private final int colSurface2;
    private final int colSurface3;
    private final int colText;
    private final int colTextDim;
    private final int colTextFaint;
    private final int colAccent;
    private final int colAccentSoft;
    private final int colLine;
    private final int colTlLine;
    private final int colDanger;
    private final int colSuccess;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ScrollView scrollView;
    private final LinearLayout content;
    private final LinearLayout feed;
    private final TextView noticeView;
    private final LinearLayout noticeRow;

    // gesture wiring kept from the original tab placeholder
    private ContentScrollListener scrollListener;
    private float swipeDownX;
    private float swipeDownY;
    private boolean swipeHorizontal;
    private IntConsumer swipeListener;
    private boolean swipeTracking;

    // runtime
    private AgentEngine engine;
    private SidebarAiService sidebar;
    private VideoItem item;
    private String bvid = "";
    private SeekListener seekListener;
    private boolean bound;
    private boolean destroyed;

    private JSONObject bundle;
    private boolean bundleLoaded;
    private boolean analyzing;
    private String analyzeError = "";
    private String rating = "";
    private boolean ratingCardShown;
    private boolean endedFlag;
    private long posMs;
    private long durMs;
    private boolean playing;
    private long lastCid = -1L;

    private final Runnable noticeHide = new Runnable() {
        @Override
        public void run() {
            if (!destroyed) clearNotice();
        }
    };

    private final SidebarAiService.Listener sidebarListener = new SidebarAiService.Listener() {
        @Override
        public void onSidebarChanged(String changedBvid) {
            if (destroyed || !bound || changedBvid == null || !changedBvid.equals(bvid)) return;
            main.post(new Runnable() {
                @Override
                public void run() {
                    refreshBundleFromService();
                }
            });
        }
    };

    private final ExecutorService actionPool = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable task) {
            Thread t = new Thread(task, "bibiagent-ai-tab");
            t.setDaemon(true);
            return t;
        }
    });
    private final ExecutorService previewPool = Executors.newFixedThreadPool(3, new ThreadFactory() {
        @Override
        public Thread newThread(Runnable task) {
            Thread t = new Thread(task, "bibiagent-ai-frame");
            t.setDaemon(true);
            return t;
        }
    });

    // preview frames
    private long frameEpoch = 1L;
    private final Set<String> requestedFrames = new HashSet<>();
    private final Map<Long, FrameState> frames = new ConcurrentHashMap<>();
    private final Map<Long, List<ThumbView>> thumbsByMs = new ConcurrentHashMap<>();

    // per-render views
    private final List<ClipRow> clipRows = new ArrayList<>();
    private RailView rail;
    private TextView nowView;
    private float[] timelineTops = new float[0];
    private float timelineHeight;
    private boolean polling;
    private final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!polling || destroyed) return;
            refreshBundleFromService();
            if (polling && !destroyed) main.postDelayed(this, 250L);
        }
    };

    AiTabView(Context context) {
        super(context);
        this.context = context;
        boolean dark = NativeTheme.isDark(context);
        this.colBg = dark ? 0xFF0F1013 : 0xFFF3EFE7;
        this.colSurface = dark ? 0xFF18191E : 0xFFFFFCF6;
        this.colSurface2 = dark ? 0xFF1F2026 : 0xFFF7F2E9;
        this.colSurface3 = dark ? 0xFF27282F : 0xFFEEE8DD;
        this.colText = dark ? 0xFFF1EEE6 : 0xFF202126;
        this.colTextDim = dark ? 0xFFB3AFA6 : 0xFF6F6C66;
        this.colTextFaint = dark ? 0xFF7D7971 : 0xFFA29D94;
        this.colAccent = dark ? 0xFF8AA7FF : 0xFF2F5BEA;
        this.colAccentSoft = dark ? 0xFF1D2742 : 0xFFE8ECFF;
        this.colLine = dark ? 0x17FFFFFF : 0x1A1F1C17;
        this.colTlLine = dark ? 0x2BFFFFFF : 0x261F1C17;
        this.colDanger = dark ? 0xFFFF7F78 : 0xFFD54848;
        this.colSuccess = dark ? 0xFF6AD3A2 : 0xFF2C8B62;
        this.swipeDownX = 0.0f;
        this.swipeDownY = 0.0f;
        this.swipeTracking = false;
        this.swipeHorizontal = false;
        setBackgroundColor(colBg);

        FrameLayout contentHost = new FrameLayout(context);
        contentHost.setBackgroundColor(colBg);
        addView(contentHost, new FrameLayout.LayoutParams(-1, -1));

        this.scrollView = new ScrollView(context);
        scrollView.setClipToPadding(false);
        scrollView.setFillViewport(true);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        scrollView.setPadding(0, dp(56f), 0, 0);
        scrollView.setOnScrollChangeListener(new OnScrollChangeListener() {
            @Override
            public void onScrollChange(View view, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                int dy = scrollY - oldScrollY;
                if (dy != 0 && scrollListener != null) scrollListener.onContentScroll(dy, scrollY);
            }
        });
        contentHost.addView(scrollView, new FrameLayout.LayoutParams(-1, -1));

        this.content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(colBg);
        content.setPadding(0, 0, 0, dp(110f));
        scrollView.addView(content, new ScrollView.LayoutParams(-1, -2));

        // notice (desktop .ai-notice): left danger bar + danger text, auto hides
        this.noticeRow = new LinearLayout(context);
        noticeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams noticeRowParams = new LinearLayout.LayoutParams(-1, -2);
        noticeRowParams.leftMargin = dp(16f);
        noticeRowParams.rightMargin = dp(16f);
        noticeRowParams.topMargin = dp(12f);
        noticeRow.setLayoutParams(noticeRowParams);
        noticeRow.setVisibility(GONE);
        this.noticeView = new TextView(context);
        noticeView.setTextColor(colDanger);
        noticeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        noticeView.setTypeface(NativeTheme.bodyTypeface());
        noticeView.setPadding(dp(11f), dp(3f), 0, dp(3f));
        noticeView.setBackground(new LeftBarDrawable(colDanger, dp(2f)));
        noticeView.setLineSpacing(dp(2f), 1.12f);
        noticeRow.addView(noticeView, new LinearLayout.LayoutParams(-1, -2));
        content.addView(noticeRow);

        this.feed = new LinearLayout(context);
        feed.setOrientation(LinearLayout.VERTICAL);
        content.addView(feed, new LinearLayout.LayoutParams(-1, -2));

        // frosted header bar (same treatment as the other player tabs)
        FrostedBackdropView headerBlur = new FrostedBackdropView(context);
        headerBlur.setSource(contentHost);
        headerBlur.setSolidColor(NativeTheme.solidGlassColor(context));
        headerBlur.setFrameIntervalMs(30L);
        headerBlur.setBlurRadiusDp(44.0f);
        headerBlur.setGpuBlurEnabled(false);
        FrameLayout.LayoutParams headerBlurParams = new FrameLayout.LayoutParams(-1, NativeTheme.dp(context, 56.0f));
        headerBlurParams.gravity = Gravity.TOP;
        addView(headerBlur, headerBlurParams);

        FrameLayout headerBar = new FrameLayout(context);
        headerBar.setBackgroundColor(NativeTheme.glassBarColor(context));
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(-1, NativeTheme.dp(context, 56.0f));
        headerParams.gravity = Gravity.TOP;
        addView(headerBar, headerParams);
        TextView headerTitle = new TextView(context);
        headerTitle.setText("AI 陪看");
        headerTitle.setTextColor(NativeTheme.foreground(context));
        headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        headerTitle.setTypeface(NativeTheme.bodyTypeface());
        headerTitle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams headerTitleParams = new FrameLayout.LayoutParams(-2, -1);
        headerTitleParams.leftMargin = NativeTheme.dp(context, 18.0f);
        headerBar.addView(headerTitle, headerTitleParams);
        View headerLine = new View(context);
        headerLine.setBackgroundColor(NativeTheme.hairline(context));
        FrameLayout.LayoutParams headerLineParams = new FrameLayout.LayoutParams(-1, Math.max(1, NativeTheme.dp(context, 0.5f)));
        headerLineParams.gravity = Gravity.BOTTOM;
        headerLineParams.leftMargin = NativeTheme.dp(context, 18.0f);
        headerLineParams.rightMargin = NativeTheme.dp(context, 18.0f);
        headerBar.addView(headerLine, headerLineParams);

        buildEmptyLoading();
    }

    // ------------------------------------------------------------ binding

    void bind(AgentEngine engine, VideoItem item, long positionMs, long durationMs, boolean playing,
              SeekListener seekListener) {
        if (destroyed) return;
        if (this.sidebar != null) this.sidebar.removeListener(sidebarListener);
        this.engine = engine;
        this.sidebar = engine == null ? null : engine.sidebar();
        this.item = item;
        this.bvid = item == null || item.bvid == null ? "" : item.bvid.trim();
        this.seekListener = seekListener;
        this.posMs = Math.max(0L, positionMs);
        this.durMs = Math.max(0L, durationMs);
        this.playing = playing;
        this.endedFlag = false;
        this.lastCid = item == null ? 0L : item.cid;
        this.bound = true;
        this.bundle = null;
        this.bundleLoaded = false;
        this.analyzing = false;
        this.analyzeError = "";
        this.rating = "";
        this.ratingCardShown = false;
        this.polling = false;
        main.removeCallbacks(pollRunnable);
        resetFrames();
        clearNotice();
        renderFeed();
        if (sidebar != null) sidebar.addListener(sidebarListener);
        if (bvid.isEmpty() || sidebar == null) {
            bundleLoaded = true;
            renderFeed();
            return;
        }
        startContextLoad();
    }

    private void startContextLoad() {
        final String id = bvid;
        final String key = videoKey();
        actionPool.execute(new Runnable() {
            @Override
            public void run() {
                JSONObject cached = null;
                try {
                    cached = sidebar.cachedBundle(id);
                } catch (Throwable ignored) {
                }
                final JSONObject result = cached;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed || !bound || !key.equals(videoKey())) return;
                        bundleLoaded = true;
                        if (result != null) {
                            acceptBundle(result);
                            renderFeed();
                            syncPolling();
                            String phase = result.optString("phase", "ready");
                            if ("draft".equals(phase) || "enriching".equals(phase)) {
                                runAnalyze(id, false);
                            }
                        } else {
                            renderFeed();
                            runAnalyze(id, false);
                        }
                    }
                });
            }
        });
    }

    private void runAnalyze(final String id, final boolean force) {
        if (sidebar == null || id == null || id.isEmpty()) return;
        final String key = videoKey();
        analyzing = true;
        analyzeError = "";
        renderFeed();
        actionPool.execute(new Runnable() {
            @Override
            public void run() {
                JSONObject result = null;
                String error = "";
                try {
                    result = sidebar.analyze(id, force);
                } catch (Throwable err) {
                    error = messageOf(err);
                }
                final JSONObject bundleResult = result;
                final String errorResult = error;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed || !bound || !key.equals(videoKey())) return;
                        analyzing = false;
                        if (!errorResult.isEmpty()) {
                            analyzeError = errorResult;
                        } else {
                            analyzeError = "";
                            if (bundleResult != null) {
                                if (force) bundle = bundleResult;
                                else acceptBundle(bundleResult);
                            }
                        }
                        syncPolling();
                        renderFeed();
                    }
                });
            }
        });
    }

    private void refreshBundleFromService() {
        if (destroyed || !bound || sidebar == null || bvid.isEmpty()) return;
        final String id = bvid;
        final String key = videoKey();
        if (actionPool.isShutdown()) return;
        actionPool.execute(new Runnable() {
            @Override
            public void run() {
                JSONObject next = null;
                try {
                    next = sidebar.cachedBundle(id);
                } catch (Throwable ignored) {
                }
                final JSONObject result = next;
                if (result == null) return;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed || !bound || !key.equals(videoKey())) return;
                        if (acceptBundle(result)) {
                            renderFeed();
                            syncPolling();
                        }
                    }
                });
            }
        });
    }

    private boolean acceptBundle(JSONObject next) {
        if (next == null) return false;
        if (bundle != null) {
            String prevBvid = bundle.optString("bvid", "");
            String nextBvid = next.optString("bvid", "");
            if (!prevBvid.isEmpty() && !nextBvid.isEmpty() && !prevBvid.equals(nextBvid)) return false;
            int prevRev = bundle.optInt("revision", 0);
            int nextRev = next.optInt("revision", 0);
            if (nextRev != prevRev) {
                if (nextRev <= prevRev) return false;
            } else if (bundle.has("revision") || !next.has("revision")) {
                String prevPhase = bundle.optString("phase", "");
                String nextPhase = next.optString("phase", "");
                if (prevPhase.equals(nextPhase)) return false;
            }
        }
        bundle = next;
        return true;
    }

    private void syncPolling() {
        boolean should = bound && !bvid.isEmpty() && bundle != null
            && ("draft".equals(bundle.optString("phase", "")) || "enriching".equals(bundle.optString("phase", "")));
        if (should && !polling) {
            polling = true;
            main.postDelayed(pollRunnable, 250L);
        } else if (!should) {
            polling = false;
            main.removeCallbacks(pollRunnable);
        }
    }

    private String videoKey() {
        long cid = item == null ? 0L : item.cid;
        return bvid + ":" + cid;
    }

    // ------------------------------------------------------------ playback

    void updatePlayback(long positionMs, long durationMs, boolean playing) {
        if (destroyed || !bound) return;
        this.posMs = Math.max(0L, positionMs);
        if (durationMs > 0) this.durMs = durationMs;
        this.playing = playing;
        long cid = item == null ? 0L : item.cid;
        if (cid != lastCid) {
            lastCid = cid;
            resetFrames();
            renderFeed();
            return;
        }
        if (playing && endedFlag && durMs > 0 && posMs < durMs - 2500) endedFlag = false;
        applyProgress();
    }

    void notifyEnded() {
        if (destroyed || !bound) return;
        endedFlag = true;
        applyProgress();
    }

    private boolean computeEnded() {
        if (endedFlag) return true;
        return durMs > 0 && posMs >= Math.max(0L, durMs - 2500L);
    }

    private boolean shouldShowRating() {
        return !rating.isEmpty() || (bound && !bvid.isEmpty() && computeEnded());
    }

    private void applyProgress() {
        if (!bound) return;
        float positionS = Math.max(0f, posMs / 1000f);
        if (nowView != null) nowView.setText(clock(positionS));
        if (!clipRows.isEmpty()) {
            List<Double> starts = new ArrayList<>();
            for (ClipRow row : clipRows) {
                starts.add(row.startS);
                boolean passed = positionS >= row.startS;
                if (passed != row.passed) {
                    row.passed = passed;
                    row.applyPassed();
                }
            }
            if (rail != null && timelineTops.length > 0) {
                float y = timelineY(positionS, starts);
                boolean pastLast = positionS >= clipRows.get(clipRows.size() - 1).startS;
                boolean headVisible = !pastLast && positionS > 0.05f;
                boolean[] flags = new boolean[clipRows.size()];
                for (int i = 0; i < clipRows.size(); i += 1) flags[i] = clipRows.get(i).passed;
                rail.updateProgress(y, headVisible, flags);
            }
        }
        boolean show = shouldShowRating();
        if (show != ratingCardShown) renderFeed();
    }

    private float timelineY(float positionS, List<Double> times) {
        int n = Math.min(timelineTops.length, times.size());
        if (n == 0) return 0f;
        if (positionS <= 0f) return 0f;
        double first = times.get(0);
        if (positionS <= first) {
            return (float) (timelineTops[0] * (positionS / Math.max(first, 0.001)));
        }
        for (int i = 0; i < n - 1; i += 1) {
            double next = times.get(i + 1);
            if (positionS <= next) {
                double span = next - times.get(i);
                double ratio = span > 0 ? (positionS - times.get(i)) / span : 1.0;
                return (float) (timelineTops[i] + (timelineTops[i + 1] - timelineTops[i]) * ratio);
            }
        }
        return timelineTops[n - 1];
    }

    private void seekTo(double startSeconds) {
        if (seekListener == null) return;
        try {
            seekListener.onSeek(Math.max(0L, Math.round(startSeconds * 1000.0)));
        } catch (Throwable err) {
            showNotice(messageOf(err));
        }
    }

    private void rateVideo(String verdict) {
        if (bvid.isEmpty() || !rating.isEmpty()) return;
        final String key = videoKey();
        rating = verdict;
        renderFeed();
        final JSONArray tags = bundle == null ? new JSONArray() : (bundle.optJSONArray("tags") == null ? new JSONArray() : bundle.optJSONArray("tags"));
        actionPool.execute(new Runnable() {
            @Override
            public void run() {
                String error = "";
                try {
                    sidebar.rate(bvid, verdict, tags);
                } catch (Throwable err) {
                    error = messageOf(err);
                }
                final String failure = error;
                if (failure.isEmpty()) return;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed || !bound || !key.equals(videoKey())) return;
                        rating = "";
                        renderFeed();
                        showNotice(failure);
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ notice

    private void showNotice(String text) {
        if (destroyed) return;
        noticeView.setText(text == null ? "操作失败" : text);
        noticeRow.setVisibility(VISIBLE);
        main.removeCallbacks(noticeHide);
        main.postDelayed(noticeHide, 3200L);
    }

    private void clearNotice() {
        main.removeCallbacks(noticeHide);
        noticeRow.setVisibility(GONE);
        noticeView.setText("");
    }

    // ------------------------------------------------------------ preview frames

    private static final class FrameState {
        Bitmap bitmap;
        boolean loading;
        boolean cached;
        boolean error;
    }

    private void resetFrames() {
        frameEpoch += 1L;
        requestedFrames.clear();
        frames.clear();
        thumbsByMs.clear();
    }

    private void ensureFrames() {
        if (bvid.isEmpty() || bundle == null || sidebar == null) return;
        String bundleBvid = bundle.optString("bvid", "");
        if (!bundleBvid.isEmpty() && !bundleBvid.equals(bvid)) return;
        List<JsonClip> clips = clipsOf(bundle);
        if (clips.isEmpty()) return;
        Set<Long> unique = new LinkedHashSet<>();
        for (JsonClip clip : clips) {
            long ms = Math.round(clip.startS * 1000.0);
            if (ms >= 0) unique.add(ms);
        }
        final long cid = item == null ? 0L : item.cid;
        final long epoch = frameEpoch;
        final String id = bvid;
        List<Long> queue = new ArrayList<>();
        for (Long ms : unique) {
            String key = frameKey(id, cid, ms);
            if (requestedFrames.contains(key)) continue;
            requestedFrames.add(key);
            FrameState state = new FrameState();
            state.loading = true;
            frames.put(ms, state);
            applyFrameState(ms);
            queue.add(ms);
        }
        if (queue.isEmpty()) return;
        for (final Long ms : queue) {
            final String key = frameKey(id, cid, ms);
            previewPool.execute(new Runnable() {
                @Override
                public void run() {
                    loadFrame(id, cid, ms, epoch, key);
                }
            });
        }
    }

    private String frameKey(String id, long cid, long ms) {
        return id + ":" + cid + ":" + ms;
    }

    private void loadFrame(final String id, final long cid, final long ms, final long epoch, final String key) {
        final long requestCid = cid > 0 ? cid : (item == null ? 0L : item.cid);
        try {
            JSONObject result = sidebar.previewFrame(id, requestCid, ms / 1000.0);
            String dataUrl = result == null ? "" : result.optString("data_url", "");
            if (dataUrl == null || dataUrl.isEmpty()) throw new IllegalStateException("没有预览图");
            int comma = dataUrl.indexOf(',');
            String encoded = comma >= 0 ? dataUrl.substring(comma + 1) : dataUrl;
            byte[] bytes = Base64.decode(encoded, Base64.DEFAULT);
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bitmap == null) throw new IllegalStateException("预览图解析失败");
            final FrameState done = new FrameState();
            done.bitmap = bitmap;
            done.cached = result != null && result.optBoolean("cached", false);
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (destroyed || epoch != frameEpoch) return;
                    frames.put(ms, done);
                    applyFrameState(ms);
                }
            });
        } catch (Throwable err) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (destroyed || epoch != frameEpoch) return;
                    requestedFrames.remove(key);
                    FrameState state = new FrameState();
                    state.error = true;
                    frames.put(ms, state);
                    applyFrameState(ms);
                }
            });
        }
    }

    private void applyFrameState(long ms) {
        List<ThumbView> list = thumbsByMs.get(ms);
        if (list == null) return;
        FrameState state = frames.get(ms);
        for (ThumbView thumb : list) thumb.apply(state);
    }

    // ------------------------------------------------------------ feed rendering

    private void buildEmptyLoading() {
        feed.removeAllViews();
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, dp(120f), 0, dp(60f));
        DotsView dots = new DotsView(context, colAccent);
        box.addView(dots, new LinearLayout.LayoutParams(dp(30f), dp(8f)));
        TextView label = new TextView(context);
        label.setText("正在连接当前视频…");
        label.setTextColor(colTextFaint);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        label.setTypeface(NativeTheme.bodyTypeface());
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(12f);
        box.addView(label, lp);
        feed.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    private void renderFeed() {
        if (destroyed) return;
        int keepY = scrollView.getScrollY();
        boolean hadFeed = feed.getChildCount() > 0;
        feed.removeAllViews();
        clipRows.clear();
        rail = null;
        nowView = null;
        timelineTops = new float[0];
        timelineHeight = 0f;
        thumbsByMs.clear();

        ratingCardShown = shouldShowRating();

        if (!bound) {
            buildEmptyLoading();
            return;
        }
        if (bvid.isEmpty()) {
            if (bundle == null && !bundleLoaded) {
                buildEmptyLoading();
                return;
            }
            addSection(buildUnsupported());
            restoreScroll(keepY, hadFeed);
            return;
        }
        if (bundle == null && !bundleLoaded) {
            buildEmptyLoading();
            return;
        }

        List<View> sections = new ArrayList<>();
        if (bundle != null) {
            String warning = bundle.optString("agent_warning", "");
            if (warning != null && !warning.trim().isEmpty()) {
                sections.add(buildWarningSection(warning.trim()));
            }
        }
        List<JsonBlock> blocks = overviewOf(bundle);
        if (bundle != null && !blocks.isEmpty()) {
            sections.add(buildHeroSection(blocks));
        }
        JsonInsights insights = insightsOf(bundle);
        if (insights != null) {
            sections.add(buildInsightsSection(insights));
        }
        if (bundle == null && bundleLoaded && !analyzeError.isEmpty() && !analyzing) {
            sections.add(buildErrorCard());
        }
        if (bundle == null && bundleLoaded && !(!analyzeError.isEmpty() && !analyzing)) {
            sections.add(buildSkeletonCard());
        }
        List<JsonClip> clips = clipsOf(bundle);
        if (bundle != null && !clips.isEmpty()) {
            sections.add(buildClipsSection(clips));
        }
        if (ratingCardShown) {
            sections.add(buildRateSection());
        }
        for (int i = 0; i < sections.size(); i += 1) {
            addSection(sections.get(i), i < sections.size() - 1);
        }
        restoreScroll(keepY, hadFeed);
        if (bundle != null) {
            ensureFrames();
            applyProgressDeferred();
        }
    }

    private void restoreScroll(final int y, boolean hadFeed) {
        if (!hadFeed || y <= 0) return;
        content.post(new Runnable() {
            @Override
            public void run() {
                if (destroyed) return;
                int max = Math.max(0, content.getHeight() - (scrollView.getHeight() - scrollView.getPaddingTop() - scrollView.getPaddingBottom()));
                scrollView.scrollTo(0, Math.min(y, max));
            }
        });
    }

    private void applyProgressDeferred() {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!destroyed && bound) applyProgress();
            }
        });
    }

    private void addSection(View section) {
        addSection(section, true);
    }

    private void addSection(View section, boolean divider) {
        feed.addView(section, new LinearLayout.LayoutParams(-1, -2));
        if (divider) {
            View line = new View(context);
            line.setBackgroundColor(colLine);
            feed.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f))));
        }
    }

    private LinearLayout baseSection() {
        LinearLayout sec = new LinearLayout(context);
        sec.setOrientation(LinearLayout.VERTICAL);
        sec.setPadding(dp(16f), dp(16f), dp(16f), dp(15f));
        return sec;
    }

    private LinearLayout sectionTitle(String name, View right) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.BOTTOM);
        row.setBaselineAligned(true);
        TextView title = new TextView(context);
        title.setText(name);
        title.setTextColor(colText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        title.setTypeface(NativeTheme.boldTypeface());
        title.setSingleLine(true);
        title.setIncludeFontPadding(false);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        if (right != null) {
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
            rp.leftMargin = dp(8f);
            row.addView(right, rp);
        }
        return row;
    }

    private View buildUnsupported() {
        LinearLayout sec = baseSection();
        TextView text = new TextView(context);
        text.setText("当前播放的不是 B 站视频，AI 陪看暂时用不了。打开一个带 BV 号的视频后再试。");
        text.setTextColor(colTextDim);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        text.setTypeface(NativeTheme.bodyTypeface());
        applyLineHeight(text, 12.5f, 1.7f);
        sec.addView(text, new LinearLayout.LayoutParams(-1, -2));
        return sec;
    }

    private View buildWarningSection(String warning) {
        FlowLayout flow = new FlowLayout(context, dp(8f), dp(2f));
        flow.setPadding(dp(16f), dp(0f), dp(16f), dp(10f));
        LinearLayout wrap = new LinearLayout(context);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(flow, new LinearLayout.LayoutParams(-1, -2));

        TextView message = new TextView(context);
        message.setText(warning);
        message.setTextColor(colDanger);
        message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        message.setTypeface(NativeTheme.boldTypeface());
        applyLineHeight(message, 11.5f, 1.65f);
        flow.addView(message);

        TextView action = new TextView(context);
        action.setText(analyzing ? "正在重新分析…" : "重新分析");
        action.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        action.setTypeface(NativeTheme.boldTypeface());
        action.setTextColor(analyzing ? colTextFaint : colAccent);
        action.setEnabled(!analyzing);
        action.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                if (!analyzing) runAnalyze(bvid, true);
            }
        });
        flow.addView(action);
        return wrap;
    }

    private View buildHeroSection(List<JsonBlock> blocks) {
        LinearLayout sec = baseSection();
        LinearLayout title = sectionTitle("视频速览", null);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.bottomMargin = dp(10f);
        sec.addView(title, titleParams);
        for (int i = 0; i < blocks.size(); i += 1) {
            JsonBlock block = blocks.get(i);
            TextView para = new TextView(context);
            para.setText(block.text);
            para.setTextColor(colText);
            para.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            para.setTypeface(NativeTheme.bodyTypeface());
            applyLineHeight(para, 13.5f, 1.8f);
            para.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) lp.topMargin = dp(17f);
            sec.addView(para, lp);
        }
        return sec;
    }

    private View buildInsightsSection(JsonInsights insights) {
        LinearLayout sec = baseSection();
        TextView topic = null;
        if (insights.title != null && !insights.title.isEmpty()) {
            topic = new TextView(context);
            topic.setText(insights.title);
            topic.setTextColor(colTextFaint);
            topic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            topic.setTypeface(NativeTheme.bodyTypeface());
            topic.setSingleLine(true);
            topic.setEllipsize(TextUtils.TruncateAt.END);
            topic.setMaxWidth(dp(190f));
            topic.setGravity(Gravity.END);
        }
        LinearLayout title = sectionTitle(insights.label == null || insights.label.isEmpty() ? "信息点" : insights.label, topic);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.bottomMargin = dp(10f);
        sec.addView(title, titleParams);

        LinearLayout sectionsBox = new LinearLayout(context);
        sectionsBox.setOrientation(LinearLayout.VERTICAL);
        for (int s = 0; s < insights.sections.size(); s += 1) {
            JsonInsightSection section = insights.sections.get(s);
            LinearLayout secBox = new LinearLayout(context);
            secBox.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams secBoxLp = new LinearLayout.LayoutParams(-1, -2);
            if (s > 0) secBoxLp.topMargin = dp(14f);
            sectionsBox.addView(secBox, secBoxLp);

            TextView secTitle = new TextView(context);
            secTitle.setText(section.title);
            secTitle.setTextColor(colTextFaint);
            secTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            secTitle.setTypeface(NativeTheme.boldTypeface());
            secTitle.setLetterSpacing(0.04f);
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(-1, -2);
            stLp.bottomMargin = dp(6f);
            secBox.addView(secTitle, stLp);

            LinearLayout itemsBox = new LinearLayout(context);
            itemsBox.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < section.items.size(); i += 1) {
                JsonInsightItem item = section.items.get(i);
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.TOP);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) rowLp.topMargin = dp(7f);
                itemsBox.addView(row, rowLp);

                FrameLayout bulletCol = new FrameLayout(context);
                row.addView(bulletCol, new LinearLayout.LayoutParams(dp(12f), -2));
                View dot = new View(context);
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(withAlpha(colAccent, 0.62f));
                dot.setBackground(dotBg);
                FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(4f), dp(4f));
                dotLp.leftMargin = dp(1f);
                dotLp.topMargin = dp(9f);
                bulletCol.addView(dot, dotLp);

                TextView body = new TextView(context);
                SpannableStringBuilder sb = new SpannableStringBuilder();
                if (!item.title.isEmpty()) {
                    int start = sb.length();
                    sb.append(item.title);
                    sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new ForegroundColorSpan(colText), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (!item.title.isEmpty() && !item.text.isEmpty()) {
                    int start = sb.length();
                    sb.append("：");
                    sb.setSpan(new ForegroundColorSpan(colTextFaint), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (!item.text.isEmpty()) {
                    int start = sb.length();
                    sb.append(item.text);
                    sb.setSpan(new ForegroundColorSpan(colTextDim), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                body.setText(sb);
                body.setTextColor(colText);
                body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                body.setTypeface(NativeTheme.bodyTypeface());
                applyLineHeight(body, 13f, 1.7f);
                row.addView(body, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            secBox.addView(itemsBox, new LinearLayout.LayoutParams(-1, -2));
        }
        sec.addView(sectionsBox, new LinearLayout.LayoutParams(-1, -2));
        return sec;
    }

    private View buildErrorCard() {
        LinearLayout sec = baseSection();
        LinearLayout title = sectionTitle("视频速览", null);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.bottomMargin = dp(10f);
        sec.addView(title, titleParams);
        TextView msg = new TextView(context);
        msg.setText(analyzeError);
        msg.setTextColor(colTextDim);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        msg.setTypeface(NativeTheme.bodyTypeface());
        applyLineHeight(msg, 12.5f, 1.7f);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.bottomMargin = dp(9f);
        sec.addView(msg, mp);
        TextView retry = new TextView(context);
        retry.setText("重试");
        retry.setTextColor(colAccent);
        retry.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        retry.setTypeface(NativeTheme.boldTypeface());
        retry.setPaintFlags(retry.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        retry.setPadding(0, 0, 0, 0);
        retry.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                runAnalyze(bvid, true);
            }
        });
        sec.addView(retry, new LinearLayout.LayoutParams(-2, -2));
        return sec;
    }

    private View buildSkeletonCard() {
        LinearLayout sec = baseSection();
        sec.setMinimumHeight(dp(112f));
        LinearLayout title = sectionTitle("视频速览", null);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.bottomMargin = 0;
        sec.addView(title, titleParams);
        float[] widths = {1.0f, 0.72f, 0.46f};
        for (float fraction : widths) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, dp(9f));
            rowLp.topMargin = dp(11f);
            SkeletonLine line = new SkeletonLine(context, colSurface2, colSurface3);
            row.addView(line, new LinearLayout.LayoutParams(0, dp(9f), fraction));
            row.addView(new View(context), new LinearLayout.LayoutParams(0, dp(9f), 1f - fraction));
            sec.addView(row, rowLp);
        }
        return sec;
    }

    private View buildClipsSection(List<JsonClip> clips) {
        LinearLayout sec = baseSection();
        LinearLayout meta = new LinearLayout(context);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.BOTTOM);
        meta.setBaselineAligned(true);

        TextView count = new TextView(context);
        count.setText(clips.size() + " 段");
        count.setTextColor(colTextFaint);
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        count.setTypeface(NativeTheme.bodyTypeface());
        count.setSingleLine(true);
        count.setIncludeFontPadding(false);
        meta.addView(count, new LinearLayout.LayoutParams(-2, -2));

        TextView dot = new TextView(context);
        dot.setText("·");
        dot.setTextColor(colTextFaint);
        dot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        dot.setTypeface(NativeTheme.bodyTypeface());
        dot.setIncludeFontPadding(false);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(-2, -2);
        dotLp.leftMargin = dp(7f);
        dotLp.rightMargin = dp(3f);
        meta.addView(dot, dotLp);

        nowView = new TextView(context);
        nowView.setText(clock(posMs / 1000f));
        nowView.setTextColor(colAccent);
        nowView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        nowView.setTypeface(NativeTheme.boldTypeface());
        nowView.setSingleLine(true);
        nowView.setIncludeFontPadding(false);
        meta.addView(nowView, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout title = sectionTitle("片段导引", meta);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.bottomMargin = dp(10f);
        sec.addView(title, titleParams);

        if (!SidebarAiService.SIDEBAR_CLIPS_MODE_CHAPTERS.equals(bundle == null ? "" : bundle.optString("clips_mode", ""))) {
            FlowLayout legacy = new FlowLayout(context, dp(8f), dp(2f));
            LinearLayout.LayoutParams legacyLp = new LinearLayout.LayoutParams(-1, -2);
            legacyLp.bottomMargin = dp(10f);
            TextView label = new TextView(context);
            label.setText("旧版片段只标了精彩点，还没覆盖整期。");
            label.setTextColor(colTextFaint);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            label.setTypeface(NativeTheme.bodyTypeface());
            legacy.addView(label);
            TextView action = new TextView(context);
            action.setText(analyzing ? "正在重新分段…" : "重新分段");
            action.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            action.setTypeface(NativeTheme.boldTypeface());
            action.setTextColor(analyzing ? colTextFaint : colAccent);
            action.setEnabled(!analyzing);
            action.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View view) {
                    Haptics.tap(view);
                    if (!analyzing) runAnalyze(bvid, true);
                }
            });
            legacy.addView(action);
            sec.addView(legacy, legacyLp);
        }

        final FrameLayout highlights = new FrameLayout(context);
        final LinearLayout rowsBox = new LinearLayout(context);
        rowsBox.setOrientation(LinearLayout.VERTICAL);
        highlights.addView(rowsBox, new FrameLayout.LayoutParams(-1, -2));
        final RailView railView = new RailView(context);
        rail = railView;
        highlights.addView(railView, new FrameLayout.LayoutParams(-1, Math.max(1, dp(1f))));

        float positionS = Math.max(0f, posMs / 1000f);
        for (int i = 0; i < clips.size(); i += 1) {
            JsonClip clip = clips.get(i);
            ClipRow row = buildClipRow(highlights, rowsBox, railView, clip, i == 0, i == clips.size() - 1, positionS);
            clipRows.add(row);
        }
        highlights.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                updateTimelineGeometry(highlights, rowsBox, railView);
            }
        });
        highlights.post(new Runnable() {
            @Override
            public void run() {
                updateTimelineGeometry(highlights, rowsBox, railView);
            }
        });
        sec.addView(highlights, new LinearLayout.LayoutParams(-1, -2));
        return sec;
    }

    private void updateTimelineGeometry(FrameLayout highlights, LinearLayout rowsBox, RailView railView) {
        if (destroyed || railView != rail) return;
        int count = clipRows.size();
        if (count == 0) return;
        int targetHeight = Math.max(1, rowsBox.getHeight());
        ViewGroup.LayoutParams railParams = railView.getLayoutParams();
        if (railParams != null && railParams.height != targetHeight) {
            railParams.height = targetHeight;
            railView.setLayoutParams(railParams);
        }
        float[] tops = new float[count];
        for (int i = 0; i < count; i += 1) {
            ClipRow row = clipRows.get(i);
            if (row.root.getParent() != rowsBox) continue;
            float y = row.root.getTop() + row.contentRow.getTop() + row.thumb.getTop() + row.thumb.getHeight() / 2f;
            tops[i] = y;
        }
        timelineTops = tops;
        timelineHeight = tops.length > 0 ? tops[tops.length - 1] : 0f;
        railView.updateGeometry(tops);
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!destroyed && railView == rail) applyProgress();
            }
        });
    }

    private ClipRow buildClipRow(FrameLayout highlights, LinearLayout rowsBox, RailView railView, JsonClip clip,
                                 boolean first, boolean last, float positionS) {
        final ClipRow row = new ClipRow();
        row.clip = clip;
        row.startS = clip.startS;
        row.endS = clip.endS;
        row.continuesPrev = clip.continuesPrev;
        row.startMs = Math.round(clip.startS * 1000.0);
        row.passed = positionS >= clip.startS;

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClickable(true);
        root.setFocusable(true);
        int padTop = first ? dp(4f) : dp(10f);
        int padBottom = last ? dp(0f) : dp(10f);
        root.setPadding(0, 0, 0, padBottom);
        row.root = root;

        if (!first) {
            View divider = new View(context);
            divider.setBackgroundColor(colLine);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f)));
            dlp.leftMargin = dp(86f);
            root.addView(divider, dlp);
        }

        LinearLayout contentRow = new LinearLayout(context);
        contentRow.setOrientation(LinearLayout.HORIZONTAL);
        contentRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(-1, -2);
        topLp.topMargin = padTop;
        root.addView(contentRow, topLp);
        row.contentRow = contentRow;

        row.timeView = new TextView(context);
        row.timeView.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        row.timeView.setSingleLine(true);
        row.timeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        row.timeView.setIncludeFontPadding(false);
        row.timeView.setPadding(0, 0, dp(3f), 0);
        row.timeView.setLayoutParams(new LinearLayout.LayoutParams(dp(64f), -2));
        contentRow.addView(row.timeView);

        View axis = new View(context);
        contentRow.addView(axis, new LinearLayout.LayoutParams(dp(22f), dp(43f)));

        row.thumb = new ThumbView(context);
        contentRow.addView(row.thumb, new LinearLayout.LayoutParams(dp(76f), dp(43f)));
        List<ThumbView> list = thumbsByMs.get(row.startMs);
        if (list == null) {
            list = new ArrayList<>();
            thumbsByMs.put(row.startMs, list);
        }
        list.add(row.thumb);
        row.thumb.apply(frames.get(row.startMs));

        TextView titleView = new TextView(context);
        titleView.setText(clip.title == null || clip.title.isEmpty() ? "重点片段" : clip.title);
        titleView.setTextColor(colText);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        titleView.setTypeface(NativeTheme.boldTypeface());
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1f);
        titleLp.leftMargin = dp(8f);
        contentRow.addView(titleView, titleLp);
        row.titleView = titleView;

        TextView arrow = new TextView(context);
        arrow.setText("›");
        arrow.setTextColor(colTextFaint);
        arrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        arrow.setIncludeFontPadding(false);
        arrow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(-2, -2);
        arrowLp.leftMargin = dp(6f);
        contentRow.addView(arrow, arrowLp);

        if (clip.reason != null && !clip.reason.isEmpty()) {
            TextView reason = new TextView(context);
            reason.setText(clip.reason);
            reason.setTextColor(colTextDim);
            reason.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            reason.setTypeface(NativeTheme.bodyTypeface());
            applyLineHeight(reason, 12f, 1.55f);
            reason.setMaxLines(3);
            reason.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.leftMargin = dp(94f);
            rlp.topMargin = dp(6f);
            root.addView(reason, rlp);
        }

        root.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                Haptics.tap(view);
                seekTo(row.startS);
            }
        });
        row.applyPassed();
        rowsBox.addView(root, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private View buildRateSection() {
        LinearLayout sec = baseSection();
        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView kicker = new TextView(context);
        kicker.setText("看完了？记一下感受");
        kicker.setTextColor(colTextDim);
        kicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        kicker.setTypeface(NativeTheme.boldTypeface());
        head.addView(kicker, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView hint = new TextView(context);
        hint.setText(rating.isEmpty() ? "只点一下" : "已写入口味记忆");
        hint.setTextColor(colTextFaint);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        hint.setTypeface(NativeTheme.bodyTypeface());
        hint.setSingleLine(true);
        head.addView(hint, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(-1, -2);
        headLp.bottomMargin = dp(9f);
        sec.addView(head, headLp);

        LinearLayout rateRow = new LinearLayout(context);
        rateRow.setOrientation(LinearLayout.HORIZONTAL);
        rateRow.setBaselineAligned(false);
        String[] labels = {"好看", "一般", "不想看"};
        String[] verdicts = {"like", "meh", "dislike"};
        boolean anyRated = !rating.isEmpty();
        for (int i = 0; i < verdicts.length; i += 1) {
            final String verdict = verdicts[i];
            boolean on = verdict.equals(rating);
            RateCell cell = new RateCell(context, i > 0, colLine);
            LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(0, -2, 1f);
            rateRow.addView(cell, cellLp);

            LinearLayout cellBox = new LinearLayout(context);
            cellBox.setOrientation(LinearLayout.VERTICAL);
            cellBox.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.addView(cellBox, new LinearLayout.LayoutParams(-1, -2));

            TextView label = new TextView(context);
            label.setText(labels[i]);
            int textColor;
            if (on) textColor = colAccent;
            else if (anyRated) textColor = withAlpha(colTextDim, 0.62f);
            else textColor = colTextDim;
            label.setTextColor(textColor);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            label.setTypeface(on ? NativeTheme.boldTypeface() : NativeTheme.bodyTypeface());
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setPadding(0, dp(4f), 0, dp(5f));
            cellBox.addView(label, new LinearLayout.LayoutParams(-1, -2));

            View underline = new View(context);
            underline.setBackgroundColor(on ? colAccent : Color.TRANSPARENT);
            cellBox.addView(underline, new LinearLayout.LayoutParams(-1, dp(2f)));

            if (!anyRated) {
                cell.setClickable(true);
                cell.setFocusable(true);
                cell.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        Haptics.tap(view);
                        rateVideo(verdict);
                    }
                });
            }
        }
        sec.addView(rateRow, new LinearLayout.LayoutParams(-1, -2));
        return sec;
    }

    // ------------------------------------------------------------ model parsing

    private static final class JsonBlock {
        String id;
        String text;
    }

    private static final class JsonClip {
        String id;
        double startS;
        double endS;
        boolean continuesPrev;
        String title;
        String reason;
    }

    private static final class JsonInsights {
        String label;
        String title;
        final List<JsonInsightSection> sections = new ArrayList<>();
    }

    private static final class JsonInsightSection {
        String id;
        String title;
        final List<JsonInsightItem> items = new ArrayList<>();
    }

    private static final class JsonInsightItem {
        String id;
        String title;
        String text;
    }

    private static List<JsonBlock> overviewOf(JSONObject bundle) {
        List<JsonBlock> out = new ArrayList<>();
        if (bundle == null) return out;
        JSONArray overview = bundle.optJSONArray("overview");
        if (overview != null) {
            for (int i = 0; i < overview.length(); i += 1) {
                JSONObject item = overview.optJSONObject(i);
                if (item == null) continue;
                String text = item.optString("text", "");
                if (text.trim().isEmpty()) continue;
                JsonBlock b = new JsonBlock();
                String id = item.optString("id", "");
                b.id = id.isEmpty() ? "s" + (out.size() + 1) : id;
                b.text = text;
                out.add(b);
            }
            if (!out.isEmpty()) return out;
        }
        String summary = bundle.optString("summary", "");
        if (summary != null && !summary.isEmpty()) {
            String[] parts = summary.split("\\n{2,}");
            for (String part : parts) {
                String text = part.trim();
                if (text.isEmpty()) continue;
                JsonBlock b = new JsonBlock();
                b.id = "s" + (out.size() + 1);
                b.text = text;
                out.add(b);
            }
        }
        return out;
    }

    private static JsonInsights insightsOf(JSONObject bundle) {
        if (bundle == null) return null;
        JSONObject raw = bundle.optJSONObject("insights");
        if (raw == null) return null;
        JSONArray rawSections = raw.optJSONArray("sections");
        if (rawSections == null) return null;
        JsonInsights out = new JsonInsights();
        String label = raw.optString("label", "").trim();
        out.label = label.isEmpty() ? "信息点" : label;
        out.title = raw.optString("title", "").trim();
        for (int s = 0; s < rawSections.length(); s += 1) {
            JSONObject sec = rawSections.optJSONObject(s);
            if (sec == null) continue;
            JsonInsightSection section = new JsonInsightSection();
            String sid = sec.optString("id", "");
            section.id = sid.isEmpty() ? "si-s" + (out.sections.size() + 1) : sid;
            String st = sec.optString("title", "").trim();
            section.title = st.isEmpty() ? "要点" : st;
            JSONArray items = sec.optJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.length(); i += 1) {
                    JSONObject item = items.optJSONObject(i);
                    if (item == null) continue;
                    String title = item.optString("title", "").trim();
                    String text = item.optString("text", "").trim();
                    if (title.isEmpty() && text.isEmpty()) continue;
                    JsonInsightItem row = new JsonInsightItem();
                    String id = item.optString("id", "");
                    row.id = id.isEmpty() ? "si-" + (out.sections.size() + 1) + "-" + (section.items.size() + 1) : id;
                    row.title = title;
                    row.text = text;
                    section.items.add(row);
                }
            }
            if (!section.items.isEmpty()) out.sections.add(section);
        }
        if (out.sections.isEmpty()) return null;
        return out;
    }

    private static List<JsonClip> clipsOf(JSONObject bundle) {
        List<JsonClip> out = new ArrayList<>();
        if (bundle == null) return out;
        JSONArray source = bundle.optJSONArray("clips");
        if (source == null) source = bundle.optJSONArray("highlights");
        if (source == null) return out;
        final class RawClip {
            String id;
            double start;
            double rawEnd;
            boolean hasEnd;
            String title;
            String reason;
        }
        List<RawClip> raw = new ArrayList<>();
        for (int i = 0; i < source.length(); i += 1) {
            JSONObject item = source.optJSONObject(i);
            if (item == null) continue;
            double start;
            try {
                start = Double.parseDouble(item.optString("start_s", item.opt("start_s") instanceof Number ? String.valueOf(item.opt("start_s")) : "NaN"));
            } catch (Throwable ignored) {
                continue;
            }
            if (!Double.isFinite(start)) continue;
            RawClip rc = new RawClip();
            String id = item.optString("id", "");
            rc.id = id.isEmpty() ? "legacy-" + i + "-" + Math.round(start * 1000.0) : id;
            rc.start = start;
            Object endObj = item.opt("end_s");
            if (endObj instanceof Number) {
                rc.rawEnd = ((Number) endObj).doubleValue();
                rc.hasEnd = Double.isFinite(rc.rawEnd);
            } else if (endObj instanceof String) {
                try {
                    rc.rawEnd = Double.parseDouble(((String) endObj).trim());
                    rc.hasEnd = Double.isFinite(rc.rawEnd);
                } catch (Throwable ignored) {
                }
            }
            String title = item.optString("title", "");
            rc.title = title.isEmpty() ? "重点片段" : title;
            rc.reason = item.optString("reason", "");
            raw.add(rc);
        }
        raw.sort(new java.util.Comparator<RawClip>() {
            @Override
            public int compare(RawClip a, RawClip b) {
                return Double.compare(a.start, b.start);
            }
        });
        double duration = Math.max(0.0, bundle.optDouble("duration_s", 0.0));
        List<JsonClip> withEnds = new ArrayList<>();
        for (int i = 0; i < raw.size(); i += 1) {
            RawClip item = raw.get(i);
            double end;
            if (item.hasEnd && item.rawEnd > item.start + 0.05) {
                end = item.rawEnd;
            } else {
                end = item.start + 30.0;
                if (i + 1 < raw.size()) {
                    double nextStart = raw.get(i + 1).start;
                    if (nextStart > item.start + 0.05) end = Math.min(end, nextStart);
                }
                if (duration > 0) end = Math.min(end, duration);
                if (end <= item.start + 0.05) {
                    end = duration > item.start + 0.05 ? duration : item.start + 1.0;
                }
            }
            if (duration > 0) end = Math.min(end, duration);
            if (end <= item.start) end = item.start + 1.0;
            JsonClip clip = new JsonClip();
            clip.id = item.id;
            clip.startS = item.start;
            clip.endS = end;
            clip.title = item.title;
            clip.reason = item.reason;
            withEnds.add(clip);
        }
        for (int i = 0; i < withEnds.size(); i += 1) {
            JsonClip clip = withEnds.get(i);
            if (i > 0) {
                JsonClip prev = withEnds.get(i - 1);
                clip.continuesPrev = Math.round(prev.endS) == Math.round(clip.startS);
            }
            out.add(clip);
        }
        return out;
    }

    // ------------------------------------------------------------ small helpers

    static String messageOf(Throwable error) {
        if (error == null) return "操作失败";
        String msg = error.getMessage();
        if (msg == null || msg.trim().isEmpty()) return error.getClass().getSimpleName();
        return msg.trim();
    }

    static String clock(double seconds) {
        long total = Math.max(0L, (long) Math.floor(Double.isFinite(seconds) ? seconds : 0.0));
        long hours = total / 3600L;
        long minutes = (total % 3600L) / 60L;
        long secs = total % 60L;
        if (hours > 0) return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs);
        return String.format(Locale.US, "%d:%02d", minutes, secs);
    }

    private static int withAlpha(int color, float alpha) {
        int a = Math.round(Color.alpha(color) * Math.max(0f, Math.min(1f, alpha)));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    private int dp(float value) {
        return NativeTheme.dp(context, value);
    }

    private void applyLineHeight(TextView view, float sp, float multiplier) {
        if (view == null) return;
        float sizePx = sp * context.getResources().getDisplayMetrics().scaledDensity;
        TextPaint paint = view.getPaint();
        Paint.FontMetrics fm = paint.getFontMetrics();
        float natural = fm.descent - fm.ascent;
        float target = sizePx * multiplier;
        float extra = Math.max(0f, target - natural);
        view.setLineSpacing(extra, 1.0f);
    }

    // ------------------------------------------------------------ inner views

    private final class ClipRow {
        JsonClip clip;
        double startS;
        double endS;
        long startMs;
        boolean continuesPrev;
        boolean passed;
        LinearLayout root;
        LinearLayout contentRow;
        TextView timeView;
        TextView titleView;
        ThumbView thumb;

        void applyPassed() {
            if (timeView == null) return;
            String sep = "–";
            SpannableStringBuilder sb = new SpannableStringBuilder();
            if (continuesPrev) {
                int s = sb.length();
                sb.append("→");
                sb.setSpan(new ForegroundColorSpan(colTextFaint), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new RelativeSizeSpan(0.86f), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.append(" ").append(clock(endS));
            } else {
                sb.append(clock(startS));
                int s = sb.length();
                sb.append(sep);
                sb.setSpan(new ForegroundColorSpan(colTextFaint), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.append(clock(endS));
            }
            timeView.setText(sb);
            timeView.setTextColor(passed ? colAccent : colTextDim);
            timeView.setTypeface(passed ? NativeTheme.boldTypeface() : NativeTheme.bodyTypeface());
        }
    }

    private final class ThumbView extends FrameLayout {
        final GradientView fallback;
        final ImageView image;
        Object boundBitmap;

        ThumbView(Context context) {
            super(context);
            setBackground(NativeTheme.rounded(colSurface2, dp(7f)));
            setClipToOutline(true);
            fallback = new GradientView(context, false);
            fallback.setPalette(colSurface3, colSurface2, colSurface2, colSurface3);
            addView(fallback, new FrameLayout.LayoutParams(-1, -1));
            image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setVisibility(GONE);
            addView(image, new FrameLayout.LayoutParams(-1, -1));
        }

        void apply(FrameState state) {
            if (state != null && state.bitmap != null && !state.bitmap.isRecycled()) {
                fallback.setVisibility(GONE);
                fallback.setMode(GradientView.MODE_STATIC_FLAT);
                image.setVisibility(VISIBLE);
                if (boundBitmap != state.bitmap) {
                    boundBitmap = state.bitmap;
                    image.setImageBitmap(state.bitmap);
                    image.setAlpha(0f);
                    image.animate().alpha(1f).setDuration(200L).start();
                }
            } else if (state != null && state.loading) {
                boundBitmap = null;
                image.setVisibility(GONE);
                image.setImageDrawable(null);
                fallback.setVisibility(VISIBLE);
                fallback.setMode(GradientView.MODE_SHIMMER);
            } else if (state != null && state.error) {
                boundBitmap = null;
                image.setVisibility(GONE);
                image.setImageDrawable(null);
                fallback.setVisibility(VISIBLE);
                fallback.setPalette(colSurface2, colSurface2, colSurface2, colSurface3);
                fallback.setMode(GradientView.MODE_STATIC_FLAT);
            } else {
                boundBitmap = null;
                image.setVisibility(GONE);
                image.setImageDrawable(null);
                fallback.setVisibility(VISIBLE);
                fallback.setPalette(colSurface3, colSurface2, colSurface2, colSurface3);
                fallback.setMode(GradientView.MODE_STATIC_DIAGONAL);
            }
        }
    }

    private final class RailView extends View {
        private float[] tops = new float[0];
        private float trackHeight;
        private float fillY;
        private boolean headVisible;
        private boolean[] passedFlags = new boolean[0];
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        RailView(Context context) {
            super(context);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setWillNotDraw(false);
        }

        void updateGeometry(float[] newTops) {
            tops = newTops == null ? new float[0] : newTops.clone();
            trackHeight = tops.length > 0 ? tops[tops.length - 1] : 0f;
            invalidate();
        }

        void updateProgress(float y, boolean head, boolean[] flags) {
            fillY = y;
            headVisible = head;
            passedFlags = flags == null ? new boolean[0] : flags;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (tops.length == 0) return;
            float x = dp(75f);
            float lineW = dp(2f);
            float radius = dp(1f);
            if (trackHeight > 0.1f) {
                paint.setColor(colTlLine);
                RectF rect = new RectF(x - lineW / 2f, 0f, x + lineW / 2f, trackHeight);
                canvas.drawRoundRect(rect, radius, radius, paint);
            }
            float fh = Math.max(0f, Math.min(fillY, trackHeight));
            if (fh > 0.1f) {
                paint.setColor(colAccent);
                RectF rect = new RectF(x - lineW / 2f, 0f, x + lineW / 2f, fh);
                canvas.drawRoundRect(rect, radius, radius, paint);
            }
            float tickHalf = dp(4.5f);
            float tickHalfH = dp(1f);
            for (int i = 0; i < tops.length; i += 1) {
                boolean passed = i < passedFlags.length && passedFlags[i];
                paint.setColor(passed ? colAccent : withAlpha(colTextFaint, 0.85f));
                RectF tick = new RectF(x - tickHalf, tops[i] - tickHalfH, x + tickHalf, tops[i] + tickHalfH);
                canvas.drawRoundRect(tick, radius, radius, paint);
            }
            if (headVisible) {
                paint.setColor(colBg);
                canvas.drawCircle(x, fillY, dp(6.5f), paint);
                paint.setColor(colAccent);
                canvas.drawCircle(x, fillY, dp(4f), paint);
            }
        }
    }

    /**
     * Simple flow layout used by the warning and legacy-clip rows so action
     * text wraps onto the next line like the desktop flex-wrap rows.
     */
    private static final class FlowLayout extends ViewGroup {
        private final int hGap;
        private final int vGap;

        FlowLayout(Context context, int hGap, int vGap) {
            super(context);
            this.hGap = hGap;
            this.vGap = vGap;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int widthSize = MeasureSpec.getSize(widthMeasureSpec);
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int maxWidth = widthMode == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : widthSize;
            int paddingL = getPaddingLeft();
            int paddingR = getPaddingRight();
            int paddingT = getPaddingTop();
            int paddingB = getPaddingBottom();
            int available = Math.max(0, maxWidth - paddingL - paddingR);
            int x = 0;
            int y = 0;
            int rowHeight = 0;
            int usedWidth = 0;
            int count = getChildCount();
            for (int i = 0; i < count; i += 1) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                measureChild(child, MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST), heightMeasureSpec);
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + cw > available) {
                    x = 0;
                    y += rowHeight + vGap;
                    rowHeight = 0;
                }
                x += cw + (x > 0 ? hGap : 0);
                rowHeight = Math.max(rowHeight, ch);
                usedWidth = Math.max(usedWidth, x);
            }
            int totalHeight = paddingT + paddingB + y + rowHeight;
            int totalWidth = widthMode == MeasureSpec.UNSPECIFIED ? usedWidth + paddingL + paddingR : widthSize;
            setMeasuredDimension(totalWidth, resolveSize(totalHeight, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int available = Math.max(0, getWidth() - getPaddingLeft() - getPaddingRight());
            int x = 0;
            int y = getPaddingTop();
            int rowHeight = 0;
            int count = getChildCount();
            for (int i = 0; i < count; i += 1) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + cw > available) {
                    x = 0;
                    y += rowHeight + vGap;
                    rowHeight = 0;
                }
                if (x > 0) x += hGap;
                child.layout(getPaddingLeft() + x, y, getPaddingLeft() + x + cw, y + ch);
                x += cw;
                rowHeight = Math.max(rowHeight, ch);
            }
        }
    }

    /** Rating button cell with the desktop 1px left divider drawn on its own canvas. */
    private static final class RateCell extends LinearLayout {
        private final boolean drawLeft;
        private final int lineColor;
        private final Paint linePaint = new Paint();

        RateCell(Context context, boolean drawLeft, int lineColor) {
            super(context);
            setOrientation(VERTICAL);
            setWillNotDraw(false);
            this.drawLeft = drawLeft;
            this.lineColor = lineColor;
            linePaint.setColor(lineColor);
            linePaint.setStrokeWidth(Math.max(1f, context.getResources().getDisplayMetrics().density * 0.5f));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!drawLeft) return;
            float w = Math.max(1f, getResources().getDisplayMetrics().density * 0.5f);
            canvas.drawRect(0f, 0f, w, getHeight(), linePaint);
        }
    }

    /** Transparent drawable with a colored vertical bar on the left edge. */
    private static final class LeftBarDrawable extends android.graphics.drawable.Drawable {
        private final int color;
        private final float barWidth;
        private final Paint paint = new Paint();

        LeftBarDrawable(int color, float barWidth) {
            this.color = color;
            this.barWidth = barWidth;
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            paint.setColor(color);
            canvas.drawRect(b.left, b.top, b.left + barWidth, b.bottom, paint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** Three pulsing dots used by the "connecting" empty state. */
    private static final class DotsView extends View {
        private final int color;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ValueAnimator animator;
        private float phase;

        DotsView(Context context, int color) {
            super(context);
            this.color = color;
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0f, 1f);
                animator.setDuration(1000L);
                animator.setRepeatCount(ValueAnimator.INFINITE);
                animator.setInterpolator(new LinearInterpolator());
                animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override
                    public void onAnimationUpdate(ValueAnimator animation) {
                        phase = (Float) animation.getAnimatedValue();
                        invalidate();
                    }
                });
            }
            animator.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (animator != null) animator.cancel();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float h = getHeight();
            float dot = dp(5f);
            float gap = dp(5f);
            float total = dot * 3 + gap * 2;
            float startX = (getWidth() - total) / 2f;
            float cy = h / 2f;
            for (int i = 0; i < 3; i += 1) {
                double local = (phase - i * 0.16 + 1.0) % 1.0;
                float pulse = (float) (0.25 + 0.75 * (0.5 + 0.5 * Math.cos(local * Math.PI * 2.0)));
                paint.setColor(withAlpha(color, pulse));
                float cx = startX + i * (dot + gap) + dot / 2f;
                canvas.drawCircle(cx, cy, dot / 2f, paint);
            }
        }

        private float dp(float value) {
            return getResources().getDisplayMetrics().density * value;
        }
    }

    /** Shimmering rounded line used by the loading skeleton card. */
    private static final class SkeletonLine extends FrameLayout {
        SkeletonLine(Context context, int base, int highlight) {
            super(context);
            GradientView gradient = new GradientView(context, true);
            gradient.setPalette(base, base, base, highlight);
            gradient.setMode(GradientView.MODE_SHIMMER);
            addView(gradient, new FrameLayout.LayoutParams(-1, -1));
        }
    }

    /**
     * Background view drawing the desktop linear gradients: static 135deg
     * fallback, flat error state or the animated 220%-wide shimmer.
     */
    private static final class GradientView extends View {
        static final int MODE_STATIC_DIAGONAL = 0;
        static final int MODE_STATIC_FLAT = 1;
        static final int MODE_SHIMMER = 2;

        private final boolean rounded;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private int cFrom = 0xFFEEEEEE;
        private int cTo = 0xFFDDDDDD;
        private int cBase = 0xFFEEEEEE;
        private int cHighlight = 0xFFDDDDDD;
        private int mode = MODE_STATIC_DIAGONAL;
        private float phase;
        private ValueAnimator animator;

        GradientView(Context context, boolean rounded) {
            super(context);
            this.rounded = rounded;
            setWillNotDraw(false);
        }

        void setPalette(int from, int to, int base, int highlight) {
            cFrom = from;
            cTo = to;
            cBase = base;
            cHighlight = highlight;
            invalidate();
        }

        void setMode(int newMode) {
            if (mode == newMode) return;
            mode = newMode;
            syncAnimator();
            invalidate();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            syncAnimator();
        }

        @Override
        protected void onDetachedFromWindow() {
            stopAnimator();
            super.onDetachedFromWindow();
        }

        private void syncAnimator() {
            if (mode == MODE_SHIMMER && isAttachedToWindow()) {
                if (animator == null) {
                    animator = ValueAnimator.ofFloat(0f, 1f);
                    animator.setDuration(1500L);
                    animator.setRepeatCount(ValueAnimator.INFINITE);
                    animator.setInterpolator(new LinearInterpolator());
                    animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                        @Override
                        public void onAnimationUpdate(ValueAnimator animation) {
                            phase = (Float) animation.getAnimatedValue();
                            invalidate();
                        }
                    });
                }
                if (!animator.isStarted()) animator.start();
            } else {
                stopAnimator();
            }
        }

        private void stopAnimator() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            phase = 0f;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            Shader shader;
            if (mode == MODE_SHIMMER) {
                LinearGradient lg = new LinearGradient(0f, 0f, w * 2.2f, 0f,
                    new int[]{cBase, cHighlight, cBase},
                    new float[]{0.2f, 0.5f, 0.8f}, Shader.TileMode.CLAMP);
                Matrix matrix = new Matrix();
                matrix.setTranslate((-0.1f - phase * 1.0f) * w, 0f);
                lg.setLocalMatrix(matrix);
                shader = lg;
            } else if (mode == MODE_STATIC_FLAT) {
                shader = new LinearGradient(0f, 0f, 0f, 1f, cFrom, cFrom, Shader.TileMode.CLAMP);
            } else {
                shader = new LinearGradient(0f, 0f, w, h, cFrom, cTo, Shader.TileMode.CLAMP);
            }
            paint.setShader(shader);
            float radius = rounded ? h / 2f : 0f;
            if (radius > 0f) {
                canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint);
            } else {
                canvas.drawRect(0f, 0f, w, h, paint);
            }
        }
    }

    // ------------------------------------------------------------ lifecycle

    void destroy() {
        if (destroyed) return;
        destroyed = true;
        bound = false;
        polling = false;
        main.removeCallbacksAndMessages(null);
        if (sidebar != null) sidebar.removeListener(sidebarListener);
        actionPool.shutdownNow();
        previewPool.shutdownNow();
        frames.clear();
        thumbsByMs.clear();
        feed.removeAllViews();
        clipRows.clear();
        rail = null;
        nowView = null;
    }

    // ------------------------------------------------------------ gestures (same as other tabs)

    void setOnSwipeListener(IntConsumer value) {
        this.swipeListener = value;
    }

    void setOnContentScrollListener(ContentScrollListener value) {
        this.scrollListener = value;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                this.swipeDownX = event.getX();
                this.swipeDownY = event.getY();
                this.swipeTracking = true;
                this.swipeHorizontal = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!this.swipeTracking) return false;
                float dx = event.getX() - this.swipeDownX;
                float dy = event.getY() - this.swipeDownY;
                float slop = NativeTheme.dp(this.context, 14.0f);
                if (Math.abs(dx) <= slop || Math.abs(dx) <= Math.abs(dy) * 1.4f) return false;
                this.swipeHorizontal = true;
                return true;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!this.swipeHorizontal) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float dx = event.getX() - this.swipeDownX;
                if (Math.abs(dx) > NativeTheme.dp(this.context, 40.0f) && this.swipeListener != null) {
                    this.swipeListener.accept(dx < 0.0f ? 1 : -1);
                }
                this.swipeHorizontal = false;
                this.swipeTracking = false;
                return true;
            case MotionEvent.ACTION_MOVE:
            default:
                return true;
        }
    }
}
