package com.wsjtz.android;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Persisted station config: My Call / My Grid (substituted into the Tx
 * macro templates in MainActivity) and which connected audio input
 * device to capture from, set from SettingsActivity.
 */
final class StationSettings {
    static final int NO_DEVICE_ID = -1;

    private static final String PREFS_NAME = "wsjtz_settings";
    private static final String KEY_MY_CALL = "my_call";
    private static final String KEY_MY_GRID = "my_grid";
    private static final String KEY_AUDIO_DEVICE_ID = "audio_device_id";

    private StationSettings() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static String myCall(Context context) {
        return prefs(context).getString(KEY_MY_CALL, "");
    }

    static String myGrid(Context context) {
        return prefs(context).getString(KEY_MY_GRID, "");
    }

    static int preferredAudioDeviceId(Context context) {
        return prefs(context).getInt(KEY_AUDIO_DEVICE_ID, NO_DEVICE_ID);
    }

    static void save(Context context, String myCall, String myGrid, int audioDeviceId) {
        prefs(context).edit()
                .putString(KEY_MY_CALL, myCall.trim().toUpperCase(Locale.US))
                .putString(KEY_MY_GRID, myGrid.trim().toUpperCase(Locale.US))
                .putInt(KEY_AUDIO_DEVICE_ID, audioDeviceId)
                .apply();
    }
}
