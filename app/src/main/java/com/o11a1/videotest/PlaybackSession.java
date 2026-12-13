package com.o11a1.videotest;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.session.MediaSession;
import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;

/* JADX INFO: loaded from: classes3.dex */
final class PlaybackSession {
    private static final String CHANNEL_ID = "o11a1_playback";
    private static final int NOTIFICATION_ID = 1101;
    private static MediaSession session;
    private static Player attachedPlayer;
    private static VideoItem attachedItem;
    private static Bitmap artwork;
    private static String artworkUrl = "";
    private static Player.Listener playerListener;

    private PlaybackSession() {
    }

    static void attach(Context context, Player player, VideoItem item) {
        if (context == null || player == null || item == null || !PlaybackSettings.lockScreen(context)) {
            detach(player);
            return;
        }
        release();
        attachedPlayer = player;
        attachedItem = item;
        final MediaMetadata.Builder metadata = new MediaMetadata.Builder()
            .setTitle(item.title == null ? "" : item.title)
            .setArtist(item.owner == null ? "" : item.owner);
        if (item.pic != null && !item.pic.isEmpty()) {
            try {
                metadata.setArtworkUri(Uri.parse(item.pic));
            } catch (Throwable ignored) {
            }
        }
        final MediaMetadata value = metadata.build();
        Player wrapped = new ForwardingPlayer(player) {
            @Override // androidx.media3.common.ForwardingPlayer, androidx.media3.common.Player
            public MediaItem getCurrentMediaItem() {
                MediaItem base = super.getCurrentMediaItem();
                return base == null ? null : base.buildUpon().setMediaMetadata(value).build();
            }

            @Override // androidx.media3.common.ForwardingPlayer, androidx.media3.common.Player
            public MediaItem getMediaItemAt(int index) {
                MediaItem base = super.getMediaItemAt(index);
                return base == null ? null : base.buildUpon().setMediaMetadata(value).build();
            }
        };
        try {
            PendingIntent intent = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            session = new MediaSession.Builder(context, wrapped)
                .setSessionActivity(intent)
                .build();
            ensureChannel(context);
            playerListener = new Player.Listener() {
                @Override // androidx.media3.common.Player.Listener
                public void onIsPlayingChanged(boolean isPlaying) {
                    postNotification();
                }

                @Override // androidx.media3.common.Player.Listener
                public void onPlaybackStateChanged(int state) {
                    postNotification();
                }
            };
            player.addListener(playerListener);
            loadArtwork(context, item.pic);
            postNotification();
        } catch (Throwable th) {
            session = null;
            attachedPlayer = null;
            attachedItem = null;
        }
    }

    static void detach(Player player) {
        if (attachedPlayer == null) {
            return;
        }
        if (player != null && attachedPlayer != player) {
            return;
        }
        if (playerListener != null && attachedPlayer != null) {
            try {
                attachedPlayer.removeListener(playerListener);
            } catch (Throwable ignored) {
            }
        }
        playerListener = null;
        try {
            if (session != null) {
                session.release();
            }
        } catch (Throwable ignored) {
        }
        try {
            NotificationManagerCompat.from(getContext()).cancel(NOTIFICATION_ID);
        } catch (Throwable ignored) {
        }
        session = null;
        attachedPlayer = null;
        attachedItem = null;
        artwork = null;
        artworkUrl = "";
    }

    static void toggle() {
        if (attachedPlayer == null) {
            return;
        }
        if (attachedPlayer.isPlaying()) {
            attachedPlayer.pause();
        } else {
            attachedPlayer.play();
        }
        postNotification();
    }

    private static Context getContext() {
        return NativeTheme.appContext();
    }

    private static void release() {
        detach(null);
    }

    private static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        NotificationManager manager = (NotificationManager) context.getSystemService("notification");
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "播放控制", NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(NotificationCompat.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);
    }

    private static void postNotification() {
        Context context = getContext();
        if (context == null || attachedPlayer == null || attachedItem == null || session == null || !PlaybackSettings.lockScreen(context)) {
            return;
        }
        try {
            PendingIntent content = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent toggle = PendingIntent.getBroadcast(context, 1,
                new Intent(context, PlaybackActionReceiver.class).setAction("com.o11a1.videotest.TOGGLE"),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            boolean playing = attachedPlayer.isPlaying();
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_video)
                .setContentTitle(attachedItem.title == null ? "视频" : attachedItem.title)
                .setContentText(attachedItem.owner == null ? "" : attachedItem.owner)
                .setContentIntent(content)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(playing)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                    playing ? "暂停" : "播放", toggle)
                .setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(session.getSessionCompatToken())
                    .setShowActionsInCompactView(0));
            if (artwork != null) {
                builder.setLargeIcon(artwork);
            }
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
        } catch (Throwable th) {
        }
    }

    private static void loadArtwork(Context context, String url) {
        if (url == null || url.isEmpty()) {
            artwork = null;
            artworkUrl = "";
            return;
        }
        if (url.equals(artworkUrl)) {
            return;
        }
        artworkUrl = url;
        artwork = null;
        try {
            Glide.with(context.getApplicationContext()).asBitmap().load(url).override(512, 512)
                .into(new CustomTarget<Bitmap>(512, 512) {
                    @Override // com.bumptech.glide.request.target.CustomTarget, com.bumptech.glide.request.target.Target
                    public void onResourceReady(Bitmap resource, Transition<? super Bitmap> transition) {
                        artwork = resource;
                        postNotification();
                    }

                    @Override // com.bumptech.glide.request.target.CustomTarget, com.bumptech.glide.request.target.Target
                    public void onLoadCleared(Drawable placeholder) {
                    }
                });
        } catch (Throwable th) {
        }
    }
}
