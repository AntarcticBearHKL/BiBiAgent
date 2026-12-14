package com.o11a1.videotest;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.view.GravityCompat;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CircleCrop;

/* JADX INFO: loaded from: classes3.dex */
final class HomeCardView extends LinearLayout {
    private final ImageView avatar;
    final ImageView cover;
    private final TextView duration;
    private VideoItem item;
    final FrameLayout mediaHost;
    private Runnable onAvatar;
    private Runnable onOpen;
    private final TextView owner;
    private final TextView play;
    private final View progress;
    private final View progressFill;
    private final TextView time;
    private final TextView title;

    HomeCardView(Context context) {
        super(context);
        setOrientation(1);
        setBackgroundColor(0);
        setClipChildren(false);
        FrameLayout media = new FrameLayout(context) {
        final HomeCardView f$0 = HomeCardView.this; // from class: com.o11a1.videotest.HomeCardView.1
            @Override // android.widget.FrameLayout, android.view.View
            protected void onMeasure(int widthSpec, int heightSpec) {
                int width = View.MeasureSpec.getSize(widthSpec);
                int height = Math.round((width * 9.0f) / 16.0f);
                super.onMeasure(widthSpec, View.MeasureSpec.makeMeasureSpec(height, 1073741824));
            }
        };
        media.setClipChildren(true);
        media.setBackgroundColor(NativeTheme.isDark(context) ? -15065046 : -1775636);
        addView(media, new LinearLayout.LayoutParams(-1, -2));
        this.cover = new ImageView(context);
        this.cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        this.cover.setBackgroundColor(NativeTheme.isDark(context) ? -15065046 : -1775636);
        media.addView(this.cover, new FrameLayout.LayoutParams(-1, -1));
        this.mediaHost = new FrameLayout(context);
        this.mediaHost.setBackgroundColor(0);
        this.mediaHost.setClickable(false);
        media.addView(this.mediaHost, new FrameLayout.LayoutParams(-1, -1));
        this.duration = new TextView(context);
        this.duration.setTextColor(-1);
        this.duration.setTextSize(2, 11.0f);
        this.duration.setTypeface(NativeTheme.numberTypeface());
        this.duration.setGravity(17);
        this.duration.setShadowLayer(3.0f, 1.0f, 1.0f, -872415232);
        FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(-2, -2);
        durationParams.gravity = 8388693;
        durationParams.rightMargin = NativeTheme.dp(context, 8.0f);
        durationParams.bottomMargin = NativeTheme.dp(context, 8.0f);
        media.addView(this.duration, durationParams);
        FrameLayout progressTrack = new FrameLayout(context);
        progressTrack.setBackgroundColor(1207959551);
        this.progress = progressTrack;
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(-1, NativeTheme.dp(context, 3.0f));
        progressParams.gravity = 80;
        media.addView(this.progress, progressParams);
        this.progressFill = new View(context);
        this.progressFill.setBackgroundColor(-53971);
        progressTrack.addView(this.progressFill, new FrameLayout.LayoutParams(0, -1));
        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(0);
        linearLayout.setGravity(16);
        linearLayout.setPadding(NativeTheme.dp(context, 16.0f), NativeTheme.dp(context, 16.0f), NativeTheme.dp(context, 16.0f), NativeTheme.dp(context, 16.0f));
        GradientDrawable copyBg = new GradientDrawable();
        copyBg.setColor(NativeTheme.surface(context));
        float r = NativeTheme.videoCornerRadius(context);
        copyBg.setCornerRadii(new float[]{0.0f, 0.0f, 0.0f, 0.0f, r, r, r, r});
        copyBg.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)), NativeTheme.hairline(context));
        linearLayout.setBackground(copyBg);
        linearLayout.setElevation(NativeTheme.dp(context, 3.0f));
        addView(linearLayout, new LinearLayout.LayoutParams(-1, NativeTheme.dp(context, 98.0f)));
        this.avatar = new ImageView(context);
        this.avatar.setBackground(NativeTheme.circle(NativeTheme.isDark(context) ? -15461354 : -657929));
        this.avatar.setClipToOutline(true);
        linearLayout.addView(this.avatar, new LinearLayout.LayoutParams(NativeTheme.dp(context, 50.0f), NativeTheme.dp(context, 50.0f)));
        LinearLayout text = new LinearLayout(context);
        text.setOrientation(1);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, -2, 1.0f);
        textParams.leftMargin = NativeTheme.dp(context, 12.0f);
        linearLayout.addView(text, textParams);
        this.title = new TextView(context);
        this.title.setTextColor(NativeTheme.foreground(context));
        this.title.setTextSize(2, 14.0f);
        this.title.setTypeface(NativeTheme.bodyTypeface());
        this.title.setMaxLines(2);
        this.title.setEllipsize(TextUtils.TruncateAt.END);
        NativeTheme.applyIosLineHeight(this.title, 20.0f);
        text.addView(this.title, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout meta = new LinearLayout(context);
        meta.setOrientation(0);
        meta.setGravity(16);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(-1, -2);
        metaParams.topMargin = NativeTheme.dp(context, 5.0f);
        text.addView(meta, metaParams);
        this.owner = new TextView(context);
        this.owner.setTextColor(NativeTheme.secondary(context));
        this.owner.setTextSize(2, 11.0f);
        this.owner.setTypeface(NativeTheme.bodyTypeface());
        this.owner.setSingleLine(true);
        this.owner.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(this.owner, new LinearLayout.LayoutParams(0, -2, 1.0f));
        this.play = new TextView(context);
        this.play.setTextSize(2, 11.0f);
        this.play.setTypeface(NativeTheme.numberTypeface());
        this.play.setGravity(17);
        this.play.setSingleLine(true);
        meta.addView(this.play, new LinearLayout.LayoutParams(0, -2, 1.0f));
        this.time = new TextView(context);
        this.time.setTextColor(NativeTheme.tertiary(context));
        this.time.setTextSize(2, 11.0f);
        this.time.setTypeface(NativeTheme.numberTypeface());
        this.time.setGravity(GravityCompat.END);
        this.time.setSingleLine(true);
        meta.addView(this.time, new LinearLayout.LayoutParams(0, -2, 1.0f));
        setOnClickListener(new View.OnClickListener() {
        final HomeCardView f$0 = HomeCardView.this; // from class: com.o11a1.videotest.HomeCardView$$ExternalSyntheticLambda0
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                this.f$0.lambda$new$0(view);
            }
        });
        this.avatar.setOnClickListener(new View.OnClickListener() {
        final HomeCardView f$0 = HomeCardView.this; // from class: com.o11a1.videotest.HomeCardView$$ExternalSyntheticLambda1
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                this.f$0.lambda$new$1(view);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$new$0(View v) {
        final HomeCardView f$0 = HomeCardView.this;
        if (this.onOpen != null) {
            this.onOpen.run();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$new$1(View v) {
        final HomeCardView f$0 = HomeCardView.this;
        if (this.onAvatar != null) {
            this.onAvatar.run();
        }
    }

    void setItem(VideoItem value, Runnable avatarAction, Runnable openAction) {
        this.item = value;
        this.onAvatar = avatarAction;
        this.onOpen = openAction;
        this.title.setText(value.title);
        this.owner.setText(value.owner);
        this.play.setText(value.playText.isEmpty() ? "" : value.playText + "播放");
        this.play.setTextColor(NativeTheme.playColor(getContext(), value.play));
        this.time.setText(NativeTheme.freshness(value.pubdate));
        this.time.setTextColor(NativeTheme.freshnessColor(value.pubdate));
        this.duration.setText(value.duration);
        this.duration.setVisibility(0);
        long localProgress = WatchStore.position(value.bvid, value.cid);
        long watchedSec = Math.max(value.progressSec, localProgress);
        if (watchedSec > 0 && value.durationSec > 0) {
            final float ratio = Math.min(1.0f, watchedSec / value.durationSec);
            this.progress.setVisibility(0);
            this.progress.post(new Runnable() {
        final HomeCardView f$0 = HomeCardView.this; // from class: com.o11a1.videotest.HomeCardView$$ExternalSyntheticLambda2
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$setItem$2(ratio);
                }
            });
        } else {
            this.progress.setVisibility(8);
        }
        Glide.with(this).load(value.pic).centerCrop().into(this.cover);
        if (value.ownerFace == null || value.ownerFace.isEmpty()) {
            this.avatar.setImageResource(android.R.drawable.sym_def_app_icon);
        } else {
            Glide.with(this).load(value.ownerFace).transform(new CircleCrop()).into(this.avatar);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setItem$2(float ratio) {
        ViewGroup.LayoutParams lp = this.progressFill.getLayoutParams();
        lp.width = Math.round(this.progress.getWidth() * ratio);
        this.progressFill.setLayoutParams(lp);
    }

    FrameLayout mediaHost() {
        return this.mediaHost;
    }

    VideoItem item() {
        return this.item;
    }
}
