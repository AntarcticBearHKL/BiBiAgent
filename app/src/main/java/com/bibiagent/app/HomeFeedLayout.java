package com.bibiagent.app;

import android.content.Context;

/* JADX INFO: loaded from: classes3.dex */
final class HomeFeedLayout {
    static final int GRID = 1;
    static final int IMMERSIVE = 2;
    private static final String LEGACY_GRID_KEY = "home_grid";
    private static final String MODE_KEY = "home_feed_mode";
    private static final String STORY_KEY = "home_story_mode";
    static final int[] displayModes = {2, 1};
    static final String[] labels = {"抖音", "Bilibili"};
    static final String[] storyLabels = {"传统模式", "竖屏模式"};

    private HomeFeedLayout() {
    }

    static int mode(Context context) {
        String value = NativeTheme.prefs(context).getString(MODE_KEY, "");
        if ("immersive".equals(value)) {
            return IMMERSIVE;
        }
        return GRID;
    }

    static void setMode(Context context, int mode) {
        boolean immersive = mode == IMMERSIVE;
        NativeTheme.prefs(context).edit()
            .putString(MODE_KEY, immersive ? "immersive" : "grid")
            .putBoolean(LEGACY_GRID_KEY, immersive ? false : true)
            .apply();
    }

    static boolean isGrid(Context context) {
        return mode(context) == GRID;
    }

    static boolean isImmersive(Context context) {
        return mode(context) == IMMERSIVE;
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
            return GRID;
        }
        return displayModes[index];
    }

    static String title(Context context) {
        return labels[displayIndex(context)];
    }

    static boolean isVerticalStory(Context context) {
        return "vertical".equals(NativeTheme.prefs(context).getString(STORY_KEY, ""));
    }

    static int storyIndex(Context context) {
        return isVerticalStory(context) ? 1 : 0;
    }

    static void setStoryIndex(Context context, int index) {
        NativeTheme.prefs(context).edit()
            .putString(STORY_KEY, index == 1 ? "vertical" : "traditional")
            .apply();
    }

    static String storyTitle(Context context) {
        return storyLabels[storyIndex(context)];
    }
}
