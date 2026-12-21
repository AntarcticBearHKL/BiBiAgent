package com.bibiagent.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.Html;
import android.text.SpannableStringBuilder;
import android.text.style.ImageSpan;
import android.text.style.TypefaceSpan;
import android.util.LruCache;
import android.widget.TextView;
import androidx.media3.common.C;
import androidx.media3.ui.DefaultTimeBar;
import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/* JADX INFO: loaded from: classes3.dex */
final class CommentText {
    private static final LruCache<String, Drawable> CACHE = new LruCache<String, Drawable>(64) {
        /* JADX INFO: Access modifiers changed from: protected */
        @Override // android.util.LruCache
        public int sizeOf(String key, Drawable value) {
            return 1;
        }
    };
    private static final LruCache<String, String> HTML_CACHE = new LruCache<>(256);

    private CommentText() {
    }

    static CharSequence build(Context context, String raw, Map<String, String> emotes, int emoteDp, TextView host) {
        String text = raw == null ? "" : raw;
        if (text.indexOf('<') >= 0 || text.indexOf('&') >= 0) {
            String cached;
            synchronized (HTML_CACHE) {
                cached = HTML_CACHE.get(text);
            }
            if (cached == null) {
                try {
                    cached = Html.fromHtml(text, 0).toString();
                } catch (Throwable th) {
                    cached = text;
                }
                synchronized (HTML_CACHE) {
                    HTML_CACHE.put(text, cached);
                }
            }
            text = cached;
        }
        if (emotes == null || emotes.isEmpty() || text.isEmpty()) {
            return text;
        }
        List<String> keys = new ArrayList<>(emotes.keySet());
        Collections.sort(keys, new Comparator() {
            @Override // java.util.Comparator
            public final int compare(Object obj, Object obj2) {
                return CommentText.lambda$build$0((String) obj, (String) obj2);
            }
        });
        int size = Math.max(1, NativeTheme.dp(context, emoteDp));
        SpannableStringBuilder out = new SpannableStringBuilder();
        int index = 0;
        while (index < text.length()) {
            String matched = null;
            for (String key : keys) {
                if (!key.isEmpty() && text.startsWith(key, index)) {
                    matched = key;
                    break;
                }
            }
            if (matched == null) {
                int cp = text.codePointAt(index);
                int count = Character.charCount(cp);
                int start = out.length();
                out.append((CharSequence) text, index, index + count);
                if (isEmoji(cp)) {
                    out.setSpan(new TypefaceSpan(C.SANS_SERIF_NAME), start, out.length(), 33);
                }
                index += count;
            } else {
                String url = emotes.get(matched);
                if (url != null && !url.isEmpty()) {
                    EmoteDrawable drawable = new EmoteDrawable(context, host, size);
                    // ImageSpan(Drawable, ...) measures itself from the drawable's
                    // bounds (DynamicDrawableSpan.getSize uses Rect.right/bottom),
                    // so the bounds must be set up front or the span collapses to
                    // zero width and the emoji disappears from the text.
                    drawable.setBounds(0, 0, size, size);
                    int start2 = out.length();
                    out.append((char) 65532);
                    out.setSpan(new ImageSpan(drawable, 1), start2, start2 + 1, 33);
                    load(context, url, drawable, size);
                    index += matched.length();
                } else {
                    out.append((CharSequence) matched);
                    index += matched.length();
                }
            }
        }
        return out;
    }

    static /* synthetic */ int lambda$build$0(String a, String b) {
        return b.length() - a.length();
    }

    private static boolean isEmoji(int cp) {
        return (cp >= 126976 && cp <= 129791) || (cp >= 9728 && cp <= 10175) || ((cp >= 11008 && cp <= 11263) || cp == 65039 || cp == 8205);
    }

    private static void load(Context context, final String url, final EmoteDrawable drawable, int size) {
        Drawable cached = CACHE.get(url);
        if (cached != null) {
            drawable.setImage(cached);
        } else {
            CustomTarget<Drawable> target = new CustomTarget<Drawable>(size, size) {
                @Override // com.bumptech.glide.request.target.Target
                public void onResourceReady(Drawable resource, Transition<? super Drawable> transition) {
                    CommentText.CACHE.put(url, resource);
                    drawable.loadTarget = null;
                    drawable.setImage(resource);
                }

                @Override // com.bumptech.glide.request.target.Target
                public void onLoadCleared(Drawable placeholder) {
                    if (drawable.loadTarget == this) drawable.loadTarget = null;
                }

                @Override // com.bumptech.glide.request.target.Target
                public void onLoadFailed(Drawable errorDrawable) {
                    if (drawable.loadTarget == this) drawable.loadTarget = null;
                }
            };
            // Glide only keeps a weak reference to CustomTarget; hold it on the
            // drawable until the request finishes so the image actually arrives.
            drawable.loadTarget = target;
            Glide.with(context).load(ImageGlideModule.imageHost(url)).override(size, size).into(target);
        }
    }

    private static final class EmoteDrawable extends Drawable {
        Drawable image;
        Object loadTarget;
        private final TextView host;
        private final int placeholderColor;
        private final int size;
        private final Paint paint = new Paint(3);
        private final RectF rect = new RectF();

        EmoteDrawable(Context context, TextView host, int size) {
            this.host = host;
            this.size = size;
            this.placeholderColor = NativeTheme.isDark(context) ? DefaultTimeBar.DEFAULT_UNPLAYED_COLOR : 436207616;
        }

        void setImage(Drawable value) {
            this.image = value;
            if (this.image != null) {
                this.image.setCallback(this.host);
                if (this.image instanceof android.graphics.drawable.Animatable) {
                    try {
                        ((android.graphics.drawable.Animatable) this.image).start();
                    } catch (Throwable th) {
                    }
                }
            }
            invalidateSelf();
            if (this.host != null) {
                try {
                    this.host.invalidate();
                } catch (Throwable th) {
                }
            }
        }

        @Override // android.graphics.drawable.Drawable
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            this.paint.setColor(this.placeholderColor);
            float r = this.size * 0.22f;
            this.rect.set(bounds);
            canvas.drawRoundRect(this.rect, r, r, this.paint);
            if (this.image == null) {
                return;
            }
            this.image.setBounds(bounds);
            this.image.draw(canvas);
        }

        @Override // android.graphics.drawable.Drawable
        public void setAlpha(int alpha) {
            this.paint.setAlpha(alpha);
        }

        @Override // android.graphics.drawable.Drawable
        public void setColorFilter(ColorFilter colorFilter) {
            this.paint.setColorFilter(colorFilter);
        }

        @Override // android.graphics.drawable.Drawable
        public int getOpacity() {
            return -3;
        }

        @Override // android.graphics.drawable.Drawable
        public int getIntrinsicWidth() {
            return this.size;
        }

        @Override // android.graphics.drawable.Drawable
        public int getIntrinsicHeight() {
            return this.size;
        }
    }
}
