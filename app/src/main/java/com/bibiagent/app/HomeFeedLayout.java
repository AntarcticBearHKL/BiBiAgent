package com.bibiagent.app;

import android.content.Context;

/* JADX INFO: loaded from: classes3.dex */
final class HomeFeedLayout {
    static final int GRID = 1;
    static final int IMMERSIVE = 2;
    private static final String LEGACY_GRID_KEY = "home_grid";
    static final int LIST = 0;
    private static final String MODE_KEY = "home_feed_mode";
    static final int[] displayModes = {2, 0, 1};
    static final String[] labels = {"抖音", "YouTube", "Bilibili"};

    private HomeFeedLayout() {
    }

    static int mode(Context context) {
        String string = NativeTheme.prefs(context).getString(MODE_KEY, "");
        if ("grid".equals(string)) {
            return 1;
        }
        if ("immersive".equals(string)) {
            return 2;
        }
        if ("list".equals(string)) {
            return 0;
        }
        return NativeTheme.prefs(context).getBoolean(LEGACY_GRID_KEY, false) ? 1 : 0;
    }

    static void setMode(Context context, int mode) {
        String value;
        int safe = Math.max(0, Math.min(2, mode));
        if (safe == 1) {
            value = "grid";
        } else {
            value = safe == 2 ? "immersive" : "list";
        }
        NativeTheme.prefs(context).edit().putString(MODE_KEY, value).putBoolean(LEGACY_GRID_KEY, safe == 1).apply();
    }

    static boolean isGrid(Context context) {
        return mode(context) == 1;
    }

    static boolean isImmersive(Context context) {
        return mode(context) == 2;
    }

    static int displayIndex(Context context) {
        int mode = mode(context);
        for (int i = 0; i < displayModes.length; i++) {
            if (displayModes[i] == mode) {
                return i;
            }
        }
        return displayModes.length - 1;
    }

    static int modeAtDisplayIndex(int index) {
        if (index < 0 || index >= displayModes.length) {
            return 0;
        }
        return displayModes[index];
    }

    static String title(Context context) {
        return labels[displayIndex(context)];
    }
}
