package com.o11a1.videotest;

import android.content.Context;

/* First-run tutorial completion marker. */
final class TutorialSettings {
    private static final String KEY_DONE = "tutorial_done_v1";

    private TutorialSettings() {
    }

    static boolean completed(Context context) {
        return NativeTheme.prefs(context).getBoolean(KEY_DONE, false);
    }

    static void markCompleted(Context context) {
        NativeTheme.prefs(context).edit().putBoolean(KEY_DONE, true).apply();
    }
}
