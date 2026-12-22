package com.wsjtz.android;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Persisted station config, set from SettingsActivity: My Call / My Grid
 * (substituted into MainActivity's Tx macro templates), which connected
 * audio input device to capture from, Band Activity display formatting,
 * free-text Tx macros, and an ignore list of callsigns to filter out of
 * Band Activity. Every setter here persists immediately -- there is no
 * separate "Save" step to batch.
 */
final class StationSettings {
    static final int NO_DEVICE_ID = -1;
    static final int DEFAULT_DECODED_TEXT_SIZE_SP = 11;

    private static final String PREFS_NAME = "wsjtz_settings";
    private static final String KEY_MY_CALL = "my_call";
    private static final String KEY_MY_GRID = "my_grid";
    private static final String KEY_AUDIO_DEVICE_ID = "audio_device_id";
    private static final String KEY_BLANK_LINE_BETWEEN_PERIODS = "blank_line_between_periods";
    private static final String KEY_START_NEW_PERIOD_AT_TOP = "start_new_period_at_top";
    private static final String KEY_DECODED_TEXT_SIZE_SP = "decoded_text_size_sp";
    private static final String KEY_FREE_TEXT_MACROS = "free_text_macros";
    private static final String KEY_IGNORE_LIST = "ignore_list";
    private static final String KEY_SHOW_MENUS = "show_menus";
    private static final String KEY_SWL_MODE = "swl_mode";
    private static final String KEY_DARK_MODE = "dark_mode";
    private static final String KEY_HIGHLIGHT_NEW_CALL = "highlight_new_call";
    private static final String KEY_HIGHLIGHT_NEW_GRID = "highlight_new_grid";
    private static final String KEY_HIGHLIGHT_WORKED_B4 = "highlight_worked_b4";
    private static final String KEY_HIGHLIGHT_MY_CALL = "highlight_my_call";
    private static final String KEY_HIGHLIGHT_CQ = "highlight_cq";
    private static final String KEY_HIGHLIGHT_73 = "highlight_73";
    private static final String KEY_FILTERING_ENABLED = "filtering_enabled";
    private static final String KEY_MONITOR_OFF_AT_STARTUP = "monitor_off_at_startup";
    private static final String KEY_SHOW_DISTANCE = "show_distance";
    private static final String KEY_SHOW_BEARING = "show_bearing";
    private static final String KEY_MILES = "miles";
    private static final String KEY_SINGLE_DECODE = "single_decode";
    private static final String KEY_SHOW_DXCC = "show_dxcc";
    private static final String KEY_PRINCIPAL_PREFIX = "principal_prefix";
    private static final String KEY_WATERFALL_VISIBLE = "waterfall_visible";
    private static final String KEY_IGNORE_LIST_RESET_MINUTES = "ignore_list_reset_minutes";
    private static final String KEY_IGNORE_LIST_LAST_RESET = "ignore_list_last_reset";
    private static final String KEY_RIG_PROTOCOL = "rig_protocol";
    private static final String KEY_RIG_BAUD_RATE = "rig_baud_rate";
    private static final String KEY_RIG_POLL_INTERVAL_SECONDS = "rig_poll_interval_seconds";

    /** {@link #rigProtocol}'s persisted values: matches no rig configured / {@code RigManager.ProtocolType} ordinals. */
    static final int RIG_PROTOCOL_NONE = -1;
    static final int RIG_PROTOCOL_YAESU_FT817 = 0;
    static final int RIG_PROTOCOL_KENWOOD = 1;
    static final int DEFAULT_RIG_BAUD_RATE = 38400;
    static final int DEFAULT_RIG_POLL_INTERVAL_SECONDS = 8;

    private StationSettings() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Raw access for {@link MultiSettings}'s generic per-configuration snapshot/restore -- every key this class persists lives in one flat store, so a full snapshot of it is exactly one configuration's settings. */
    static SharedPreferences rawPrefs(Context context) {
        return prefs(context);
    }

    static String myCall(Context context) {
        return prefs(context).getString(KEY_MY_CALL, "");
    }

    static void setMyCall(Context context, String call) {
        prefs(context).edit().putString(KEY_MY_CALL, call.trim()).apply();
    }

    static String myGrid(Context context) {
        return prefs(context).getString(KEY_MY_GRID, "");
    }

    static void setMyGrid(Context context, String grid) {
        prefs(context).edit().putString(KEY_MY_GRID, grid.trim()).apply();
    }

    static int preferredAudioDeviceId(Context context) {
        return prefs(context).getInt(KEY_AUDIO_DEVICE_ID, NO_DEVICE_ID);
    }

    static void setPreferredAudioDeviceId(Context context, int deviceId) {
        prefs(context).edit().putInt(KEY_AUDIO_DEVICE_ID, deviceId).apply();
    }

    /** Matches the real app's default (checked). */
    static boolean blankLineBetweenPeriods(Context context) {
        return prefs(context).getBoolean(KEY_BLANK_LINE_BETWEEN_PERIODS, true);
    }

    static void setBlankLineBetweenPeriods(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_BLANK_LINE_BETWEEN_PERIODS, value).apply();
    }

    /** Matches the real app's default (unchecked -- oldest first, newest at the bottom). */
    static boolean startNewPeriodAtTop(Context context) {
        return prefs(context).getBoolean(KEY_START_NEW_PERIOD_AT_TOP, false);
    }

    static void setStartNewPeriodAtTop(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_START_NEW_PERIOD_AT_TOP, value).apply();
    }

    static int decodedTextSizeSp(Context context) {
        return prefs(context).getInt(KEY_DECODED_TEXT_SIZE_SP, DEFAULT_DECODED_TEXT_SIZE_SP);
    }

    static void setDecodedTextSizeSp(Context context, int sizeSp) {
        prefs(context).edit().putInt(KEY_DECODED_TEXT_SIZE_SP, sizeSp).apply();
    }

    static List<String> freeTextMacros(Context context) {
        return splitLines(prefs(context).getString(KEY_FREE_TEXT_MACROS, ""));
    }

    static void setFreeTextMacros(Context context, List<String> macros) {
        prefs(context).edit().putString(KEY_FREE_TEXT_MACROS, joinLines(macros)).apply();
    }

    static List<String> ignoreList(Context context) {
        return splitLines(prefs(context).getString(KEY_IGNORE_LIST, ""));
    }

    static void setIgnoreList(Context context, List<String> calls) {
        prefs(context).edit()
                .putString(KEY_IGNORE_LIST, joinLines(calls))
                .putLong(KEY_IGNORE_LIST_LAST_RESET, System.currentTimeMillis())
                .apply();
    }

    /** WSJT-Z tab's "List reset interval" -- 0 (real app default) means never. */
    static int ignoreListResetMinutes(Context context) {
        return prefs(context).getInt(KEY_IGNORE_LIST_RESET_MINUTES, 0);
    }

    static void setIgnoreListResetMinutes(Context context, int minutes) {
        prefs(context).edit().putInt(KEY_IGNORE_LIST_RESET_MINUTES, minutes).apply();
    }

    /**
     * Matches mainwindow.cpp's periodic ZProcess check
     * (m_ignoreListReset vs. ignoreListReset() minutes): once the interval
     * has elapsed since the list was last changed, clear it. This port has
     * no equivalent always-running processing loop to hook, so MainActivity
     * calls this on every decode instead -- the comparison is plain elapsed
     * wall-clock time either way, so the exact cadence it's checked at
     * doesn't change the outcome, just how quickly it's noticed.
     */
    static void maybeAutoResetIgnoreList(Context context) {
        int minutes = ignoreListResetMinutes(context);
        if (minutes <= 0) {
            return;
        }
        long lastReset = prefs(context).getLong(KEY_IGNORE_LIST_LAST_RESET, System.currentTimeMillis());
        long elapsedMinutes = (System.currentTimeMillis() - lastReset) / 60000L;
        if (elapsedMinutes >= minutes && !ignoreList(context).isEmpty()) {
            setIgnoreList(context, Collections.emptyList());
        }
    }

    /** View menu's "Menus" toggle -- matches the real app's own persisted default (checked). */
    static boolean showMenus(Context context) {
        return prefs(context).getBoolean(KEY_SHOW_MENUS, true);
    }

    static void setShowMenus(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_SHOW_MENUS, value).apply();
    }

    /** View menu's "SWL Mode" toggle -- hides Tx-related controls (this port is Rx-only anyway). */
    static boolean swlMode(Context context) {
        return prefs(context).getBoolean(KEY_SWL_MODE, false);
    }

    static void setSwlMode(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_SWL_MODE, value).apply();
    }

    static boolean darkMode(Context context) {
        return prefs(context).getBoolean(KEY_DARK_MODE, false);
    }

    static void setDarkMode(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_DARK_MODE, value).apply();
    }

    /**
     * Colors tab's "New Call"/"New Grid"/"Worked B4" -- the only three
     * highlight categories this port can do for real, since they only need
     * wsjtx_log.adi (see AdifLog), not a DXCC/country database like the rest
     * of the Colors tab's checkboxes.
     */
    static boolean highlightNewCall(Context context) {
        return prefs(context).getBoolean(KEY_HIGHLIGHT_NEW_CALL, true);
    }

    static void setHighlightNewCall(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_HIGHLIGHT_NEW_CALL, value).apply();
    }

    static boolean highlightNewGrid(Context context) {
        return prefs(context).getBoolean(KEY_HIGHLIGHT_NEW_GRID, true);
    }

    static void setHighlightNewGrid(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_HIGHLIGHT_NEW_GRID, value).apply();
    }

    static boolean highlightWorkedB4(Context context) {
        return prefs(context).getBoolean(KEY_HIGHLIGHT_WORKED_B4, true);
    }

    static void setHighlightWorkedB4(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_HIGHLIGHT_WORKED_B4, value).apply();
    }

    /** Real app default: true (HighlightItems::defaults_, Highlight::MyCall). */
    static boolean highlightMyCall(Context context) {
        return prefs(context).getBoolean(KEY_HIGHLIGHT_MY_CALL, true);
    }

    static void setHighlightMyCall(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_HIGHLIGHT_MY_CALL, value).apply();
    }

    /** Real app default: true (HighlightItems::defaults_, Highlight::CQ). */
    static boolean highlightCq(Context context) {
        return prefs(context).getBoolean(KEY_HIGHLIGHT_CQ, true);
    }

    static void setHighlightCq(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_HIGHLIGHT_CQ, value).apply();
    }

    /** Real app default: false (Configuration::highlight_73_, "Highlight73" setting). */
    static boolean highlight73(Context context) {
        return prefs(context).getBoolean(KEY_HIGHLIGHT_73, false);
    }

    static void setHighlight73(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_HIGHLIGHT_73, value).apply();
    }

    /** Real app's "Filtering" checkbox (cb_filtering, "filter_enabled" setting, default true) -- when off, the real app's callsignFiltered() never computes New/Grid/WorkedB4 status, so nothing gets colored. */
    static boolean filteringEnabled(Context context) {
        return prefs(context).getBoolean(KEY_FILTERING_ENABLED, true);
    }

    static void setFilteringEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_FILTERING_ENABLED, value).apply();
    }

    /** Real app default: false (Configuration::monitor_off_at_startup_, "MonitorOFF" setting) -- Monitor auto-starts unless this is checked. */
    static boolean monitorOffAtStartup(Context context) {
        return prefs(context).getBoolean(KEY_MONITOR_OFF_AT_STARTUP, false);
    }

    static void setMonitorOffAtStartup(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_MONITOR_OFF_AT_STARTUP, value).apply();
    }

    /** Real app default: false (Configuration::showDistance_, "showDistance" setting). */
    static boolean showDistance(Context context) {
        return prefs(context).getBoolean(KEY_SHOW_DISTANCE, false);
    }

    static void setShowDistance(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_SHOW_DISTANCE, value).apply();
    }

    /** Real app default: false (Configuration::showBearing_, "showBearing" setting). */
    static boolean showBearing(Context context) {
        return prefs(context).getBoolean(KEY_SHOW_BEARING, false);
    }

    static void setShowBearing(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_SHOW_BEARING, value).apply();
    }

    /** Real app default: false, i.e. kilometers (Configuration::miles_, "Miles" setting). */
    static boolean miles(Context context) {
        return prefs(context).getBoolean(KEY_MILES, false);
    }

    static void setMiles(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_MILES, value).apply();
    }

    /** Real app default: false (Configuration::single_decode_, "SingleDecode" setting) -- decode just a window around the Rx frequency instead of the whole passband. */
    static boolean singleDecode(Context context) {
        return prefs(context).getBoolean(KEY_SINGLE_DECODE, false);
    }

    static void setSingleDecode(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_SINGLE_DECODE, value).apply();
    }

    /** Real app default: false (Configuration::show_DXCC_, "ShowDXCC" setting). */
    static boolean showDxcc(Context context) {
        return prefs(context).getBoolean(KEY_SHOW_DXCC, false);
    }

    static void setShowDxcc(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_SHOW_DXCC, value).apply();
    }

    /** Real app default: false (Configuration::bPrincipalPrefix_, "PrincipalPrefix" setting). */
    static boolean principalPrefix(Context context) {
        return prefs(context).getBoolean(KEY_PRINCIPAL_PREFIX, false);
    }

    static void setPrincipalPrefix(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_PRINCIPAL_PREFIX, value).apply();
    }

    /** View > Waterfall visibility, mirroring the Menus/Mini checkboxes' own persistence. */
    static boolean waterfallVisible(Context context) {
        return prefs(context).getBoolean(KEY_WATERFALL_VISIBLE, false);
    }

    static void setWaterfallVisible(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_WATERFALL_VISIBLE, value).apply();
    }

    /** Settings/Colors' "Reset Highlighting" -- matches the real app's reset_highlighting_to_defaults_push_button: restores every highlight checkbox's default state, not any decode/session data. */
    static void resetHighlightingDefaults(Context context) {
        prefs(context).edit()
                .putBoolean(KEY_HIGHLIGHT_NEW_CALL, true)
                .putBoolean(KEY_HIGHLIGHT_NEW_GRID, true)
                .putBoolean(KEY_HIGHLIGHT_WORKED_B4, true)
                .putBoolean(KEY_HIGHLIGHT_MY_CALL, true)
                .putBoolean(KEY_HIGHLIGHT_CQ, true)
                .putBoolean(KEY_HIGHLIGHT_73, false)
                .apply();
    }

    /** {@code RIG_PROTOCOL_NONE}/{@code RIG_PROTOCOL_YAESU_FT817}/{@code RIG_PROTOCOL_KENWOOD}. */
    static int rigProtocol(Context context) {
        return prefs(context).getInt(KEY_RIG_PROTOCOL, RIG_PROTOCOL_NONE);
    }

    static void setRigProtocol(Context context, int protocol) {
        prefs(context).edit().putInt(KEY_RIG_PROTOCOL, protocol).apply();
    }

    static int rigBaudRate(Context context) {
        return prefs(context).getInt(KEY_RIG_BAUD_RATE, DEFAULT_RIG_BAUD_RATE);
    }

    static void setRigBaudRate(Context context, int baudRate) {
        prefs(context).edit().putInt(KEY_RIG_BAUD_RATE, baudRate).apply();
    }

    /** 0 = polling off. */
    static int rigPollIntervalSeconds(Context context) {
        return prefs(context).getInt(KEY_RIG_POLL_INTERVAL_SECONDS, DEFAULT_RIG_POLL_INTERVAL_SECONDS);
    }

    static void setRigPollIntervalSeconds(Context context, int seconds) {
        prefs(context).edit().putInt(KEY_RIG_POLL_INTERVAL_SECONDS, seconds).apply();
    }

    /** Call before super.onCreate() in every Activity so the stored theme applies without a flash of the other one. */
    static void applyDarkMode(Context context) {
        AppCompatDelegate.setDefaultNightMode(
                darkMode(context) ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
    }

    private static List<String> splitLines(String stored) {
        List<String> lines = new ArrayList<>();
        if (stored.isEmpty()) {
            return lines;
        }
        for (String line : stored.split("\n")) {
            if (!line.isEmpty()) {
                lines.add(line);
            }
        }
        return lines;
    }

    private static String joinLines(List<String> lines) {
        return String.join("\n", lines);
    }
}
