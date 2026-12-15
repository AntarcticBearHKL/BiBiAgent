package com.o11a1.videotest;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Choreographer;
import android.view.DisplayCutout;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import androidx.media3.common.MimeTypes;
import androidx.media3.exoplayer.upstream.CmcdConfiguration;
import androidx.media3.extractor.metadata.dvbsi.AppInfoTableDecoder;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/* JADX INFO: loaded from: classes3.dex */
final class FeedView extends FrameLayout {
    private static final int MAX_FEED_ITEMS = 100;
    private static final String TAG = "O11A1Feed";
    private final CardAdapter adapter;
    private final BiliApi api;
    private final Context context;
    private final CookieStore cookies;
    private final List<VideoItem> deferredRows;
    private final Choreographer.FrameCallback driveFrame;
    private final BiliExtras extras;
    private boolean feedMovingAtTouch;
    private boolean feedPaused;
    private int filterFillBase;
    private int filterFillPasses;
    private boolean filterFilling;
    private long frameLastNs;
    private boolean keepScrollOnReset;
    private int restoredScrollIndex;
    private int restoredScrollOffset;
    private int fresh;
    private boolean frictionlessActive;
    private long frictionlessLastAt;
    private int frictionlessLastOffset;
    private int frictionlessLoadAttempts;
    private boolean frictionlessLocked;
    private boolean frictionlessMonitoring;
    private boolean frictionlessPending;
    private float frictionlessRemainder;
    private final int frictionlessSlop;
    private float frictionlessSpeed;
    private long frictionlessStartAt;
    private float gestureDownX;
    private float gestureDownY;
    private long gestureStartAt;
    private boolean grid;
    private boolean hasMore;
    private final Host host;
    private ImmersiveFeedView immersive;
    private boolean immersiveMode;
    private FeedSkeletonView feedSkeleton;
    private boolean initialReadyReported;
    private final List<VideoItem> items;
    private long lastScrollPreviewAt;
    private LinearLayoutManager layoutManager;
    private final RecyclerView list;
    private int loadVersion;
    private boolean loading;
    private int resetRetries;
    private final Handler main;
    private final Runnable monitorTick;
    private int nextPage;
    private final ExecutorService pool;
    private final ExecutorService feedLoadPool = Executors.newFixedThreadPool(2);
    private int[] previewAvailableQn;
    private long previewCid;
    private DanmakuView previewDanmaku;
    private long previewDanmakuCid;
    private boolean previewEnabled;
    private boolean previewSuppressed;
    private VideoEngine previewEngine;
    private String previewKey;
    private int previewPosition;
    private VideoEngine previewPreloadEngine;
    private int previewPreloadIndex;
    private String previewPreloadKey;
    private String previewPreloadPendingKey;
    private JSONObject previewPreloadSource;
    private int previewPreloadToken;
    private int previewQuality;
    private String previewQualityLabel;
    private final Runnable previewRunnable;
    private JSONObject previewSource;
    private LoadingStatusView previewStatus;
    private int previewToken;
    private boolean searchDragging;
    private boolean searchFromLeft;
    private boolean searchOpen;
    private SearchView searchView;
    private boolean suppressCardTapForTouch;
    private long suppressCardTapUntil;
    private boolean toolbarHidden;
    private FrostedBackdropView topBlur;
    private boolean touching;
    private boolean trimming;
    private VelocityTracker velocityTracker;

    interface Host {
        void onFeedReady();

        void onImmersiveChanged(boolean z);

        void onOpenPlayer(VideoItem videoItem, View view, ImmersiveFeedView.Handoff handoff);

        void onOpenComments(VideoItem videoItem, View view, ImmersiveFeedView.Handoff handoff);

        void onOpenProfile(long j);

        void onSearchVisibility(boolean z);

        void onToolbarHidden(boolean z);
    }

    FeedView(final Context context, final BiliApi api, BiliExtras extras, CookieStore cookies, final Host host) {
        super(context);
        boolean z;
        boolean z2;
        LinearLayoutManager linearLayoutManager;
        this.pool = Executors.newFixedThreadPool(2);
        this.main = new Handler(Looper.getMainLooper());
        this.previewPreloadKey = "";
        this.previewPreloadPendingKey = "";
        this.previewPreloadToken = 0;
        this.previewPreloadIndex = -1;
        this.deferredRows = new ArrayList();
        this.items = new ArrayList();
        this.immersiveMode = false;
        this.previewKey = "";
        this.previewPosition = -1;
        this.previewToken = 0;
        this.lastScrollPreviewAt = 0L;
        this.previewQuality = AppInfoTableDecoder.APPLICATION_INFORMATION_TABLE_ID;
        this.previewQualityLabel = "";
        this.previewCid = 0L;
        this.previewAvailableQn = new int[0];
        this.nextPage = 1;
        this.fresh = 1;
        this.loadVersion = 0;
        this.loading = false;
        this.hasMore = true;
        this.initialReadyReported = false;
        this.filterFillPasses = 0;
        this.filterFilling = false;
        this.filterFillBase = 0;
        this.trimming = false;
        this.searchOpen = false;
        this.searchDragging = false;
        this.searchFromLeft = false;
        this.toolbarHidden = false;
        this.grid = false;
        this.feedMovingAtTouch = false;
        this.suppressCardTapForTouch = false;
        this.suppressCardTapUntil = 0L;
        this.touching = false;
        this.frictionlessPending = false;
        this.frictionlessMonitoring = false;
        this.frictionlessActive = false;
        this.frictionlessLocked = false;
        this.frictionlessStartAt = 0L;
        this.frictionlessLastAt = 0L;
        this.frictionlessLastOffset = 0;
        this.frictionlessSpeed = 0.0f;
        this.frictionlessLoadAttempts = 0;
        this.frictionlessRemainder = 0.0f;
        this.frameLastNs = 0L;
        this.driveFrame = new Choreographer.FrameCallback() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda1
            @Override // android.view.Choreographer.FrameCallback
            public final void doFrame(long j) {
                this.f$0.driveFrictionless(j);
            }
        };
        this.monitorTick = new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda2
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.monitorFrictionless();
            }
        };
        this.previewRunnable = new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda3
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.startPreview();
            }
        };
        this.context = context;
        this.api = api;
        this.extras = extras;
        this.cookies = cookies;
        this.host = host;
        this.fresh = storedFresh();
        this.frictionlessSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        int initialLayout = HomeFeedLayout.mode(context);
        if (initialLayout != 1) {
            z = false;
        } else {
            z = true;
        }
        this.grid = z;
        if (initialLayout != 2) {
            z2 = false;
        } else {
            z2 = true;
        }
        this.immersiveMode = z2;
        this.previewEnabled = NativeTheme.prefs(context).getBoolean("feed_preview", true);
        setBackgroundColor(feedPaper());
        setClipChildren(true);
        this.list = new AnonymousClass1(context, context);
        if (this.grid) {
            linearLayoutManager = new GridLayoutManager(context, 2);
        } else {
            linearLayoutManager = new LinearLayoutManager(context);
        }
        this.layoutManager = linearLayoutManager;
        this.list.setLayoutManager(this.layoutManager);
        this.list.setHasFixedSize(true);
        this.list.setItemViewCacheSize(8);
        this.list.setBackgroundColor(feedPaper());
        this.list.setClipToPadding(false);
        this.list.setPadding(this.grid ? NativeTheme.dp(context, 2.0f) : 0, topInset(null), this.grid ? NativeTheme.dp(context, 2.0f) : 0, NativeTheme.dp(context, 104.0f) + bottomInset());
        this.adapter = new CardAdapter();
        this.list.setAdapter(this.adapter);
        this.list.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView.2
            @Override // androidx.recyclerview.widget.RecyclerView.SimpleOnItemTouchListener, androidx.recyclerview.widget.RecyclerView.OnItemTouchListener
            public boolean onInterceptTouchEvent(RecyclerView recyclerView, MotionEvent event) {
                if (event.getActionMasked() == 0 && !FeedView.this.immersiveMode && api != null) {
                    View child = recyclerView.findChildViewUnder(event.getX(), event.getY());
                    int position = child == null ? -1 : recyclerView.getChildAdapterPosition(child);
                    if (position >= 0 && position < FeedView.this.items.size()) {
                        api.prefetchPlayQuality((VideoItem) FeedView.this.items.get(position), NativeTheme.quality(context));
                        return false;
                    }
                    return false;
                }
                return false;
            }
        });
        addView(this.list, new FrameLayout.LayoutParams(-1, -1));
        this.list.setVisibility(this.immersiveMode ? 8 : 0);
        this.immersive = new ImmersiveFeedView(context, api, cookies, new ImmersiveFeedView.Listener() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView.3
            @Override // com.o11a1.videotest.ImmersiveFeedView.Listener
            public void onOpen(VideoItem item, View source, ImmersiveFeedView.Handoff handoff) {
                if (host != null) {
                    host.onOpenPlayer(item, source, handoff);
                }
            }

            @Override // com.o11a1.videotest.ImmersiveFeedView.Listener
            public void onOpenComments(VideoItem item, View source, ImmersiveFeedView.Handoff handoff) {
                if (host != null) {
                    host.onOpenComments(item, source, handoff);
                }
            }

            @Override // com.o11a1.videotest.ImmersiveFeedView.Listener
            public void onProfile(long mid) {
                if (host != null) {
                    host.onOpenProfile(mid);
                }
            }

            @Override // com.o11a1.videotest.ImmersiveFeedView.Listener
            public void onNeedMore() {
                FeedView.this.load(false);
            }

            @Override // com.o11a1.videotest.ImmersiveFeedView.Listener
            public void onDiscardFront(int count) {
                FeedView.this.discardImmersiveFront(count);
            }
        });
        this.immersive.setVisibility(this.immersiveMode ? 0 : 8);
        addView(this.immersive, new FrameLayout.LayoutParams(-1, -1));
        if (this.immersiveMode) {
            this.immersive.start();
        }
        int topHeight = topInset(null) + NativeTheme.dp(context, 14.0f);
        this.topBlur = new FrostedBackdropView(context);
        this.topBlur.setClickable(false);
        this.topBlur.setSource(this.list);
        this.topBlur.setFadeBottom(true);
        this.topBlur.setGpuBlurEnabled(false);
        this.topBlur.setTint(NativeTheme.glassChromeColor(context));
        addView(this.topBlur, new FrameLayout.LayoutParams(-1, topHeight));
        this.topBlur.setVisibility(this.immersiveMode ? 8 : 0);
        this.feedSkeleton = new FeedSkeletonView(context);
        this.feedSkeleton.setMode(initialLayout);
        addView(this.feedSkeleton, new FrameLayout.LayoutParams(-1, -1));
        setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda4
            @Override // android.view.View.OnApplyWindowInsetsListener
            public final WindowInsets onApplyWindowInsets(View view, WindowInsets windowInsets) {
                return this.f$0.lambda$new$0(view, windowInsets);
            }
        });
        requestApplyInsets();
        this.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView.4
            private int lastDy = 0;

            @Override // androidx.recyclerview.widget.RecyclerView.OnScrollListener
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                if (FeedView.this.immersiveMode) {
                    return;
                }
                if (FeedView.this.isFrictionless()) {
                    if (!FeedView.this.toolbarHidden) {
                        FeedView.this.toolbarHidden = true;
                        host.onToolbarHidden(true);
                    }
                } else if (dy > 4 && !FeedView.this.toolbarHidden) {
                    FeedView.this.toolbarHidden = true;
                    host.onToolbarHidden(true);
                } else if (dy < -4 && FeedView.this.toolbarHidden) {
                    FeedView.this.toolbarHidden = false;
                    host.onToolbarHidden(false);
                }
                FeedView.this.pausePreviewIfOffscreen();
                int scrollState = FeedView.this.list.getScrollState();
                if (scrollState == 1 || scrollState == 2) {
                    FeedView.this.scheduleScrollPreview();
                }
                if (!FeedView.this.isFrictionless()) {
                    FeedView.this.maybeLoadMore();
                }
            }

            @Override // androidx.recyclerview.widget.RecyclerView.OnScrollListener
            public void onScrollStateChanged(RecyclerView recyclerView, int state) {
                if (state == 1) {
                    FeedView.this.stopFrictionless(false);
                    FeedView.this.scheduleScrollPreview();
                    return;
                }
                if (state == 2) {
                    if (FeedView.this.frictionlessPending && FrictionlessSettings.enabled(context)) {
                        FeedView.this.frictionlessPending = false;
                        FeedView.this.beginFrictionlessMonitor();
                        return;
                    }
                    return;
                }
                if (state == 0) {
                    FeedView.this.frictionlessPending = false;
                    if (FeedView.this.frictionlessActive || FeedView.this.frictionlessMonitoring) {
                        return;
                    }
                    FeedView.this.schedulePreview();
                    FeedView.this.flushDeferredRows();
                    FeedView.this.maybeLoadMore();
                    FeedView.this.trimIfNeeded();
                    FeedView.this.saveFeedState();
                }
            }
        });
        this.context.getSharedPreferences("o11a1_feed_cache", 0).edit().clear().apply();
        post(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda5
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.loadInitial();
            }
        });
    }

    /* JADX INFO: renamed from: com.o11a1.videotest.FeedView$1, reason: invalid class name */
    class AnonymousClass1 extends RecyclerView {
        private VelocityTracker touchTracker;
        final /* synthetic */ Context val$context;

        /* JADX WARN: 'super' call moved to the top of the method (can break code semantics) */
        AnonymousClass1(Context context, Context context2) {
            super(context);
            this.val$context = context2;
        }

        @Override // android.view.ViewGroup, android.view.View
        public boolean dispatchTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == 0) {
                FeedView.this.touching = true;
                FeedView.this.suppressCardTapForTouch = FeedView.this.isFeedMoving();
                FeedView.this.stopFrictionless(false);
            }
            if (FrictionlessSettings.enabled(this.val$context)) {
                switch (event.getActionMasked()) {
                    case 0:
                        if (this.touchTracker != null) {
                            this.touchTracker.recycle();
                        }
                        this.touchTracker = VelocityTracker.obtain();
                        this.touchTracker.addMovement(event);
                        break;
                    case 1:
                        if (this.touchTracker != null) {
                            this.touchTracker.addMovement(event);
                            this.touchTracker.computeCurrentVelocity(1000);
                            float vy = this.touchTracker.getYVelocity();
                            if (vy < this.val$context.getResources().getDisplayMetrics().density * (-900.0f) && canScrollVertically(1)) {
                                FeedView.this.frictionlessPending = true;
                            }
                            this.touchTracker.recycle();
                            this.touchTracker = null;
                        }
                        break;
                    case 2:
                        if (this.touchTracker != null) {
                            this.touchTracker.addMovement(event);
                        }
                        break;
                    case 3:
                        if (this.touchTracker != null) {
                            this.touchTracker.recycle();
                            this.touchTracker = null;
                        }
                        break;
                }
            }
            if (event.getActionMasked() == 1 || event.getActionMasked() == 3) {
                FeedView.this.touching = false;
                if (!FeedView.this.isFeedMoving()) {
                    FeedView.this.schedulePreview();
                }
                if (!FeedView.this.deferredRows.isEmpty()) {
                    Handler handler = FeedView.this.main;
                    final FeedView feedView = FeedView.this;
                    handler.postDelayed(new Runnable() {
        final AnonymousClass1 f$0 = AnonymousClass1.this; // from class: com.o11a1.videotest.FeedView$1$$ExternalSyntheticLambda0
                        @Override // java.lang.Runnable
                        public final void run() {
                            feedView.flushDeferredRows();
                        }
                    }, 120L);
                }
            }
            return super.dispatchTouchEvent(event);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ WindowInsets lambda$new$0(View view, WindowInsets insets) {
        final FeedView f$0 = FeedView.this;
        updateTopLayout(insets);
        return insets;
    }

    private int feedPaper() {
        return this.grid ? NativeTheme.feedBackground(this.context) : NativeTheme.background(this.context);
    }

    private void applyFeedPaper() {
        int color = feedPaper();
        setBackgroundColor(color);
        this.list.setBackgroundColor(color);
    }

    private void prefetchCovers(int start, int count) {
        if (this.immersiveMode || this.feedPaused || this.items.isEmpty() || count <= 0) {
            return;
        }
        int first = Math.max(0, Math.min(this.items.size() - 1, start));
        int end = Math.min(this.items.size(), first + count);
        for (int i = first; i < end; i++) {
            VideoItem item = this.items.get(i);
            if (item != null && ((item.pic != null && !item.pic.isEmpty()) || (item.pic43 != null && !item.pic43.isEmpty()))) {
                Glide.with(this.context).downloadOnly().load(HomeGridCardView.coverUrl(item.pic, item.pic43)).diskCacheStrategy(DiskCacheStrategy.DATA).priority(com.bumptech.glide.Priority.LOW).preload();
            }
        }
    }

    private int bottomInset() {
        int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : NativeTheme.dp(this.context, 24.0f);
    }

    private int statusBar() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : NativeTheme.dp(this.context, 24.0f);
    }

    private int topInset(WindowInsets insets) {
        DisplayCutout cutout;
        if (insets == null) {
            insets = getRootWindowInsets();
        }
        int top = insets == null ? 0 : insets.getSystemWindowInsetTop();
        if (Build.VERSION.SDK_INT >= 28 && insets != null && (cutout = insets.getDisplayCutout()) != null) {
            top = Math.max(top, cutout.getSafeInsetTop());
        }
        return top > 0 ? top : statusBar();
    }

    private void updateTopLayout(WindowInsets insets) {
        int top = topInset(insets);
        if (this.list != null) {
            this.list.setPadding(this.grid ? NativeTheme.dp(this.context, 2.0f) : 0, top, this.grid ? NativeTheme.dp(this.context, 2.0f) : 0, NativeTheme.dp(this.context, 104.0f) + bottomInset());
        }
        if (this.topBlur != null) {
            int height = NativeTheme.dp(this.context, 14.0f) + top;
            ViewGroup.LayoutParams params = this.topBlur.getLayoutParams();
            if (params != null && params.height != height) {
                params.height = height;
                this.topBlur.setLayoutParams(params);
            }
            this.topBlur.setFadeStops(top / height, 1.0f);
        }
    }

    private int storedFresh() {
        int value;
        SharedPreferences prefs = this.context.getSharedPreferences("o11a1_feed_seed", 0);
        long now = System.currentTimeMillis() / 1000;
        long last = prefs.getLong("fresh_at", 0L);
        if (last <= 0 || now - last > 21600 || (value = prefs.getInt("fresh_next", 1)) <= 0) {
            return 1;
        }
        return Math.min(value, 10000);
    }

    private void storeFresh(int value) {
        SharedPreferences prefs = this.context.getSharedPreferences("o11a1_feed_seed", 0);
        prefs.edit().putInt("fresh_next", Math.min(Math.max(1, value), 10000)).putLong("fresh_at", System.currentTimeMillis() / 1000).apply();
    }

    private void restoreFeedState() {
        try {
            SharedPreferences prefs = this.context.getSharedPreferences("o11a1_feed_cache", 0);
            long savedAt = prefs.getLong("saved_at", 0L);
            if (savedAt <= 0L || System.currentTimeMillis() - savedAt > 259200000L) {
                return;
            }
            JSONArray array = new JSONArray(prefs.getString("items", "[]"));
            List<VideoItem> rows = new ArrayList<>();
            for (int i = 0; i < array.length(); i += 1) {
                VideoItem item = VideoItem.from(array.optJSONObject(i));
                if (item != null && item.bvid != null && !item.bvid.isEmpty()) {
                    rows.add(item);
                }
            }
            if (rows.isEmpty()) {
                return;
            }
            this.items.clear();
            this.items.addAll(rows);
            this.adapter.setItems(rows);
            this.restoredScrollIndex = Math.max(0, prefs.getInt("index", 0));
            this.restoredScrollOffset = prefs.getInt("offset", 0);
            this.keepScrollOnReset = true;
            if (this.immersiveMode) {
                syncImmersive();
            } else {
                this.list.post(new Runnable() {
                    @Override // java.lang.Runnable
                    public void run() {
                        if (FeedView.this.layoutManager != null && FeedView.this.adapter.getItemCount() > 0) {
                            int index = Math.max(0, Math.min(FeedView.this.restoredScrollIndex, FeedView.this.adapter.getItemCount() - 1));
                            FeedView.this.layoutManager.scrollToPositionWithOffset(index, FeedView.this.restoredScrollOffset);
                        }
                    }
                });
            }
            reportInitialReady();
        } catch (Throwable ignored) {
        }
    }

    private void saveFeedState() {
        if (this.items.isEmpty()) {
            return;
        }
        try {
            JSONArray array = new JSONArray();
            int count = Math.min(20, this.items.size());
            for (int i = 0; i < count; i += 1) {
                array.put(feedItemJson(this.items.get(i)));
            }
            int index = 0;
            int offset = 0;
            if (!this.immersiveMode && this.layoutManager != null) {
                index = Math.max(0, this.layoutManager.findFirstVisibleItemPosition());
                View first = this.layoutManager.findViewByPosition(index);
                if (first != null) {
                    offset = first.getTop() - this.list.getPaddingTop();
                }
            }
            this.context.getSharedPreferences("o11a1_feed_cache", 0).edit()
                .putString("items", array.toString())
                .putInt("index", index)
                .putInt("offset", offset)
                .putLong("saved_at", System.currentTimeMillis())
                .apply();
        } catch (Throwable ignored) {
        }
    }

    private JSONObject feedItemJson(VideoItem item) {
        JSONObject out = new JSONObject();
        try {
            out.put("bvid", item.bvid);
            out.put("aid", item.aid);
            out.put("cid", item.cid);
            out.put("mid", item.mid);
            out.put("title", item.title);
            out.put("pic", item.pic);
            out.put("owner", item.owner);
            out.put("ownerFace", item.ownerFace);
            out.put("duration", item.duration);
            out.put("durationSec", item.durationSec);
            out.put("play", item.play);
            out.put("like", item.like);
            out.put("coin", item.coin);
            out.put("favorite", item.favorite);
            out.put("reply", item.reply);
            out.put("playText", item.playText);
            out.put("pubdate", item.pubdate);
            out.put("desc", item.desc);
            out.put("progress", item.progressSec);
        } catch (Throwable ignored) {
        }
        return out;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void loadInitial() {
        load(true);
    }

    void reloadWithFilters() {
        load(true);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void load(boolean reset) {
        load(reset, false);
    }

    private void load(final boolean reset, final boolean allowCruise) {
        if (this.loading && !reset) {
            return;
        }
        if (!this.hasMore && !reset) {
            return;
        }
        if (reset || !isFrictionless() || allowCruise) {
            if (reset) {
                this.loadVersion++;
                this.nextPage = 1;
                this.fresh = storedFresh();
                this.hasMore = true;
                this.filterFillPasses = 0;
                this.filterFilling = false;
                this.filterFillBase = 0;
            }
            this.loading = true;
            final int version = this.loadVersion;
            final int page = this.nextPage;
            final int freshIndex = this.fresh;
            final int fetchRow = ((Math.max(1, page) - 1) * 5) + 1;
            this.feedLoadPool.execute(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda12
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$load$4(page, freshIndex, fetchRow, version, reset, allowCruise);
                }
            });
            if (reset) {
                scheduleResetFallback(version);
            }
        }
    }

    private void scheduleResetFallback(final int version) {
        this.main.postDelayed(new Runnable() {
            @Override // java.lang.Runnable
            public final void run() {
                if (version != FeedView.this.loadVersion || !FeedView.this.loading || FeedView.this.adapter.getItemCount() != 0) {
                    return;
                }
                new Thread(new Runnable() {
                    @Override // java.lang.Runnable
                    public final void run() {
                        final JSONObject fallback = FeedView.this.api.popular(1, 20);
                        FeedView.this.main.post(new Runnable() {
                            @Override // java.lang.Runnable
                            public final void run() {
                                if (version != FeedView.this.loadVersion) {
                                    return;
                                }
                                int fallbackVersion = FeedView.this.loadVersion + 1;
                                FeedView.this.loadVersion = fallbackVersion;
                                FeedView.this.lambda$load$3(fallbackVersion, fallback, true, false, 1);
                            }
                        });
                    }
                }, "o11a1-feed-fallback").start();
            }
        }, 3000L);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$load$4(final int page, int freshIndex, int fetchRow, final int version, final boolean reset, final boolean allowCruise) {
        JSONObject result = this.api.recommend(page, 20, freshIndex, fetchRow);
        JSONObject value = (result == null || !result.optBoolean("ok", false)) ? this.api.popular(page, 20) : result;
        if (reset && (value == null || !value.optBoolean("ok", false) || value.optJSONArray("items") == null || value.optJSONArray("items").length() == 0)) {
            JSONObject fallback = this.api.popular(page, 20);
            if (fallback != null && fallback.optBoolean("ok", false) && fallback.optJSONArray("items") != null && fallback.optJSONArray("items").length() > 0) {
                value = fallback;
            }
        }
        final JSONObject selected = value;
        this.main.post(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda9
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$load$3(version, selected, reset, allowCruise, page);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$load$3(int version, JSONObject value, boolean reset, boolean allowCruise, int page) {
        if (version != this.loadVersion) {
            return;
        }
        this.loading = false;
        if (value == null || !value.optBoolean("ok", false)) {
            if (reset && this.adapter.getItemCount() == 0 && this.resetRetries < 2) {
                this.resetRetries++;
                this.main.postDelayed(new Runnable() {
                    @Override // java.lang.Runnable
                    public final void run() {
                        if (version == FeedView.this.loadVersion) {
                            FeedView.this.load(true);
                        }
                    }
                }, 700L);
                return;
            }
            if (reset || this.adapter.getItemCount() == 0) {
                reportInitialReady();
                return;
            }
            return;
        }
        List<VideoItem> rawRows = parseItems(value);
        List<VideoItem> rows = FeedFilterSettings.filter(this.context, rawRows);
        this.hasMore = !rawRows.isEmpty();
        this.nextPage++;
        this.fresh++;
        storeFresh(this.fresh);
        int warmPage = this.nextPage;
        int warmFresh = this.fresh;
        this.api.prefetchRecommend(warmPage, 20, warmFresh, ((Math.max(1, warmPage) - 1) * 5) + 1);
        if (reset) {
            this.resetRetries = 0;
            this.deferredRows.clear();
            final boolean keepScroll = this.keepScrollOnReset && !rows.isEmpty();
            final int keepIndex = this.restoredScrollIndex;
            final int keepOffset = this.restoredScrollOffset;
            this.items.clear();
            this.items.addAll(rows);
            this.adapter.setItems(rows);
            if (keepScroll) {
                this.keepScrollOnReset = false;
                this.list.post(new Runnable() {
                    @Override // java.lang.Runnable
                    public void run() {
                        if (FeedView.this.layoutManager != null) {
                            int index = Math.max(0, Math.min(keepIndex, FeedView.this.adapter.getItemCount() - 1));
                            FeedView.this.layoutManager.scrollToPositionWithOffset(index, keepOffset);
                        }
                    }
                });
            } else {
                this.keepScrollOnReset = false;
                this.list.scrollToPosition(0);
            }
            syncImmersive();
            saveFeedState();
            this.main.postDelayed(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda14
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$load$1();
                }
            }, 250L);
            this.main.post(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda15
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.prefetchSources();
                }
            });
            if (!FeedFilterSettings.isActive(this.context) || !rows.isEmpty()) {
                reportInitialReady();
            }
            fillFilteredFeed(0);
        } else {
            if (isFrictionless() && !allowCruise) {
                this.deferredRows.addAll(rows);
                return;
            }
            final int appendStart = this.adapter.getItemCount();
            this.adapter.append(rows);
            this.items.addAll(rows);
            this.main.postDelayed(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda16
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$load$2(appendStart);
                }
            }, 250L);
            this.main.post(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda15
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.prefetchSources();
                }
            });
            Log.d(TAG, "append page=" + page + " rows=" + rows.size() + " items=" + this.items.size() + " adapter=" + this.adapter.getItemCount());
            syncImmersive();
            if (allowCruise) {
                this.frictionlessLoadAttempts = 0;
            }
            fillFilteredFeed(appendStart);
        }
        if (!this.immersiveMode) {
            schedulePreview();
        }
        if (!this.immersiveMode) {
            this.main.post(new FeedView$$ExternalSyntheticLambda17(this));
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$load$1() {
        prefetchCovers(0, 12);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$load$2(int appendStart) {
        prefetchCovers(appendStart, 8);
    }

    private void reportInitialReady() {
        if (this.initialReadyReported) {
            return;
        }
        this.initialReadyReported = true;
        hideFeedSkeleton();
        this.host.onFeedReady();
    }

    private void showFeedSkeleton(int mode) {
        if (this.feedSkeleton == null) {
            this.feedSkeleton = new FeedSkeletonView(this.context);
            addView(this.feedSkeleton, new FrameLayout.LayoutParams(-1, -1));
        }
        this.feedSkeleton.setMode(mode);
        this.feedSkeleton.setVisibility(0);
        this.feedSkeleton.bringToFront();
    }

    private void hideFeedSkeleton() {
        if (this.feedSkeleton != null) {
            this.feedSkeleton.setVisibility(8);
        }
    }

    private void fillFilteredFeed(int appendStart) {
        if (!FeedFilterSettings.isActive(this.context)) {
            this.filterFilling = false;
            reportInitialReady();
            return;
        }
        if (this.adapter.getItemCount() > 0) {
            reportInitialReady();
        }
        if (!this.filterFilling) {
            this.filterFillBase = appendStart;
        }
        int added = this.adapter.getItemCount() - this.filterFillBase;
        if (added >= 20 || !this.hasMore || this.filterFillPasses >= 8) {
            this.filterFilling = false;
            this.filterFillPasses = 0;
            reportInitialReady();
        } else {
            this.filterFilling = true;
            this.filterFillPasses++;
            this.main.postDelayed(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda13
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$fillFilteredFeed$5();
                }
            }, 120L);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$fillFilteredFeed$5() {
        if (!this.hasMore || this.loading) {
            return;
        }
        load(false, true);
    }

    private List<VideoItem> parseItems(JSONObject json) {
        List<VideoItem> rows = new ArrayList<>();
        JSONArray array = json.optJSONArray("items");
        if (array == null) {
            return rows;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject row = array.optJSONObject(i);
            if (row != null) {
                rows.add(VideoItem.from(row));
            }
        }
        return rows;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void schedulePreview() {
        if (this.feedPaused) {
            return;
        }
        prefetchSources();
        if (!this.previewEnabled || this.immersiveMode || this.grid) {
            return;
        }
        this.main.removeCallbacks(this.previewRunnable);
        this.main.postDelayed(this.previewRunnable, 180L);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void scheduleScrollPreview() {
        if (this.feedPaused || !this.previewEnabled || this.immersiveMode || this.grid || this.searchOpen) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - this.lastScrollPreviewAt < 140) {
            return;
        }
        this.lastScrollPreviewAt = now;
        this.main.removeCallbacks(this.previewRunnable);
        this.main.postDelayed(this.previewRunnable, 60L);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void prefetchSources() {
        if (this.immersiveMode || this.items.isEmpty() || this.api == null) {
            return;
        }
        int first = this.layoutManager == null ? 0 : this.layoutManager.findFirstVisibleItemPosition();
        if (first < 0) {
            first = 0;
        }
        int last = this.layoutManager == null ? -1 : this.layoutManager.findLastVisibleItemPosition();
        int qn = NativeTheme.quality(this.context);
        int end = Math.min(this.items.size(), Math.max(first + 4, last + 1));
        end = Math.min(end, first + 6);
        for (int i = first; i < end; i++) {
            this.api.prefetchPlayQuality(this.items.get(i), qn, i - first < 4);
        }
    }

    void setPreviewEnabled(boolean value) {
        this.previewEnabled = value;
        NativeTheme.prefs(this.context).edit().putBoolean("feed_preview", value).apply();
        if (!value) {
            this.main.removeCallbacks(this.previewRunnable);
            this.previewToken++;
            this.previewPosition = -1;
            stopPreviewPreload();
            if (this.previewEngine != null) {
                this.previewEngine.pause();
                previewHidden(true);
                return;
            }
            return;
        }
        schedulePreview();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void startPreview() {
        if (this.feedPaused || !this.previewEnabled || this.immersiveMode || this.grid || this.searchOpen || this.adapter.getItemCount() == 0) {
            return;
        }
        int first = this.layoutManager.findFirstVisibleItemPosition();
        int last = this.layoutManager.findLastVisibleItemPosition();
        if (first < 0) {
            return;
        }
        int middleTop = getHeight() / 3;
        int middleBottom = (getHeight() * 2) / 3;
        int best = -1;
        int bestOverlap = 0;
        for (int index = first; index <= last; index++) {
            View child = this.layoutManager.findViewByPosition(index);
            if (child instanceof HomeCardView) {
                FrameLayout host = ((HomeCardView) child).mediaHost();
                int top = child.getTop() + host.getTop();
                int bottom = host.getHeight() + top;
                int overlap = Math.min(bottom, middleBottom) - Math.max(top, middleTop);
                if (overlap > bestOverlap) {
                    bestOverlap = overlap;
                    best = index;
                }
            }
        }
        if (best < 0) {
            this.previewPosition = -1;
            previewHidden(true);
            if (this.previewEngine != null) {
                this.previewEngine.pause();
                return;
            }
            return;
        }
        this.previewPosition = best;
        final int previewIndex = best;
        View child2 = this.layoutManager.findViewByPosition(previewIndex);
        FrameLayout mediaHost = null;
        VideoItem item = null;
        if (child2 instanceof HomeCardView) {
            HomeCardView card = (HomeCardView) child2;
            mediaHost = card.mediaHost();
            item = card.item();
        }
        if (mediaHost == null || item == null) {
            return;
        }
        if (item.bvid.isEmpty()) {
            return;
        }
        final VideoItem previewItem = item;
        String key = item.bvid + ":" + item.cid;
        if (this.previewEngine == null || !key.equals(this.previewKey) || this.previewEngine.player().getCurrentMediaItem() == null) {
            if (adoptPreviewPreload(mediaHost, item, key, previewIndex)) {
                return;
            }
            this.previewKey = key;
            this.previewToken++;
            final int token = this.previewToken;
            if (this.previewEngine == null) {
                this.previewEngine = new VideoEngine(this.context, this.cookies, true);
                bindPreviewListener(this.previewEngine);
            }
            this.previewEngine.setFitMode();
            previewHidden(true);
            if (this.previewEngine.view().getParent() instanceof ViewGroup) {
                ((ViewGroup) this.previewEngine.view().getParent()).removeView(this.previewEngine.view());
            }
            mediaHost.addView(this.previewEngine.view(), new FrameLayout.LayoutParams(-1, -1));
            this.previewEngine.view().setAlpha(0.0f);
            this.previewEngine.view().setVisibility(0);
            attachPreviewDanmaku(mediaHost, item.cid);
            showPreviewResolving(mediaHost);
            this.pool.execute(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda18
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$startPreview$7(previewItem, token, previewIndex);
                }
            });
            return;
        }
        previewHidden(false);
        attachPreviewDanmaku(mediaHost, this.previewCid);
        this.previewEngine.play();
        schedulePreviewReveal();
        schedulePreviewPreload();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$startPreview$7(final VideoItem previewItem, final int token, final int previewIndex) {
        final JSONObject result = this.api.playQuality(previewItem.bvid, previewItem.cid, NativeTheme.previewQuality(this.context));
        this.main.post(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda21
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$startPreview$6(token, result, previewIndex, previewItem);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$startPreview$6(int token, JSONObject value, int previewIndex, VideoItem previewItem) {
        if (token != this.previewToken || this.feedPaused || value == null) {
            return;
        }
        if (!value.optBoolean("ok", false)) {
            return;
        }
        View current = this.layoutManager.findViewByPosition(previewIndex);
        if (current == null) {
            return;
        }
        String url = value.optString("url", value.optString("remote", ""));
        String backup = value.optString("backup", value.optString("backupRemote", ""));
        if (url.isEmpty()) {
            return;
        }
        String audio = value.optString(MimeTypes.BASE_TYPE_AUDIO, "");
        String audioBackup = value.optString("audioBackup", "");
        this.previewSource = value;
        this.previewQuality = value.optInt("quality", NativeTheme.previewQuality(this.context));
        this.previewQualityLabel = value.optString("qualityLabel", "");
        this.previewCid = value.optLong(CmcdConfiguration.KEY_CONTENT_ID, previewItem.cid);
        this.previewAvailableQn = readQualities(value.optJSONArray("availableQn"));
        this.previewEngine.load(url, backup, audio, audioBackup, true, false, true, previewStartMs(previewItem), value);
        FrameLayout statusHost = null;
        if (current instanceof HomeCardView) {
            statusHost = ((HomeCardView) current).mediaHost();
        }
        showPreviewLoading(statusHost, this.previewEngine);
        attachPreviewDanmaku(statusHost, this.previewCid);
        schedulePreviewReveal();
    }

    private void bindPreviewListener(final VideoEngine value) {
        value.setListener(new VideoEngine.Listener() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView.5
            @Override // com.o11a1.videotest.VideoEngine.Listener
            public void onProgress(long positionMs, long durationMs, boolean playing) {
                if (FeedView.this.previewEngine != value) {
                    return;
                }
                if (FeedView.this.previewDanmaku != null) {
                    FeedView.this.previewDanmaku.setPlaying(playing, positionMs);
                }
                if (!FeedView.this.previewSuppressed && value.hasRenderedFirstFrame()) {
                    FeedView.this.previewEngine.view().setAlpha(1.0f);
                    FeedView.this.previewEngine.view().setVisibility(0);
                    FeedView.this.hidePreviewStatus();
                }
                if (value.player().getPlaybackState() == 2) {
                    View child = FeedView.this.previewPosition < 0 ? null : FeedView.this.layoutManager.findViewByPosition(FeedView.this.previewPosition);
                    if (child instanceof HomeCardView) {
                        FeedView.this.showPreviewLoading(((HomeCardView) child).mediaHost(), value);
                    }
                } else if (value.hasRenderedFirstFrame()) {
                    FeedView.this.hidePreviewStatus();
                }
            }

            @Override // com.o11a1.videotest.VideoEngine.Listener
            public void onReady() {
                if (FeedView.this.previewEngine == value) {
                    FeedView.this.schedulePreviewPreload();
                }
            }

            @Override // com.o11a1.videotest.VideoEngine.Listener
            public void onFirstFrame() {
                if (FeedView.this.previewEngine != value) {
                    return;
                }
                FeedView.this.previewEngine.view().setAlpha(1.0f);
                FeedView.this.previewEngine.view().setVisibility(0);
                FeedView.this.hidePreviewStatus();
                FeedView.this.schedulePreviewPreload();
            }

            @Override // com.o11a1.videotest.VideoEngine.Listener
            public void onError(String message) {
                if (FeedView.this.previewEngine == value) {
                    FeedView.this.previewEngine.view().setAlpha(0.0f);
                    FeedView.this.previewEngine.view().setVisibility(4);
                    FeedView.this.hidePreviewStatus();
                } else if (FeedView.this.previewPreloadEngine == value) {
                    FeedView.this.stopPreviewPreload();
                }
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void schedulePreviewPreload() {
        if (!this.previewEnabled || this.immersiveMode || this.grid || this.previewPosition < 0 || this.previewPosition + 1 >= this.items.size() || this.api == null) {
            return;
        }
        final VideoItem item = this.items.get(this.previewPosition + 1);
        if (item.bvid == null || item.bvid.isEmpty()) {
            return;
        }
        final String key = item.bvid + ":" + item.cid;
        if (this.previewPreloadKey.equals(key) || this.previewPreloadPendingKey.equals(key)) {
            return;
        }
        stopPreviewPreload();
        final int token = this.previewPreloadToken + 1;
        this.previewPreloadToken = token;
        this.previewPreloadPendingKey = key;
        final int index = this.previewPosition + 1;
        this.pool.execute(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda20
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$schedulePreviewPreload$9(item, token, key, index);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$schedulePreviewPreload$9(VideoItem target, final int token, final String key, final int index) {
        final JSONObject value = this.api.playQuality(target.bvid, target.cid, NativeTheme.previewQuality(this.context));
        this.main.post(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda6
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$schedulePreviewPreload$8(token, key, value, index);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$schedulePreviewPreload$8(int token, String key, JSONObject value, int index) {
        if (token == this.previewPreloadToken && this.previewPreloadPendingKey.equals(key)) {
            this.previewPreloadPendingKey = "";
            if (value != null && value.optBoolean("ok", false) && !value.optString("url", "").isEmpty()) {
                String url = value.optString("url", value.optString("remote", ""));
                String backup = value.optString("backup", value.optString("backupRemote", ""));
                if (url.isEmpty()) {
                    return;
                }
                VideoEngine engine = new VideoEngine(this.context, this.cookies, true, true);
                engine.setActiveTrackEnabled(false);
                bindPreviewListener(engine);
                engine.setFitMode();
                engine.load(url, backup, value.optString(MimeTypes.BASE_TYPE_AUDIO, ""), value.optString("audioBackup", ""), false, true, true, 0L, value);
                this.previewPreloadEngine = engine;
                this.previewPreloadSource = value;
                this.previewPreloadKey = key;
                this.previewPreloadIndex = index;
                if (this.previewPosition == index) {
                    startPreview();
                }
            }
        }
    }

    private boolean adoptPreviewPreload(FrameLayout mediaHost, VideoItem item, String key, int index) {
        if (this.previewPreloadEngine == null || !key.equals(this.previewPreloadKey) || this.previewPreloadIndex != index || this.previewPreloadEngine.player().getCurrentMediaItem() == null || this.previewPreloadEngine.player().getPlayerError() != null) {
            return false;
        }
        final VideoEngine adopted = this.previewPreloadEngine;
        JSONObject source = this.previewPreloadSource;
        this.previewPreloadEngine = null;
        this.previewPreloadSource = null;
        this.previewPreloadKey = "";
        this.previewPreloadIndex = -1;
        this.previewPreloadPendingKey = "";
        this.previewPreloadToken++;
        if (this.previewEngine != null) {
            previewHidden(true);
            this.previewEngine.release();
            this.previewEngine = null;
        }
        this.previewEngine = adopted;
        adopted.activate();
        this.previewKey = key;
        this.previewPosition = index;
        this.previewSource = source;
        this.previewQuality = source == null ? NativeTheme.previewQuality(this.context) : source.optInt("quality", NativeTheme.previewQuality(this.context));
        this.previewQualityLabel = source != null ? source.optString("qualityLabel", "") : "";
        this.previewCid = source == null ? item.cid : source.optLong(CmcdConfiguration.KEY_CONTENT_ID, item.cid);
        this.previewAvailableQn = source == null ? new int[0] : readQualities(source.optJSONArray("availableQn"));
        bindPreviewListener(adopted);
        adopted.setFitMode();
        adopted.setMuted(false);
        adopted.player().setRepeatMode(1);
        if (adopted.view().getParent() instanceof ViewGroup) {
            ((ViewGroup) adopted.view().getParent()).removeView(adopted.view());
        }
        mediaHost.addView(adopted.view(), new FrameLayout.LayoutParams(-1, -1));
        adopted.view().setAlpha(0.0f);
        adopted.view().setVisibility(0);
        attachPreviewDanmaku(mediaHost, this.previewCid);
        adopted.play();
        showPreviewLoading(mediaHost, adopted);
        schedulePreviewReveal();
        this.main.postDelayed(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda10
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$adoptPreviewPreload$10(adopted);
            }
        }, 160L);
        schedulePreviewPreload();
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$adoptPreviewPreload$10(VideoEngine current) {
        if (this.previewEngine == current) {
            current.view().setAlpha(1.0f);
            current.view().setVisibility(0);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void stopPreviewPreload() {
        this.previewPreloadToken++;
        this.previewPreloadPendingKey = "";
        this.previewPreloadKey = "";
        this.previewPreloadIndex = -1;
        this.previewPreloadSource = null;
        if (this.previewPreloadEngine != null) {
            this.previewPreloadEngine.release();
            this.previewPreloadEngine = null;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public ImmersiveFeedView.Handoff takePreviewHandoff(VideoItem item) {
        if (item != null && this.previewEngine != null && !this.previewKey.isEmpty() && this.previewKey.equals(item.bvid + ":" + item.cid) && this.previewEngine.player().getCurrentMediaItem() != null && this.previewEngine.player().getPlayerError() == null) {
            hidePreviewStatus();
            ImmersiveFeedView.Handoff handoff = new ImmersiveFeedView.Handoff();
            handoff.engine = this.previewEngine;
            handoff.bvid = item.bvid;
            handoff.cid = this.previewCid > 0 ? this.previewCid : item.cid;
            handoff.quality = this.previewQuality > 0 ? this.previewQuality : NativeTheme.previewQuality(this.context);
            handoff.qualityLabel = this.previewQualityLabel;
            handoff.availableQn = this.previewAvailableQn;
            handoff.positionMs = Math.max(0L, this.previewEngine.player().getCurrentPosition());
            handoff.durationMs = Math.max(0L, this.previewEngine.player().getDuration());
            this.previewEngine = null;
            this.previewKey = "";
            this.previewPosition = -1;
            this.previewSource = null;
            return handoff;
        }
        if (item == null || this.previewPreloadEngine == null || this.previewPreloadKey.isEmpty() || !this.previewPreloadKey.equals(item.bvid + ":" + item.cid) || this.previewPreloadEngine.player().getCurrentMediaItem() == null || this.previewPreloadEngine.player().getPlayerError() != null) {
            return null;
        }
        VideoEngine preload = this.previewPreloadEngine;
        JSONObject source = this.previewPreloadSource;
        hidePreviewStatus();
        previewHidden(true);
        this.previewPreloadEngine = null;
        this.previewPreloadSource = null;
        this.previewPreloadKey = "";
        this.previewPreloadIndex = -1;
        this.previewPreloadPendingKey = "";
        this.previewPreloadToken++;
        if (this.previewEngine != null) {
            this.previewEngine.release();
            this.previewEngine = null;
        }
        this.previewKey = "";
        this.previewPosition = -1;
        this.previewSource = null;
        ImmersiveFeedView.Handoff handoff = new ImmersiveFeedView.Handoff();
        handoff.engine = preload;
        handoff.bvid = item.bvid;
        handoff.cid = source == null ? item.cid : source.optLong(CmcdConfiguration.KEY_CONTENT_ID, item.cid);
        handoff.quality = source == null ? NativeTheme.previewQuality(this.context) : source.optInt("quality", NativeTheme.previewQuality(this.context));
        handoff.qualityLabel = source == null ? "" : source.optString("qualityLabel", "");
        handoff.availableQn = source == null ? new int[0] : readQualities(source.optJSONArray("availableQn"));
        handoff.positionMs = Math.max(0L, preload.player().getCurrentPosition());
        handoff.durationMs = Math.max(0L, preload.player().getDuration());
        return handoff;
    }

    private long previewStartMs(VideoItem item) {
        if (item == null || item.bvid == null || item.bvid.isEmpty()) {
            return 0L;
        }
        long seconds = Math.max(WatchStore.position(item.bvid, item.cid), Math.max(0, item.progressSec));
        if (seconds < 5) {
            return 0L;
        }
        if (item.durationSec > 0 && ((long) item.durationSec) - seconds <= 3) {
            return 0L;
        }
        return 1000 * seconds;
    }

    private static int[] readQualities(JSONArray values) {
        if (values == null || values.length() == 0) {
            return new int[0];
        }
        int[] out = new int[values.length()];
        int count = 0;
        for (int i = 0; i < values.length(); i++) {
            int qn = values.optInt(i, 0);
            if (qn > 0) {
                out[count] = qn;
                count++;
            }
        }
        return count == out.length ? out : Arrays.copyOf(out, count);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void pausePreviewIfOffscreen() {
        if (this.previewEngine == null || this.previewPosition < 0) {
            return;
        }
        View child = this.layoutManager.findViewByPosition(this.previewPosition);
        int top = this.list.getPaddingTop();
        int bottom = this.list.getHeight() - this.list.getPaddingBottom();
        boolean visible = child != null && child.getBottom() > top && child.getTop() < bottom;
        if (!visible) {
            previewHidden(true);
            this.previewEngine.pause();
        }
    }

    private LoadingStatusView ensurePreviewStatus(FrameLayout host) {
        if (this.previewStatus == null) {
            this.previewStatus = new LoadingStatusView(this.context, true);
        }
        LoadingStatusView status = this.previewStatus;
        if (status.getParent() instanceof ViewGroup && status.getParent() != host) {
            ((ViewGroup) status.getParent()).removeView(status);
        }
        if (status.getParent() == null) {
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2);
            params.gravity = 51;
            params.leftMargin = NativeTheme.dp(this.context, 10.0f);
            params.topMargin = NativeTheme.dp(this.context, 10.0f);
            host.addView(status, params);
        }
        return status;
    }

    private void showPreviewResolving(FrameLayout host) {
        if (host == null) {
            return;
        }
        ensurePreviewStatus(host).showStep(LoadingStatusView.STEP_RESOLVE);
    }

    private void showPreviewLoading(FrameLayout host, VideoEngine engine) {
        if (host == null || engine == null) {
            return;
        }
        LoadingStatusView status = ensurePreviewStatus(host);
        status.bind(engine);
        status.show();
    }

    private void hidePreviewStatus() {
        if (this.previewStatus == null) {
            return;
        }
        this.previewStatus.hide();
        if (this.previewStatus.getParent() instanceof ViewGroup) {
            ((ViewGroup) this.previewStatus.getParent()).removeView(this.previewStatus);
        }
    }

    private void previewHidden(boolean hidden) {
        this.previewSuppressed = hidden;
        if (hidden) {
            hidePreviewStatus();
        } else if (this.previewEngine != null && this.previewEngine.player().getPlaybackState() == 2) {
            View child = this.previewPosition < 0 ? null : this.layoutManager.findViewByPosition(this.previewPosition);
            if (child instanceof HomeCardView) {
                showPreviewLoading(((HomeCardView) child).mediaHost(), this.previewEngine);
            }
        }
        if (this.previewEngine == null) {
            return;
        }
        this.previewEngine.view().setVisibility(hidden ? 4 : 0);
        if (this.previewDanmaku != null) {
            this.previewDanmaku.setVisibility(hidden ? 8 : 0);
            long position = this.previewEngine.player().getCurrentPosition();
            this.previewDanmaku.setPlaying(!hidden && this.previewEngine.isPlaying(), position);
        }
    }

    private void schedulePreviewReveal() {
        final VideoEngine engine = this.previewEngine;
        final int position = this.previewPosition;
        if (engine == null || position < 0) {
            return;
        }
        final int[] tries = new int[1];
        this.main.postDelayed(new Runnable() {
            @Override // java.lang.Runnable
            public void run() {
                if (FeedView.this.previewEngine != engine || FeedView.this.previewSuppressed) {
                    return;
                }
                View child = FeedView.this.layoutManager.findViewByPosition(position);
                if (!(child instanceof HomeCardView)) {
                    return;
                }
                if (engine.player().getPlaybackState() != 3) {
                    if (tries[0]++ < 6) {
                        FeedView.this.main.postDelayed(this, 300L);
                    }
                    return;
                }
                if (!engine.hasRenderedFirstFrame()) {
                    engine.view().setVisibility(0);
                    engine.rebindView();
                    engine.player().seekTo(Math.max(0L, engine.player().getCurrentPosition() + 1L));
                }
                engine.view().setAlpha(1.0f);
                engine.view().setVisibility(0);
                FeedView.this.hidePreviewStatus();
            }
        }, 300L);
    }

    private void attachPreviewDanmaku(FrameLayout host, long cid) {        if (host == null) {
            return;
        }
        if (this.previewDanmaku == null) {
            this.previewDanmaku = new DanmakuView(this.context, this.api, this.extras);
        }
        if (this.previewDanmaku.getParent() instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) this.previewDanmaku.getParent();
            if (parent != host) {
                parent.removeView(this.previewDanmaku);
            }
        }
        if (this.previewDanmaku.getParent() == null) {
            host.addView(this.previewDanmaku, new FrameLayout.LayoutParams(-1, -1));
        }
        this.previewDanmaku.bringToFront();
        this.previewDanmaku.setVisibility(0);
        if (cid > 0 && cid != this.previewDanmakuCid) {
            this.previewDanmakuCid = cid;
            this.previewDanmaku.load(cid);
        }
        if (this.previewEngine != null) {
            this.previewDanmaku.setPlaying(this.previewEngine.isPlaying(), this.previewEngine.player().getCurrentPosition());
        }
    }

    @Override // android.view.ViewGroup, android.view.View
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateSystemGestureExclusions();
        updateTopLayout(null);
        requestApplyInsets();
    }

    @Override // android.view.ViewGroup, android.view.View
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
    }

    @Override // android.view.View
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateSystemGestureExclusions();
        updateTopLayout(null);
    }

    private void updateSystemGestureExclusions() {
    }

    @Override // android.view.ViewGroup
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (this.searchOpen) {
            return false;
        }
        switch (event.getActionMasked()) {
            case 0:
                this.gestureDownX = event.getX();
                this.gestureDownY = event.getY();
                this.gestureStartAt = System.currentTimeMillis();
                this.searchDragging = false;
                this.feedMovingAtTouch = isFeedMoving();
                return false;
            case 1:
            default:
                return false;
            case 2:
                float dx = event.getX() - this.gestureDownX;
                float dy = event.getY() - this.gestureDownY;
                float width = Math.max(1, getWidth());
                boolean leftZone = this.gestureDownX < width / 6.0f;
                boolean rightZone = this.gestureDownX > (5.0f * width) / 6.0f;
                if (this.searchDragging || this.feedMovingAtTouch || Math.abs(dx) <= NativeTheme.dp(this.context, 28.0f) || Math.abs(dx) <= Math.abs(dy) * 1.3f) {
                    return false;
                }
                if (rightZone && dx < 0.0f) {
                    beginSearchDrag(false);
                    this.searchDragging = true;
                    return true;
                }
                if (leftZone && dx > 0.0f) {
                    beginSearchDrag(true);
                    this.searchDragging = true;
                    return true;
                }
                this.suppressCardTapUntil = System.currentTimeMillis() + 600;
                return false;
        }
    }

    @Override // android.view.View
    public boolean onTouchEvent(MotionEvent event) {
        float translation;
        float fMax;
        if (!this.searchDragging) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case 1:
            case 3:
                if (this.searchFromLeft) {
                    translation = Math.max(0.0f, event.getX() - this.gestureDownX);
                } else {
                    translation = Math.max(0.0f, this.gestureDownX - event.getX());
                }
                long elapsed = Math.max(1L, System.currentTimeMillis() - this.gestureStartAt);
                float velocity = translation / (elapsed / 1000.0f);
                this.searchDragging = false;
                if (translation > getWidth() * 0.26f || velocity > 350.0f) {
                    openSearch();
                } else {
                    closeSearch(true);
                }
                return true;
            case 2:
                if (this.searchFromLeft) {
                    fMax = Math.max(0.0f, event.getX() - this.gestureDownX);
                } else {
                    fMax = Math.max(0.0f, this.gestureDownX - event.getX());
                }
                updateSearchDrag(fMax);
                return true;
            default:
                return true;
        }
    }

    private void beginSearchDrag(boolean fromLeft) {
        Haptics.tap(this);
        ensureSearch();
        this.searchOpen = false;
        this.searchFromLeft = fromLeft;
        this.suppressCardTapUntil = System.currentTimeMillis() + 600;
        this.searchView.setVisibility(0);
        SearchView searchView = this.searchView;
        int width = getWidth();
        if (fromLeft) {
            width = -width;
        }
        searchView.setTranslationX(width);
        this.list.setTranslationX(0.0f);
        previewHidden(true);
        if (this.previewEngine != null) {
            this.previewEngine.pause();
        }
        if (!this.immersiveMode || this.immersive == null) {
            return;
        }
        this.immersive.pause();
    }

    private void updateSearchDrag(float translation) {
        if (this.searchView == null) {
            return;
        }
        if (this.searchFromLeft) {
            this.searchView.setTranslationX(Math.min(0.0f, (-getWidth()) + translation));
            this.list.setTranslationX(0.18f * translation);
        } else {
            this.searchView.setTranslationX(Math.max(0.0f, getWidth() - translation));
            this.list.setTranslationX((-translation) * 0.18f);
        }
    }

    private void ensureSearch() {
        if (this.searchView != null) {
            return;
        }
        this.searchView = new SearchView(this.context, this.api, new SearchView.OnOpen() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda0
            @Override // com.o11a1.videotest.SearchView.OnOpen
            public final void open(VideoItem videoItem) {
                this.f$0.lambda$ensureSearch$11(videoItem);
            }
        }, new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda11
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.closeSearchFromButton();
            }
        });
        addView(this.searchView, new FrameLayout.LayoutParams(-1, -1));
        this.searchView.setVisibility(8);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$ensureSearch$11(VideoItem item) {
        this.host.onOpenPlayer(item, null, null);
    }

    void openSearchFromHost() {
        ensureSearch();
        openSearch();
    }

    private void openSearch() {
        this.searchView.animate().cancel();
        this.searchView.resetForClose();
        this.searchOpen = true;
        if (this.immersiveMode && this.immersive != null) {
            this.immersive.pause();
        } else if (this.previewEngine != null) {
            previewHidden(true);
            this.previewEngine.pause();
        }
        this.searchView.setVisibility(0);
        this.searchView.setTranslationX(0.0f);
        this.list.setTranslationX(0.0f);
        this.host.onSearchVisibility(true);
        this.searchView.focus();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void closeSearchFromButton() {
        closeSearch(true);
    }

    private void closeSearch(boolean animate) {
        if (this.searchView == null) {
            return;
        }
        this.searchOpen = false;
        this.host.onSearchVisibility(false);
        float target = -getWidth();
        if (animate) {
            this.searchView.animate().translationX(target).setDuration(220L).withEndAction(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda19
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$closeSearch$12();
                }
            }).start();
            this.searchView.prepareForClose();
            return;
        }
        this.searchView.prepareForClose();
        this.searchView.resetForClose();
        this.searchView.setVisibility(8);
        this.searchView.setTranslationX(target);
        this.list.setTranslationX(0.0f);
        resumeAfterSearch();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$closeSearch$12() {
        this.searchView.resetForClose();
        this.searchView.setVisibility(8);
        this.list.setTranslationX(0.0f);
        resumeAfterSearch();
    }

    private void resumeAfterSearch() {
        if (this.feedPaused) {
            return;
        }
        if (this.immersiveMode) {
            if (this.immersive != null) {
                this.immersive.resume();
                return;
            }
            return;
        }
        schedulePreview();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void beginFrictionlessMonitor() {
        if (this.frictionlessActive || this.frictionlessMonitoring || !FrictionlessSettings.enabled(this.context)) {
            return;
        }
        this.frictionlessMonitoring = true;
        this.frictionlessLocked = false;
        long now = System.currentTimeMillis();
        this.frictionlessStartAt = now;
        this.frictionlessLastAt = now;
        this.frictionlessLastOffset = this.list.computeVerticalScrollOffset();
        this.frictionlessSpeed = 0.0f;
        this.frictionlessLoadAttempts = 0;
        previewHidden(true);
        if (this.previewEngine != null) {
            this.previewEngine.pause();
        }
        this.main.removeCallbacks(this.monitorTick);
        this.main.postDelayed(this.monitorTick, 40L);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void monitorFrictionless() {
        if (this.frictionlessMonitoring) {
            if (!FrictionlessSettings.enabled(this.context)) {
                stopFrictionless(true);
                return;
            }
            long now = System.currentTimeMillis();
            long elapsed = now - this.frictionlessLastAt;
            int offset = this.list.computeVerticalScrollOffset();
            if (elapsed >= 40) {
                float speed = ((offset - this.frictionlessLastOffset) * 1000.0f) / elapsed;
                this.frictionlessSpeed = speed;
                this.frictionlessLastOffset = offset;
                this.frictionlessLastAt = now;
                float target = FrictionlessSettings.cruisePxPerSecond(this.context);
                if (speed > 0.0f && speed <= target) {
                    lockFrictionless();
                    return;
                }
            }
            if (this.list.getScrollState() != 0 && this.list.canScrollVertically(1) && now - this.frictionlessStartAt <= 2500) {
                this.main.postDelayed(this.monitorTick, 40L);
            } else {
                stopFrictionless(true);
            }
        }
    }

    private void lockFrictionless() {
        this.frictionlessMonitoring = false;
        this.frictionlessLocked = true;
        this.frictionlessActive = true;
        this.frictionlessLoadAttempts = 0;
        this.frictionlessRemainder = 0.0f;
        this.list.stopScroll();
        this.frameLastNs = 0L;
        Choreographer.getInstance().removeFrameCallback(this.driveFrame);
        Choreographer.getInstance().postFrameCallback(this.driveFrame);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void driveFrictionless(long frameTimeNanos) {
        if (this.frictionlessActive) {
            if (!FrictionlessSettings.enabled(this.context)) {
                stopFrictionless(true);
                return;
            }
            if (this.frameLastNs == 0) {
                this.frameLastNs = frameTimeNanos;
                Choreographer.getInstance().postFrameCallback(this.driveFrame);
                return;
            }
            float dt = Math.min(0.1f, Math.max(0.0f, (frameTimeNanos - this.frameLastNs) / 1.0E9f));
            this.frameLastNs = frameTimeNanos;
            if (dt <= 0.0f) {
                Choreographer.getInstance().postFrameCallback(this.driveFrame);
                return;
            }
            if (!this.list.canScrollVertically(1)) {
                this.frictionlessRemainder = 0.0f;
                if (!this.deferredRows.isEmpty()) {
                    List<VideoItem> rows = new ArrayList<>(this.deferredRows);
                    this.deferredRows.clear();
                    this.adapter.append(rows);
                    this.frictionlessLoadAttempts = 0;
                    Choreographer.getInstance().postFrameCallback(this.driveFrame);
                    return;
                }
                if (this.hasMore) {
                    if (!this.loading) {
                        if (this.frictionlessLoadAttempts < 2) {
                            this.frictionlessLoadAttempts++;
                            load(false, true);
                        } else {
                            stopFrictionless(true);
                            return;
                        }
                    }
                    Choreographer.getInstance().postFrameCallback(this.driveFrame);
                    return;
                }
                stopFrictionless(true);
                return;
            }
            this.frictionlessLoadAttempts = 0;
            this.frictionlessRemainder += FrictionlessSettings.cruisePxPerSecond(this.context) * dt;
            int delta = (int) this.frictionlessRemainder;
            if (delta > 0) {
                this.frictionlessRemainder -= delta;
                this.list.scrollBy(0, delta);
            }
            Choreographer.getInstance().postFrameCallback(this.driveFrame);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void stopFrictionless(boolean restartPreview) {
        boolean wasActive = this.frictionlessActive || this.frictionlessMonitoring || this.frictionlessPending;
        this.frictionlessActive = false;
        this.frictionlessMonitoring = false;
        this.frictionlessPending = false;
        this.frictionlessLocked = false;
        this.frictionlessSpeed = 0.0f;
        this.frictionlessLoadAttempts = 0;
        this.frictionlessRemainder = 0.0f;
        this.main.removeCallbacks(this.monitorTick);
        Choreographer.getInstance().removeFrameCallback(this.driveFrame);
        if (wasActive) {
            this.main.postDelayed(new FeedView$$ExternalSyntheticLambda7(this), 180L);
            if (restartPreview) {
                this.main.postDelayed(new Runnable() {
        final FeedView f$0 = FeedView.this; // from class: com.o11a1.videotest.FeedView$$ExternalSyntheticLambda8
                    @Override // java.lang.Runnable
                    public final void run() {
                        this.f$0.maybeLoadMore();
                    }
                }, 260L);
            }
        }
        if (!wasActive || !restartPreview) {
            return;
        }
        schedulePreview();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean isFrictionless() {
        return this.frictionlessActive || this.frictionlessMonitoring || this.frictionlessPending;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void maybeLoadMore() {
        if (!this.immersiveMode && this.adapter != null && this.layoutManager != null && !this.touching && !isFeedMoving() && this.deferredRows.isEmpty() && this.layoutManager.findLastVisibleItemPosition() >= this.adapter.getItemCount() - 3) {
            load(false);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void flushDeferredRows() {
        if (this.deferredRows.isEmpty()) {
            return;
        }
        if (this.touching || isFeedMoving()) {
            this.main.postDelayed(new FeedView$$ExternalSyntheticLambda7(this), 220L);
            return;
        }
        List<VideoItem> rows = new ArrayList<>(this.deferredRows);
        this.deferredRows.clear();
        this.adapter.append(rows);
        this.items.addAll(rows);
        syncImmersive();
        if (!this.immersiveMode) {
            schedulePreview();
        }
        maybeLoadMore();
        trimIfNeeded();
    }

    private void syncImmersive() {
        if (this.immersive != null) {
            this.immersive.setItems(new ArrayList(this.items));
        }
    }

    private void discardImmersiveFront(int count) {
        if (count <= 0 || this.items.isEmpty()) {
            return;
        }
        int safe = Math.min(count, this.items.size());
        if (safe <= 0) {
            return;
        }
        this.items.subList(0, safe).clear();
        this.adapter.removeFirst(safe);
        if (this.restoredScrollIndex > 0) {
            this.restoredScrollIndex = Math.max(0, this.restoredScrollIndex - safe);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void trimIfNeeded() {
        View anchorView;
        if (this.immersiveMode || this.loading || this.filterFilling || this.trimming || this.items.size() <= 100 || this.touching || isFeedMoving() || !this.deferredRows.isEmpty() || this.searchOpen || this.layoutManager == null || this.list.getWindowToken() == null) {
            return;
        }
        Log.d(TAG, "trim check items=" + this.items.size() + " moving=" + isFeedMoving() + " loading=" + this.loading);
        int anchor = this.layoutManager.findFirstVisibleItemPosition();
        if (anchor < 0 || anchor >= this.items.size() || (anchorView = this.layoutManager.findViewByPosition(anchor)) == null) {
            return;
        }
        int keepAbove = Math.max(0, anchor - 20);
        int overflow = this.items.size() - 100;
        int remove = Math.min(overflow, keepAbove);
        if (this.grid) {
            remove -= remove % 2;
        }
        if (remove < 10) {
            return;
        }
        int anchorOffset = anchorView.getTop() - this.list.getPaddingTop();
        this.trimming = true;
        if (this.previewPosition >= 0 && this.previewPosition < remove) {
            previewHidden(true);
            if (this.previewEngine != null) {
                this.previewEngine.pause();
            }
            this.previewPosition = -1;
            this.previewKey = "";
        }
        this.items.subList(0, remove).clear();
        this.adapter.removeFirst(remove);
        Log.d(TAG, "trim remove=" + remove + " anchor=" + anchor + " left=" + this.items.size());
        if (this.previewPosition >= 0) {
            this.previewPosition -= remove;
        }
        int newAnchor = anchor - remove;
        if (newAnchor >= 0 && newAnchor < this.adapter.getItemCount()) {
            this.layoutManager.scrollToPositionWithOffset(newAnchor, anchorOffset);
        }
        this.trimming = false;
        if (this.immersive != null) {
            syncImmersive();
        }
        this.main.postDelayed(new FeedView$$ExternalSyntheticLambda17(this), 140L);
    }

    boolean isImmersiveMode() {
        return this.immersiveMode;
    }

    boolean canAdoptImmersiveHandback(String bvid) {
        return this.immersiveMode && this.immersive != null && this.immersive.isCurrentBvid(bvid);
    }

    void adoptImmersiveHandback(ImmersiveFeedView.Handoff handoff) {
        if (this.immersive == null) {
            if (handoff == null || handoff.engine == null) {
                return;
            }
            handoff.engine.release();
            return;
        }
        this.immersive.adoptPlayerHandback(handoff);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean isFeedMoving() {
        return this.frictionlessActive || this.frictionlessMonitoring || this.frictionlessPending || !(this.list == null || this.list.getScrollState() == 0);
    }

    boolean canOpenCard() {
        return (this.suppressCardTapForTouch || isFeedMoving() || System.currentTimeMillis() < this.suppressCardTapUntil) ? false : true;
    }

    void onResumeFeed() {
        this.feedPaused = false;
        this.api.setBackgroundPrefetchPaused(false);
        if (this.searchOpen) {
            return;
        }
        if (this.immersiveMode) {
            if (this.immersive != null) {
                this.immersive.resume();
                return;
            }
            return;
        }
        schedulePreview();
    }

    void onPauseFeed() {
        this.feedPaused = true;
        this.api.setBackgroundPrefetchPaused(true);
        saveFeedState();
        this.previewToken++;
        this.main.removeCallbacks(this.previewRunnable);
        stopPreviewPreload();
        if (this.immersiveMode && this.immersive != null) {
            this.immersive.pause();
        } else if (this.previewEngine != null) {
            previewHidden(true);
            this.previewEngine.pause();
        }
    }

    void destroy() {
        stopFrictionless(false);
        hidePreviewStatus();
        this.deferredRows.clear();
        this.previewToken++;
        this.previewPosition = -1;
        stopPreviewPreload();
        this.main.removeCallbacksAndMessages(null);
        this.pool.shutdownNow();
        this.feedLoadPool.shutdownNow();
        if (this.previewEngine != null) {
            this.previewEngine.release();
            this.previewEngine = null;
        }
        if (this.previewDanmaku != null) {
            this.previewDanmaku.destroy();
            this.previewDanmaku = null;
            this.previewDanmakuCid = 0L;
        }
        if (this.searchView != null) {
            this.searchView.destroy();
        }
        if (this.immersive != null) {
            this.immersive.destroy();
            this.immersive = null;
        }
    }

    boolean isSearchOpen() {
        return this.searchOpen;
    }

    boolean isGrid() {
        return this.grid;
    }

    void applyFeedLayoutMode(int mode) {
        boolean nextGrid;
        boolean nextImmersive;
        LinearLayoutManager linearLayoutManager;
        int safe = Math.max(0, Math.min(2, mode));
        if (safe != 1) {
            nextGrid = false;
        } else {
            nextGrid = true;
        }
        if (safe != 2) {
            nextImmersive = false;
        } else {
            nextImmersive = true;
        }
        HomeFeedLayout.setMode(this.context, safe);
        if (this.grid == nextGrid && this.immersiveMode == nextImmersive) {
            return;
        }
        showFeedSkeleton(safe);
        this.initialReadyReported = false;
        this.items.clear();
        this.adapter.setItems(new ArrayList());
        if (this.immersive != null) {
            this.immersive.setItems(new ArrayList());
        }
        this.resetRetries = 0;
        this.nextPage = 1;
        this.hasMore = true;
        this.grid = nextGrid;
        this.immersiveMode = nextImmersive;
        applyFeedPaper();
        if (this.host != null) {
            this.host.onImmersiveChanged(nextImmersive);
        }
        stopFrictionless(false);
        stopPreviewPreload();
        previewHidden(true);
        hidePreviewStatus();
        this.previewPosition = -1;
        if (this.previewEngine != null) {
            this.previewEngine.pause();
        }
        if (this.previewEngine != null && (this.previewEngine.view().getParent() instanceof ViewGroup)) {
            ((ViewGroup) this.previewEngine.view().getParent()).removeView(this.previewEngine.view());
        }
        if (nextGrid || nextImmersive) {
            if (this.previewEngine != null) {
                this.previewEngine.release();
                this.previewEngine = null;
            }
            this.previewKey = "";
            this.previewSource = null;
            this.previewCid = 0L;
            this.previewQualityLabel = "";
            this.previewAvailableQn = new int[0];
        }
        this.deferredRows.clear();
        if (this.immersive != null) {
            this.immersive.stop();
        }
        if (this.immersiveMode) {
            if (this.toolbarHidden) {
                this.toolbarHidden = false;
                if (this.host != null) {
                    this.host.onToolbarHidden(false);
                }
            }
            this.list.setVisibility(8);
            this.topBlur.setVisibility(8);
            if (this.immersive != null) {
                this.immersive.setVisibility(0);
                this.immersive.setItems(new ArrayList(this.items));
                this.immersive.start();
            }
        } else {
            if (this.immersive != null) {
                this.immersive.setVisibility(8);
            }
            if (this.toolbarHidden) {
                this.toolbarHidden = false;
                if (this.host != null) {
                    this.host.onToolbarHidden(false);
                }
            }
            this.list.setVisibility(0);
            this.topBlur.setVisibility(0);
            if (this.grid) {
                linearLayoutManager = new GridLayoutManager(this.context, 2);
            } else {
                linearLayoutManager = new LinearLayoutManager(this.context);
            }
            this.layoutManager = linearLayoutManager;
            this.list.setLayoutManager(this.layoutManager);
            this.list.setPadding(this.grid ? NativeTheme.dp(this.context, 2.0f) : 0, statusBar(), this.grid ? NativeTheme.dp(this.context, 2.0f) : 0, NativeTheme.dp(this.context, 104.0f) + bottomInset());
            this.list.scrollToPosition(0);
        }
        this.loading = false;
        this.resetRetries = 0;
        load(true);
    }

    void setGrid(boolean z) {
        applyFeedLayoutMode(z ? 1 : 0);
    }

    void closeSearchFromHost() {
        closeSearch(true);
    }

    /* JADX INFO: Access modifiers changed from: private */
    final class CardAdapter extends RecyclerView.Adapter<CardHolder> {
        private final List<VideoItem> items;

        private CardAdapter() {
            this.items = new ArrayList();
        }

        void setItems(List<VideoItem> values) {
            this.items.clear();
            if (values != null) {
                this.items.addAll(values);
            }
            notifyDataSetChanged();
        }

        void append(List<VideoItem> values) {
            if (values == null || values.isEmpty()) {
                return;
            }
            int start = this.items.size();
            this.items.addAll(values);
            notifyItemRangeInserted(start, values.size());
        }

        void removeFirst(int count) {
            int safe = Math.max(0, Math.min(count, this.items.size()));
            if (safe == 0) {
                return;
            }
            this.items.subList(0, safe).clear();
            notifyItemRangeRemoved(0, safe);
        }

        @Override // androidx.recyclerview.widget.RecyclerView.Adapter
        public CardHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (FeedView.this.grid) {
                HomeGridCardView card = new HomeGridCardView(FeedView.this.context);
                int margin = NativeTheme.dp(FeedView.this.context, 2.0f);
                RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(-1, -2);
                params.setMargins(margin, 0, margin, NativeTheme.dp(FeedView.this.context, 8.0f));
                card.setLayoutParams(params);
                return new CardHolder(null, card);
            }
            HomeCardView card2 = new HomeCardView(FeedView.this.context);
            RecyclerView.LayoutParams params2 = new RecyclerView.LayoutParams(-1, -2);
            params2.bottomMargin = NativeTheme.dp(FeedView.this.context, 14.0f);
            card2.setLayoutParams(params2);
            return new CardHolder(card2, null);
        }

        @Override // androidx.recyclerview.widget.RecyclerView.Adapter
        public void onBindViewHolder(final CardHolder holder, int position) {
            final VideoItem item = this.items.get(position);
            if (FeedView.this.grid && holder.gridCard != null) {
                holder.gridCard.setItem(item, new Runnable() {
        final CardAdapter f$0 = CardAdapter.this; // from class: com.o11a1.videotest.FeedView$CardAdapter$$ExternalSyntheticLambda0
                    @Override // java.lang.Runnable
                    public final void run() {
                        this.f$0.lambda$onBindViewHolder$0(item, holder);
                    }
                });
            } else if (holder.card != null) {
                holder.card.setItem(item, new Runnable() {
        final CardAdapter f$0 = CardAdapter.this; // from class: com.o11a1.videotest.FeedView$CardAdapter$$ExternalSyntheticLambda1
                    @Override // java.lang.Runnable
                    public final void run() {
                        this.f$0.lambda$onBindViewHolder$1(item);
                    }
                }, new Runnable() {
        final CardAdapter f$0 = CardAdapter.this; // from class: com.o11a1.videotest.FeedView$CardAdapter$$ExternalSyntheticLambda2
                    @Override // java.lang.Runnable
                    public final void run() {
                        this.f$0.lambda$onBindViewHolder$2(item, holder);
                    }
                });
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$onBindViewHolder$0(VideoItem item, CardHolder holder) {
            if (FeedView.this.canOpenCard()) {
                FeedView.this.host.onOpenPlayer(item, holder.gridCard.mediaHost(), FeedView.this.takePreviewHandoff(item));
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$onBindViewHolder$1(VideoItem item) {
            if (FeedView.this.canOpenCard()) {
                FeedView.this.host.onOpenProfile(item.mid);
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$onBindViewHolder$2(VideoItem item, CardHolder holder) {
            if (FeedView.this.canOpenCard()) {
                FeedView.this.host.onOpenPlayer(item, holder.card.mediaHost(), FeedView.this.takePreviewHandoff(item));
            }
        }

        @Override // androidx.recyclerview.widget.RecyclerView.Adapter
        public int getItemCount() {
            return this.items.size();
        }

        @Override // androidx.recyclerview.widget.RecyclerView.Adapter
        public int getItemViewType(int i) {
            return FeedView.this.grid ? 1 : 0;
        }
    }

    static final class CardHolder extends RecyclerView.ViewHolder {
        final HomeCardView card;
        final HomeGridCardView gridCard;

        CardHolder(HomeCardView card, HomeGridCardView gridCard) {
            super(card != null ? card : gridCard);
            this.card = card;
            this.gridCard = gridCard;
        }
    }
}
