package com.bibiagent.app;

import android.content.Context;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/* JADX INFO: loaded from: classes3.dex */
final class FeedFilterSettings {
    private static final String TIME_KEY = "feed_filter_time";
    private static final String WATCHED_KEY = "feed_filter_watched";
    static final String[] timeLabels = {"关闭", "三天内", "本周", "本月", "本年"};
    static final String[] timeValues = {"off", "three", "week", "month", "year"};

    private FeedFilterSettings() {
    }

    static boolean filterWatched(Context context) {
        return NativeTheme.prefs(context).getBoolean(WATCHED_KEY, false);
    }

    static void setFilterWatched(Context context, boolean value) {
        NativeTheme.prefs(context).edit().putBoolean(WATCHED_KEY, value).apply();
    }

    static int timeIndex(Context context) {
        String value = NativeTheme.prefs(context).getString(TIME_KEY, "off");
        for (int i = 0; i < timeValues.length; i++) {
            if (timeValues[i].equals(value)) {
                return i;
            }
        }
        return 0;
    }

    static void setTimeIndex(Context context, int index) {
        int safe = Math.max(0, Math.min(timeValues.length - 1, index));
        NativeTheme.prefs(context).edit().putString(TIME_KEY, timeValues[safe]).apply();
    }

    static String timeTitle(Context context) {
        return timeLabels[timeIndex(context)];
    }

    static boolean isActive(Context context) {
        return filterWatched(context) || timeIndex(context) != 0;
    }

    static List<VideoItem> filter(Context context, List<VideoItem> items) {
        if (!isActive(context)) {
            return items;
        }
        List<VideoItem> result = new ArrayList<>();
        long start = startMillis(context);
        boolean watched = filterWatched(context);
        for (VideoItem item : items) {
            if (item == null) continue;
            if (watched && (WatchStore.hasWatched(item.bvid)
                    || (item.cid > 0 && WatchStore.hasWatchedCid(item.cid)))) {
                continue;
            }
            if (start > 0 && item.pubdate > 0) {
                long seconds = item.pubdate > 100000000000L ? item.pubdate / 1000 : item.pubdate;
                if (1000L * seconds < start) continue;
            }
            result.add(item);
        }
        return result;
    }

    /* JADX WARN: Can't fix incorrect switch cases order, some code will duplicate */
    /* JADX WARN: Code duplicated, block: B:20:0x004a  */
    private static long startMillis(Context context) {
        int index = timeIndex(context);
        if (index <= 0) {
            return 0L;
        }
        long now = System.currentTimeMillis();
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(now);
        switch (timeValues[index]) {
            case "three":
                return now - 259200000;
            case "week":
                int firstDay = calendar.getFirstDayOfWeek();
                calendar.set(7, firstDay);
                calendar.set(11, 0);
                calendar.set(12, 0);
                calendar.set(13, 0);
                calendar.set(14, 0);
                return calendar.getTimeInMillis();
            case "month":
                calendar.set(5, 1);
                calendar.set(11, 0);
                calendar.set(12, 0);
                calendar.set(13, 0);
                calendar.set(14, 0);
                return calendar.getTimeInMillis();
            case "year":
                calendar.set(6, 1);
                calendar.set(11, 0);
                calendar.set(12, 0);
                calendar.set(13, 0);
                calendar.set(14, 0);
                return calendar.getTimeInMillis();
            default:
                return 0L;
        }
    }
}
