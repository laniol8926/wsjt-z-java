package com.wsjtz.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;

import com.wsjtz.android.rig.RigManager;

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
    private static final String KEY_AUDIO_OUTPUT_DEVICE_ID = "audio_output_device_id";
    private static final String KEY_AUDIO_OUTPUT_CHANNEL = "audio_output_channel";
    private static final String KEY_BLANK_LINE_BETWEEN_PERIODS = "blank_line_between_periods";
    private static final String KEY_START_NEW_PERIOD_AT_TOP = "start_new_period_at_top";
    private static final String KEY_DECODED_TEXT_SIZE_SP = "decoded_text_size_sp";
    private static final String KEY_DECODED_TEXT_FONT_FAMILY = "decoded_text_font_family";
    private static final String KEY_DECODED_TEXT_BOLD = "decoded_text_bold";
    private static final String KEY_DECODED_TEXT_ITALIC = "decoded_text_italic";
    private static final String KEY_DECODED_TEXT_STRIKEOUT = "decoded_text_strikeout";
    private static final String KEY_DECODED_TEXT_UNDERLINE = "decoded_text_underline";
    private static final String KEY_APP_FONT_SCALE_PERCENT = "app_font_scale_percent";
    private static final String KEY_APP_FONT_FAMILY = "app_font_family";
    private static final String KEY_APP_FONT_BOLD = "app_font_bold";
    private static final String KEY_APP_FONT_ITALIC = "app_font_italic";
    private static final String KEY_APP_FONT_STRIKEOUT = "app_font_strikeout";
    private static final String KEY_APP_FONT_UNDERLINE = "app_font_underline";
    private static final String KEY_FREE_TEXT_MACROS = "free_text_macros";
    private static final String KEY_IGNORE_LIST = "ignore_list";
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
    private static final String KEY_IGNORE_LIST_RESET_MINUTES = "ignore_list_reset_minutes";
    private static final String KEY_IGNORE_LIST_LAST_RESET = "ignore_list_last_reset";
    private static final String KEY_RIG_PROTOCOL = "rig_protocol";
    private static final String KEY_RIG_BAUD_RATE = "rig_baud_rate";
    private static final String KEY_RIG_DATA_BITS = "rig_data_bits";
    private static final String KEY_RIG_STOP_BITS = "rig_stop_bits";
    private static final String KEY_RIG_HANDSHAKE = "rig_handshake";
    private static final String KEY_RIG_FORCE_DTR = "rig_force_dtr";
    private static final String KEY_RIG_FORCE_RTS = "rig_force_rts";
    private static final String KEY_RIG_PTT_METHOD = "rig_ptt_method";
    private static final String KEY_RIG_MODE_SETTING = "rig_mode_setting";
    private static final String KEY_RIG_SPLIT_OPERATION = "rig_split_operation";
    private static final String KEY_RIG_POLL_INTERVAL_SECONDS = "rig_poll_interval_seconds";
    private static final String KEY_DX_CALL = "dx_call";
    private static final String KEY_TX_TO_RX_WINDOW = "tx_to_rx_window";
    private static final String KEY_HIGHLIGHT_DX = "highlight_dx";
    private static final String KEY_HIGHLIGHT_DX_CALL_IN_MESSAGE = "highlight_dx_call_in_message";
    private static final String KEY_HIGHLIGHT_DX_GRID_IN_MESSAGE = "highlight_dx_grid_in_message";
    private static final String KEY_MONITOR_LAST_USED = "monitor_last_used";
    private static final String KEY_LAST_MONITORED_FREQUENCY_HZ = "last_monitored_frequency_hz";
    private static final String KEY_LAST_BAND = "last_band";
    private static final String KEY_HAMLIB_MODEL_ID = "hamlib_model_id";
    private static final String KEY_LAST_USB_VENDOR_ID = "last_usb_vendor_id";
    private static final String KEY_LAST_USB_PRODUCT_ID = "last_usb_product_id";
    private static final String KEY_QUICK_CALL = "quick_call";
    private static final String KEY_DISABLE_TX_ON_73 = "disable_tx_on_73";
    private static final String KEY_FORCE_CALL_1ST = "force_call_1st";
    private static final String KEY_ALTERNATE_F1F6 = "alternate_f1f6";
    private static final String KEY_CW_ID_AFTER_73 = "cw_id_after_73";
    private static final String KEY_CW_ID_INTERVAL_MINUTES = "cw_id_interval_minutes";
    private static final String KEY_ENABLE_VHF_FEATURES = "enable_vhf_features";
    private static final String KEY_AUTO_GRID = "auto_grid";
    private static final String KEY_IARU_REGION = "iaru_region";
    private static final String KEY_TYPE2_MSG_GEN = "type2_msg_gen";
    private static final String KEY_TX_QSY_ALLOWED = "tx_qsy_allowed";
    private static final String KEY_TX_WATCHDOG_MINUTES = "tx_watchdog_minutes";
    private static final String KEY_DECODE_AFTER_EME_DELAY = "decode_after_eme_delay";
    private static final String KEY_RF_POWER_PERCENT = "rf_power_percent";
    private static final String KEY_REMEMBER_POWER_TRANSMIT = "remember_power_transmit";
    private static final String KEY_REMEMBER_POWER_TUNE = "remember_power_tune";
    private static final String KEY_TX_POWER_BY_BAND_PREFIX = "tx_power_band_";
    private static final String KEY_TUNE_POWER_BY_BAND_PREFIX = "tune_power_band_";
    static final int DEFAULT_RF_POWER_PERCENT = 100;
    private static final String KEY_AUTO_CQ = "auto_cq";
    private static final String KEY_AUTO_CALL = "auto_call";
    private static final String KEY_HOLD_TX_FREQ = "hold_tx_freq";
    private static final String KEY_SEND_RR73 = "send_rr73";
    private static final String KEY_TX_FIRST = "tx_first";

    // Waterfall (WaterfallActivity / widegraph.ui parity) -- see that class's own doc comment.
    private static final String KEY_WF_CONTROLS_VISIBLE = "wf_controls_visible";
    private static final String KEY_WF_BARS = "wf_bars";
    private static final String KEY_WF_FLATTEN = "wf_flatten";
    private static final String KEY_WF_REF_SPEC = "wf_ref_spec"; // on/off, mutually exclusive w/ Flatten
    private static final String KEY_WF_SPEC_SOURCE = "wf_spec_source"; // index into SpectrumCurveView.Source
    private static final String KEY_WF_SMOOTH = "wf_smooth";
    private static final String KEY_WF_SPEC_PERCENT = "wf_spec_percent";
    private static final String KEY_WF_BINS_PER_PIXEL = "wf_bins_per_pixel";
    private static final String KEY_WF_START_HZ = "wf_start_hz";
    private static final String KEY_WF_N_AVG = "wf_n_avg";
    private static final String KEY_WF_CLEAR_ON_BAND_CHANGE = "wf_clear_on_band_change";
    private static final String KEY_WF_PALETTE_NAME = "wf_palette_name";
    private static final String KEY_WF_USER_PALETTE = "wf_user_palette"; // "r,g,b" per line, one per control point
    static final String WF_PALETTE_USER_DEFINED = "User defined";

    /** {@link #rigProtocol}'s persisted values: matches no rig configured / {@code RigManager.ProtocolType} ordinals. */
    static final int RIG_PROTOCOL_NONE = -1;
    static final int RIG_PROTOCOL_YAESU_FT817 = 0;
    static final int RIG_PROTOCOL_KENWOOD = 1;
    /** Real Hamlib, for whichever specific rig model {@link #hamlibModelId} names -- not a fixed choice, see RigManager.listHamlibRigs(). */
    static final int RIG_PROTOCOL_HAMLIB = 2;
    static final int DEFAULT_RIG_BAUD_RATE = 38400;
    static final int DEFAULT_RIG_POLL_INTERVAL_SECONDS = 8;

    /** {@link #rigHandshake}'s persisted values -- matches {@code UsbSerialPort.FlowControl}'s relevant subset. */
    static final int RIG_HANDSHAKE_NONE = 0;
    static final int RIG_HANDSHAKE_XONXOFF = 1;
    static final int RIG_HANDSHAKE_HARDWARE = 2;

    /** {@link #rigForceDtr}/{@link #rigForceRts}'s persisted values: leave the line alone, or force it permanently high/low. */
    static final int RIG_FORCE_LINE_DEFAULT = 0;
    static final int RIG_FORCE_LINE_HIGH = 1;
    static final int RIG_FORCE_LINE_LOW = 2;

    /** {@link #rigPttMethod}'s persisted values -- matches {@code RigManager.PttMethod} ordinals. Default CAT, preserving every existing connection's prior (and only) behavior. */
    static final int RIG_PTT_METHOD_VOX = 0;
    static final int RIG_PTT_METHOD_CAT = 1;
    static final int RIG_PTT_METHOD_DTR = 2;
    static final int RIG_PTT_METHOD_RTS = 3;

    /** {@link #rigModeSetting}'s persisted values. NONE (default) means never send a mode-set CAT
     * command at all -- whatever mode the rig is already in is left alone, same as before this
     * setting existed. */
    static final int RIG_MODE_SETTING_NONE = 0;
    static final int RIG_MODE_SETTING_USB = 1;
    static final int RIG_MODE_SETTING_DATA_PKT = 2;

    /** {@link #rigSplitOperation}'s persisted values. Placeholder for future XIT/Doppler-correction
     * work -- this port has neither yet, so Rig/Fake It currently have no observable effect (Tx
     * frequency always equals Rx frequency here, same as the real app's own ordinary-case behavior
     * when nothing is actually asking for a different Tx frequency). */
    static final int RIG_SPLIT_OPERATION_NONE = 0;
    static final int RIG_SPLIT_OPERATION_RIG = 1;
    static final int RIG_SPLIT_OPERATION_FAKE_IT = 2;

    private StationSettings() {}

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Raw access for {@link MultiSettings}'s generic per-configuration snapshot/restore -- every key this class persists lives in one flat store, so a full snapshot of it is exactly one configuration's settings. */
    static SharedPreferences rawPrefs(Context context) {
        return prefs(context);
    }

    /** Settings/Colors' per-row foreground/background color pickers ({@link HighlightCategories}) -- a plain opaque ARGB int, 0 meaning "no color/none". */
    static int color(Context context, String key, int defaultColor) {
        return prefs(context).getInt(key, defaultColor);
    }

    static void setColor(Context context, String key, int color) {
        prefs(context).edit().putInt(key, color).apply();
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

    /** Settings' Station Details: Configuration.ui's Operator Call Sign -- defaults to My Call, same as the real app's own Configuration::opCall() fallback. */
    static String opCall(Context context) {
        String stored = prefs(context).getString("op_call", "");
        return stored.isEmpty() ? myCall(context) : stored;
    }

    static void setOpCall(Context context, String call) {
        prefs(context).edit().putString("op_call", call.trim()).apply();
    }

    /** Settings' "Log reports in comments": Configuration.ui's report_in_comments, used by Log QSO to prefill Comments with "<mode>  Sent: <rst>  Rcvd: <rst>". */
    static boolean reportInComments(Context context) {
        return flag(context, "report_in_comments", false);
    }

    static void setReportInComments(Context context, boolean value) {
        setFlag(context, "report_in_comments", value);
    }

    /** Log QSO dialog's three "Retain" checkboxes + their retained values, same shape as the real app's LogQSO::loadSettings/storeSettings. */
    static boolean logQsoRetainTxPower(Context context) {
        return flag(context, "log_qso_retain_tx_power", false);
    }
    static void setLogQsoRetainTxPower(Context context, boolean value) {
        setFlag(context, "log_qso_retain_tx_power", value);
    }
    static String logQsoTxPower(Context context) {
        return prefs(context).getString("log_qso_tx_power", "");
    }
    static void setLogQsoTxPower(Context context, String value) {
        prefs(context).edit().putString("log_qso_tx_power", value).apply();
    }

    static boolean logQsoRetainComments(Context context) {
        return flag(context, "log_qso_retain_comments", false);
    }
    static void setLogQsoRetainComments(Context context, boolean value) {
        setFlag(context, "log_qso_retain_comments", value);
    }
    static String logQsoComments(Context context) {
        return prefs(context).getString("log_qso_comments", "");
    }
    static void setLogQsoComments(Context context, String value) {
        prefs(context).edit().putString("log_qso_comments", value).apply();
    }

    static boolean logQsoRetainPropMode(Context context) {
        return flag(context, "log_qso_retain_prop_mode", false);
    }
    static void setLogQsoRetainPropMode(Context context, boolean value) {
        setFlag(context, "log_qso_retain_prop_mode", value);
    }
    static String logQsoPropMode(Context context) {
        return prefs(context).getString("log_qso_prop_mode", "");
    }
    static void setLogQsoPropMode(Context context, String value) {
        prefs(context).edit().putString("log_qso_prop_mode", value).apply();
    }

    static int preferredAudioDeviceId(Context context) {
        return prefs(context).getInt(KEY_AUDIO_DEVICE_ID, NO_DEVICE_ID);
    }

    static void setPreferredAudioDeviceId(Context context, int deviceId) {
        prefs(context).edit().putInt(KEY_AUDIO_DEVICE_ID, deviceId).apply();
    }

    /** Which device {@link TxEngine}'s synthesized audio plays out of -- e.g. a USB
     * interface wired into the radio's mic input, not the phone's own speaker. */
    static int preferredAudioOutputDeviceId(Context context) {
        return prefs(context).getInt(KEY_AUDIO_OUTPUT_DEVICE_ID, NO_DEVICE_ID);
    }

    static void setPreferredAudioOutputDeviceId(Context context, int deviceId) {
        prefs(context).edit().putInt(KEY_AUDIO_OUTPUT_DEVICE_ID, deviceId).apply();
    }

    /** {@link #audioOutputChannel}'s persisted values -- matches the real app's own
     * {@code AudioDevice::Channel} enum order (Mono, Left, Right, Both; see Audio/AudioDevice.hpp's
     * own "these are mapped to combobox index so don't change" comment). Which physical channel(s)
     * {@link TxEngine}'s synthesized Tx tone actually comes out of -- distinct from the decode
     * engine's own input-side mono requirement (not configurable, a real constraint, not an
     * oversight). Matters on interfaces/cables that only wire one channel to the radio's actual
     * audio input. */
    static final int AUDIO_OUTPUT_CHANNEL_MONO = 0;
    static final int AUDIO_OUTPUT_CHANNEL_LEFT = 1;
    static final int AUDIO_OUTPUT_CHANNEL_RIGHT = 2;
    static final int AUDIO_OUTPUT_CHANNEL_BOTH = 3;

    static int audioOutputChannel(Context context) {
        return prefs(context).getInt(KEY_AUDIO_OUTPUT_CHANNEL, AUDIO_OUTPUT_CHANNEL_MONO);
    }

    static void setAudioOutputChannel(Context context, int channel) {
        prefs(context).edit().putInt(KEY_AUDIO_OUTPUT_CHANNEL, channel).apply();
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

    /** Real app's decoded_text_font_push_button's family/style, applied to Band Activity/Rx Frequency. */
    static String decodedTextFontFamily(Context context) {
        return prefs(context).getString(KEY_DECODED_TEXT_FONT_FAMILY, "monospace");
    }

    static void setDecodedTextFontFamily(Context context, String family) {
        prefs(context).edit().putString(KEY_DECODED_TEXT_FONT_FAMILY, family).apply();
    }

    static boolean decodedTextBold(Context context) {
        return prefs(context).getBoolean(KEY_DECODED_TEXT_BOLD, false);
    }

    static void setDecodedTextBold(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_DECODED_TEXT_BOLD, value).apply();
    }

    static boolean decodedTextItalic(Context context) {
        return prefs(context).getBoolean(KEY_DECODED_TEXT_ITALIC, false);
    }

    static void setDecodedTextItalic(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_DECODED_TEXT_ITALIC, value).apply();
    }

    /** Real app's QFontDialog "Effects" group (Strikeout/Underline), genuinely honored by Qt's own
     * text layout for any widget using that QFont -- applied here via TextView paint flags. */
    static boolean decodedTextStrikeout(Context context) {
        return prefs(context).getBoolean(KEY_DECODED_TEXT_STRIKEOUT, false);
    }

    static void setDecodedTextStrikeout(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_DECODED_TEXT_STRIKEOUT, value).apply();
    }

    static boolean decodedTextUnderline(Context context) {
        return prefs(context).getBoolean(KEY_DECODED_TEXT_UNDERLINE, false);
    }

    static void setDecodedTextUnderline(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_DECODED_TEXT_UNDERLINE, value).apply();
    }

    /** Real app's font_push_button ("the application"'s font). Size is the one part Android can
     * change app-wide at runtime without risking this port's own compact widget sizing -- overall
     * sp text scale, applied via {@link #withAppFontScale}. Range matches the dialog's SeekBar
     * (80-150%); default 100 (no change). Family/style/effects are applied by walking every
     * Activity's view tree (see MainActivity/SettingsActivity's applyAppFont()). */
    static int appFontScalePercent(Context context) {
        return prefs(context).getInt(KEY_APP_FONT_SCALE_PERCENT, 100);
    }

    static void setAppFontScalePercent(Context context, int percent) {
        prefs(context).edit().putInt(KEY_APP_FONT_SCALE_PERCENT, percent).apply();
    }

    static String appFontFamily(Context context) {
        return prefs(context).getString(KEY_APP_FONT_FAMILY, "sans-serif");
    }

    static void setAppFontFamily(Context context, String family) {
        prefs(context).edit().putString(KEY_APP_FONT_FAMILY, family).apply();
    }

    static boolean appFontBold(Context context) {
        return prefs(context).getBoolean(KEY_APP_FONT_BOLD, false);
    }

    static void setAppFontBold(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_APP_FONT_BOLD, value).apply();
    }

    static boolean appFontItalic(Context context) {
        return prefs(context).getBoolean(KEY_APP_FONT_ITALIC, false);
    }

    static void setAppFontItalic(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_APP_FONT_ITALIC, value).apply();
    }

    static boolean appFontStrikeout(Context context) {
        return prefs(context).getBoolean(KEY_APP_FONT_STRIKEOUT, false);
    }

    static void setAppFontStrikeout(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_APP_FONT_STRIKEOUT, value).apply();
    }

    static boolean appFontUnderline(Context context) {
        return prefs(context).getBoolean(KEY_APP_FONT_UNDERLINE, false);
    }

    static void setAppFontUnderline(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_APP_FONT_UNDERLINE, value).apply();
    }

    /** Wraps a base {@link Context} with {@link #appFontScalePercent}'s fontScale override --
     * call from every Activity's {@code attachBaseContext} so "Font..." applies app-wide. */
    static Context withAppFontScale(Context base) {
        Configuration override = new Configuration();
        override.fontScale = appFontScalePercent(base) / 100f;
        return base.createConfigurationContext(override);
    }

    /** Real app's set_application_font(): Qt applies the chosen QFont to literally every widget
     * (QCheckBox/QPushButton/QRadioButton all draw their own label text with the app font, same as
     * a plain QLabel). Android has no single hook for that, so this walks the given root's view
     * tree and applies family/style/Effects to every TextView-derived view (CheckBox/Button/
     * RadioButton all extend TextView) -- genuinely app-wide, not just a size scale. Size itself is
     * handled separately by {@link #withAppFontScale} at the Context level (attachBaseContext),
     * since that needs to apply before layout inflation, not after. {@code exclude} lets a caller
     * skip views with their own separate font setting (Band Activity/Rx Frequency's Decoded Text
     * Font). */
    static void applyAppFont(Context context, View root, View... exclude) {
        for (View skip : exclude) {
            if (root == skip) {
                return;
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyAppFont(context, group.getChildAt(i), exclude);
            }
        } else if (root instanceof TextView) {
            TextView textView = (TextView) root;
            int style = (appFontBold(context) ? Typeface.BOLD : Typeface.NORMAL)
                    | (appFontItalic(context) ? Typeface.ITALIC : Typeface.NORMAL);
            textView.setTypeface(Typeface.create(appFontFamily(context), style), style);
            int paintFlags = textView.getPaintFlags()
                    & ~(Paint.STRIKE_THRU_TEXT_FLAG | Paint.UNDERLINE_TEXT_FLAG);
            if (appFontStrikeout(context)) {
                paintFlags |= Paint.STRIKE_THRU_TEXT_FLAG;
            }
            if (appFontUnderline(context)) {
                paintFlags |= Paint.UNDERLINE_TEXT_FLAG;
            }
            textView.setPaintFlags(paintFlags);
        }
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

    private static boolean flag(Context context, String key, boolean defaultValue) {
        return prefs(context).getBoolean(key, defaultValue);
    }

    private static void setFlag(Context context, String key, boolean value) {
        prefs(context).edit().putBoolean(key, value).apply();
    }

    /** Astro window's cbDopplerTracking + Doppler-method radio group (0=None/1=Full Track/2=Const Freq on Moon/3=Own Echo/4=On DX Echo/5=Call DX), same ids as the real app's m_DopplerMethod. */
    static boolean dopplerTracking(Context context) {
        return flag(context, "doppler_tracking", false);
    }
    static void setDopplerTracking(Context context, boolean value) {
        setFlag(context, "doppler_tracking", value);
    }
    static int dopplerMethod(Context context) {
        return prefs(context).getInt("doppler_method", 0);
    }
    static void setDopplerMethod(Context context, int method) {
        prefs(context).edit().putInt("doppler_method", method).apply();
    }

    /** Astro window's Echo Mode group: sbRIT (Hz) + cbDither -- real app only enables sbRIT in Echo mode, which this port doesn't implement yet (Phase 8), so both persist but are inert here. */
    static int astroRitHz(Context context) {
        return prefs(context).getInt("astro_rit_hz", 0);
    }
    static void setAstroRitHz(Context context, int hz) {
        prefs(context).edit().putInt("astro_rit_hz", hz).apply();
    }
    static boolean astroDither(Context context) {
        return flag(context, "astro_dither", false);
    }
    static void setAstroDither(Context context, boolean value) {
        setFlag(context, "astro_dither", value);
    }

    /**
     * Generic persisted state for {@link MenuBarController}'s real-mainwindow.ui menu actions
     * (menuDecode/menuSave/menuTools/menuView etc.) -- most of these ~120 actions have no
     * operational effect on the decode/Tx engine yet (same "shape present, some wired, some not"
     * pattern already used throughout this app's checkboxes), but their checked state is real and
     * persists, matching the real app's own menu checkmarks exactly rather than always resetting.
     */
    static boolean menuFlag(Context context, String key, boolean defaultValue) {
        return flag(context, "menu_" + key, defaultValue);
    }

    static void setMenuFlag(Context context, String key, boolean value) {
        setFlag(context, "menu_" + key, value);
    }

    /** Same shape as {@link #menuFlag}/{@link #menuChoice}, for the WSPR_controls_widget page (WSPR/FST4W modes) -- persisted but not yet applied, since neither mode has real decode/Tx engine backing in this port yet (see MainActivity#ENGINE_BACKED_MODES). */
    static boolean wsprFlag(Context context, String key, boolean defaultValue) {
        return flag(context, "wspr_" + key, defaultValue);
    }
    static void setWsprFlag(Context context, String key, boolean value) {
        setFlag(context, "wspr_" + key, value);
    }
    static int wsprInt(Context context, String key, int defaultValue) {
        return prefs(context).getInt("wspr_" + key, defaultValue);
    }
    static void setWsprInt(Context context, String key, int value) {
        prefs(context).edit().putInt("wspr_" + key, value).apply();
    }
    static String wsprChoice(Context context, String key, String defaultValue) {
        return prefs(context).getString("wspr_" + key, defaultValue);
    }
    static void setWsprChoice(Context context, String key, String value) {
        prefs(context).edit().putString("wspr_" + key, value).apply();
    }

    /** Same shape as {@link #menuFlag}, for the Alerts tab's 12 New/New-on-band "_alert" checkboxes (groupBox_4/groupBox_5) -- a separate set from the Filtering tab's own same-named criteria, since Alerts flags a match instead of hiding it. */
    static boolean alertFlag(Context context, String key, boolean defaultValue) {
        return flag(context, "alert_" + key, defaultValue);
    }

    static void setAlertFlag(Context context, String key, boolean value) {
        setFlag(context, "alert_" + key, value);
    }

    /** Same as {@link #menuFlag}, for a mutually-exclusive radio group (e.g. Decode > Fast/Normal/Deep) stored as one string. */
    static String menuChoice(Context context, String key, String defaultValue) {
        return prefs(context).getString("menu_" + key, defaultValue);
    }

    static void setMenuChoice(Context context, String key, String value) {
        prefs(context).edit().putString("menu_" + key, value).apply();
    }

    /** Main screen's Filtering tab -- "New"/"New on band" columns (real app: filter_callB4 etc.,
     * all default false) and "Continents" (filter_c_EU etc., all default true) and "LOTW Only"
     * (filter_LOTW, default false; see MainActivity's own note -- this port has no real LOTW user
     * list yet, so this setting is persisted but not actually applied). */
    static boolean filterNewCall(Context context) { return flag(context, "filter_new_call", false); }
    static void setFilterNewCall(Context context, boolean v) { setFlag(context, "filter_new_call", v); }
    static boolean filterNewCallOnBand(Context context) { return flag(context, "filter_new_call_band", false); }
    static void setFilterNewCallOnBand(Context context, boolean v) { setFlag(context, "filter_new_call_band", v); }

    static boolean filterNewCountry(Context context) { return flag(context, "filter_new_country", false); }
    static void setFilterNewCountry(Context context, boolean v) { setFlag(context, "filter_new_country", v); }
    static boolean filterNewCountryOnBand(Context context) { return flag(context, "filter_new_country_band", false); }
    static void setFilterNewCountryOnBand(Context context, boolean v) { setFlag(context, "filter_new_country_band", v); }

    static boolean filterNewGrid(Context context) { return flag(context, "filter_new_grid", false); }
    static void setFilterNewGrid(Context context, boolean v) { setFlag(context, "filter_new_grid", v); }
    static boolean filterNewGridOnBand(Context context) { return flag(context, "filter_new_grid_band", false); }
    static void setFilterNewGridOnBand(Context context, boolean v) { setFlag(context, "filter_new_grid_band", v); }

    static boolean filterNewContinent(Context context) { return flag(context, "filter_new_continent", false); }
    static void setFilterNewContinent(Context context, boolean v) { setFlag(context, "filter_new_continent", v); }
    static boolean filterNewContinentOnBand(Context context) { return flag(context, "filter_new_continent_band", false); }
    static void setFilterNewContinentOnBand(Context context, boolean v) { setFlag(context, "filter_new_continent_band", v); }

    static boolean filterNewCqZone(Context context) { return flag(context, "filter_new_cqzone", false); }
    static void setFilterNewCqZone(Context context, boolean v) { setFlag(context, "filter_new_cqzone", v); }
    static boolean filterNewCqZoneOnBand(Context context) { return flag(context, "filter_new_cqzone_band", false); }
    static void setFilterNewCqZoneOnBand(Context context, boolean v) { setFlag(context, "filter_new_cqzone_band", v); }

    static boolean filterNewItuZone(Context context) { return flag(context, "filter_new_ituzone", false); }
    static void setFilterNewItuZone(Context context, boolean v) { setFlag(context, "filter_new_ituzone", v); }
    static boolean filterNewItuZoneOnBand(Context context) { return flag(context, "filter_new_ituzone_band", false); }
    static void setFilterNewItuZoneOnBand(Context context, boolean v) { setFlag(context, "filter_new_ituzone_band", v); }

    static boolean filterContinentEu(Context context) { return flag(context, "filter_c_eu", true); }
    static void setFilterContinentEu(Context context, boolean v) { setFlag(context, "filter_c_eu", v); }
    static boolean filterContinentAf(Context context) { return flag(context, "filter_c_af", true); }
    static void setFilterContinentAf(Context context, boolean v) { setFlag(context, "filter_c_af", v); }
    static boolean filterContinentAs(Context context) { return flag(context, "filter_c_as", true); }
    static void setFilterContinentAs(Context context, boolean v) { setFlag(context, "filter_c_as", v); }
    static boolean filterContinentOc(Context context) { return flag(context, "filter_c_oc", true); }
    static void setFilterContinentOc(Context context, boolean v) { setFlag(context, "filter_c_oc", v); }
    static boolean filterContinentNa(Context context) { return flag(context, "filter_c_na", true); }
    static void setFilterContinentNa(Context context, boolean v) { setFlag(context, "filter_c_na", v); }
    static boolean filterContinentSa(Context context) { return flag(context, "filter_c_sa", true); }
    static void setFilterContinentSa(Context context, boolean v) { setFlag(context, "filter_c_sa", v); }
    static boolean filterContinentAn(Context context) { return flag(context, "filter_c_an", true); }
    static void setFilterContinentAn(Context context, boolean v) { setFlag(context, "filter_c_an", v); }

    static boolean filterLotwOnly(Context context) { return flag(context, "filter_lotw_only", false); }
    static void setFilterLotwOnly(Context context, boolean v) { setFlag(context, "filter_lotw_only", v); }

    /**
     * Settings/Colors' highlighting checkboxes beyond the three pre-existing ones
     * (highlightNewCall/highlightNewGrid/highlightWorkedB4 above, kept as this port originally
     * shipped them). Defaults here match the real app's own DecodeHighlightingModel::defaults_
     * table exactly (models/DecodeHighlightingModel.cpp): Continent/ContinentBand/CQZone/
     * CQZoneBand/DXCC/DXCCBand/Tx default enabled; ITUZone/ITUZoneBand/GridBand/CallBand/LoTW
     * default disabled.
     */
    static boolean highlightContinent(Context context) { return flag(context, "highlight_continent", true); }
    static void setHighlightContinent(Context context, boolean v) { setFlag(context, "highlight_continent", v); }
    static boolean highlightContinentOnBand(Context context) { return flag(context, "highlight_continent_band", true); }
    static void setHighlightContinentOnBand(Context context, boolean v) { setFlag(context, "highlight_continent_band", v); }

    static boolean highlightCqZone(Context context) { return flag(context, "highlight_cqzone", true); }
    static void setHighlightCqZone(Context context, boolean v) { setFlag(context, "highlight_cqzone", v); }
    static boolean highlightCqZoneOnBand(Context context) { return flag(context, "highlight_cqzone_band", true); }
    static void setHighlightCqZoneOnBand(Context context, boolean v) { setFlag(context, "highlight_cqzone_band", v); }

    static boolean highlightItuZone(Context context) { return flag(context, "highlight_ituzone", false); }
    static void setHighlightItuZone(Context context, boolean v) { setFlag(context, "highlight_ituzone", v); }
    static boolean highlightItuZoneOnBand(Context context) { return flag(context, "highlight_ituzone_band", false); }
    static void setHighlightItuZoneOnBand(Context context, boolean v) { setFlag(context, "highlight_ituzone_band", v); }

    static boolean highlightDxcc(Context context) { return flag(context, "highlight_dxcc", true); }
    static void setHighlightDxcc(Context context, boolean v) { setFlag(context, "highlight_dxcc", v); }
    static boolean highlightDxccOnBand(Context context) { return flag(context, "highlight_dxcc_band", true); }
    static void setHighlightDxccOnBand(Context context, boolean v) { setFlag(context, "highlight_dxcc_band", v); }

    static boolean highlightNewGridOnBand(Context context) { return flag(context, "highlight_new_grid_band", false); }
    static void setHighlightNewGridOnBand(Context context, boolean v) { setFlag(context, "highlight_new_grid_band", v); }

    static boolean highlightNewCallOnBand(Context context) { return flag(context, "highlight_new_call_band", false); }
    static void setHighlightNewCallOnBand(Context context, boolean v) { setFlag(context, "highlight_new_call_band", v); }

    static boolean highlightLotw(Context context) { return flag(context, "highlight_lotw", false); }
    static void setHighlightLotw(Context context, boolean v) { setFlag(context, "highlight_lotw", v); }

    static boolean highlightTransmitted(Context context) { return flag(context, "highlight_tx", true); }
    static void setHighlightTransmitted(Context context, boolean v) { setFlag(context, "highlight_tx", v); }

    /** Real app default: false (Configuration::highlight_by_mode_, "HighlightByMode" setting). */
    static boolean highlightByMode(Context context) { return flag(context, "highlight_by_mode", false); }
    static void setHighlightByMode(Context context, boolean v) { setFlag(context, "highlight_by_mode", v); }

    /** Real app default: false (Configuration::highlight_only_fields_, "OnlyFields" setting). */
    static boolean onlyGridFieldsSought(Context context) { return flag(context, "only_grid_fields_sought", false); }
    static void setOnlyGridFieldsSought(Context context, boolean v) { setFlag(context, "only_grid_fields_sought", v); }

    /** Real app default: false (Configuration::include_WAE_entities_, "IncludeWAEEntities" setting). */
    static boolean includeWaeEntities(Context context) { return flag(context, "include_wae_entities", false); }
    static void setIncludeWaeEntities(Context context, boolean v) { setFlag(context, "include_wae_entities", v); }

    /**
     * Settings/Colors' Logbook of the World section (real app: Configuration's
     * lotw_users_url_/lotw_users_age_days_). Default uses https (ARRL serves the identical file
     * over TLS) rather than the real app's plain http URL: Android blocks cleartext HTTP by
     * default since API 28, and this port's targetSdk is well past that.
     */
    static String lotwCsvUrl(Context context) {
        return prefs(context).getString("lotw_csv_url", "https://lotw.arrl.org/lotw-user-activity.csv");
    }

    static void setLotwCsvUrl(Context context, String url) {
        prefs(context).edit().putString("lotw_csv_url", url).apply();
    }

    static int lotwAgeConstraintDays(Context context) {
        return prefs(context).getInt("lotw_age_days", 365);
    }

    static void setLotwAgeConstraintDays(Context context, int days) {
        prefs(context).edit().putInt("lotw_age_days", days).apply();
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

    /** Controls panel default matches cbControls' own "checked" default in widegraph.ui. */
    static boolean waterfallControlsVisible(Context context) {
        return prefs(context).getBoolean(KEY_WF_CONTROLS_VISIBLE, true);
    }

    static void setWaterfallControlsVisible(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_WF_CONTROLS_VISIBLE, value).apply();
    }

    /** cbBars: "Display Rx/Tx bars" -- real app default unchecked. */
    static boolean waterfallBars(Context context) {
        return prefs(context).getBoolean(KEY_WF_BARS, false);
    }

    static void setWaterfallBars(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_WF_BARS, value).apply();
    }

    /** cbFlatten, mutually exclusive with {@link #waterfallRefSpec}. */
    static boolean waterfallFlatten(Context context) {
        return prefs(context).getBoolean(KEY_WF_FLATTEN, false);
    }

    static void setWaterfallFlatten(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_WF_FLATTEN, value).apply();
    }

    /** cbRef, mutually exclusive with {@link #waterfallFlatten}. */
    static boolean waterfallRefSpec(Context context) {
        return prefs(context).getBoolean(KEY_WF_REF_SPEC, false);
    }

    static void setWaterfallRefSpec(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_WF_REF_SPEC, value).apply();
    }

    /** spec2dComboBox index: 0=Current, 1=Cumulative, 2=Linear Avg, 3=Reference -- see SpectrumCurveView.Source. */
    static int waterfallSpecSource(Context context) {
        return prefs(context).getInt(KEY_WF_SPEC_SOURCE, 0);
    }

    static void setWaterfallSpecSource(Context context, int source) {
        prefs(context).edit().putInt(KEY_WF_SPEC_SOURCE, source).apply();
    }

    /** smoSpinBox: 1-7, real app default 1 (no smoothing). */
    static int waterfallSmooth(Context context) {
        return prefs(context).getInt(KEY_WF_SMOOTH, 1);
    }

    static void setWaterfallSmooth(Context context, int smooth) {
        prefs(context).edit().putInt(KEY_WF_SMOOTH, smooth).apply();
    }

    /** sbPercent2dPlot: 5-100, real app default 30. */
    static int waterfallSpecPercent(Context context) {
        return prefs(context).getInt(KEY_WF_SPEC_PERCENT, 30);
    }

    static void setWaterfallSpecPercent(Context context, int percent) {
        prefs(context).edit().putInt(KEY_WF_SPEC_PERCENT, percent).apply();
    }

    /** bppSpinBox: 1-1000, real app default 2. */
    static int waterfallBinsPerPixel(Context context) {
        return prefs(context).getInt(KEY_WF_BINS_PER_PIXEL, 2);
    }

    static void setWaterfallBinsPerPixel(Context context, int binsPerPixel) {
        prefs(context).edit().putInt(KEY_WF_BINS_PER_PIXEL, binsPerPixel).apply();
    }

    /** fStartSpinBox Hz, real app default 0. */
    static int waterfallStartHz(Context context) {
        return prefs(context).getInt(KEY_WF_START_HZ, 0);
    }

    static void setWaterfallStartHz(Context context, int startHz) {
        prefs(context).edit().putInt(KEY_WF_START_HZ, startHz).apply();
    }

    /** waterfallAvgSpinBox: 1-500, real app default 1 (no averaging). */
    static int waterfallNAvg(Context context) {
        return prefs(context).getInt(KEY_WF_N_AVG, 1);
    }

    static void setWaterfallNAvg(Context context, int nAvg) {
        prefs(context).edit().putInt(KEY_WF_N_AVG, nAvg).apply();
    }

    /** cbClear: "Clear wide graph on band change" -- real app default unchecked. */
    static boolean waterfallClearOnBandChange(Context context) {
        return prefs(context).getBoolean(KEY_WF_CLEAR_ON_BAND_CHANGE, false);
    }

    static void setWaterfallClearOnBandChange(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_WF_CLEAR_ON_BAND_CHANGE, value).apply();
    }

    /** paletteComboBox selection: a bundled palette's asset file name (no ".pal"), or {@link #WF_PALETTE_USER_DEFINED}. */
    static String waterfallPaletteName(Context context) {
        return prefs(context).getString(KEY_WF_PALETTE_NAME, "Default");
    }

    static void setWaterfallPaletteName(Context context, String name) {
        prefs(context).edit().putString(KEY_WF_PALETTE_NAME, name).apply();
    }

    /** Adjust...'s saved control points, one "r,g,b" per line. */
    static List<String> waterfallUserPalette(Context context) {
        return splitLines(prefs(context).getString(KEY_WF_USER_PALETTE, ""));
    }

    static void setWaterfallUserPalette(Context context, List<String> rgbLines) {
        prefs(context).edit().putString(KEY_WF_USER_PALETTE, joinLines(rgbLines)).apply();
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
                .putBoolean("highlight_continent", true)
                .putBoolean("highlight_continent_band", true)
                .putBoolean("highlight_cqzone", true)
                .putBoolean("highlight_cqzone_band", true)
                .putBoolean("highlight_ituzone", false)
                .putBoolean("highlight_ituzone_band", false)
                .putBoolean("highlight_dxcc", true)
                .putBoolean("highlight_dxcc_band", true)
                .putBoolean("highlight_new_grid_band", false)
                .putBoolean("highlight_new_call_band", false)
                .putBoolean("highlight_lotw", false)
                .putBoolean("highlight_tx", true)
                .putBoolean("highlight_by_mode", false)
                .putBoolean("only_grid_fields_sought", false)
                .putBoolean("include_wae_entities", false)
                .apply();
        SharedPreferences.Editor editor = prefs(context).edit();
        for (HighlightCategories.Category category : HighlightCategories.ALL) {
            editor.remove("highlight_" + category.key + "_bg");
            editor.remove("highlight_" + category.key + "_fg");
        }
        editor.apply();
    }

    /** {@code RIG_PROTOCOL_NONE}/{@code RIG_PROTOCOL_YAESU_FT817}/{@code RIG_PROTOCOL_KENWOOD}. */
    static int rigProtocol(Context context) {
        return prefs(context).getInt(KEY_RIG_PROTOCOL, RIG_PROTOCOL_NONE);
    }

    static void setRigProtocol(Context context, int protocol) {
        prefs(context).edit().putInt(KEY_RIG_PROTOCOL, protocol).apply();
    }

    /** Null means no rig configured yet (RIG_PROTOCOL_NONE), or Hamlib picked with no specific
     * rig model chosen from the Rig list -- same validity check SettingsActivity's own Connect
     * button makes, shared here so MainActivity's auto-reconnect (see {@link #lastUsbVendorId})
     * doesn't have to duplicate it. */
    static RigManager.ProtocolType rigProtocolType(Context context) {
        int stored = rigProtocol(context);
        if (stored == RIG_PROTOCOL_NONE) {
            return null;
        }
        if (stored == RIG_PROTOCOL_HAMLIB) {
            return hamlibModelId(context) < 0 ? null : RigManager.ProtocolType.HAMLIB;
        }
        return stored == RIG_PROTOCOL_YAESU_FT817 ? RigManager.ProtocolType.YAESU_FT817 : RigManager.ProtocolType.KENWOOD;
    }

    static RigManager.SerialConfig serialConfig(Context context) {
        return new RigManager.SerialConfig(
                rigBaudRate(context),
                rigDataBits(context),
                rigStopBits(context),
                handshakeFor(rigHandshake(context)),
                forceLineFor(rigForceDtr(context)),
                forceLineFor(rigForceRts(context)),
                pttMethodFor(rigPttMethod(context)));
    }

    private static RigManager.Handshake handshakeFor(int stored) {
        if (stored == RIG_HANDSHAKE_XONXOFF) {
            return RigManager.Handshake.XONXOFF;
        } else if (stored == RIG_HANDSHAKE_HARDWARE) {
            return RigManager.Handshake.HARDWARE;
        }
        return RigManager.Handshake.NONE;
    }

    private static RigManager.ForceLine forceLineFor(int stored) {
        if (stored == RIG_FORCE_LINE_HIGH) {
            return RigManager.ForceLine.HIGH;
        } else if (stored == RIG_FORCE_LINE_LOW) {
            return RigManager.ForceLine.LOW;
        }
        return RigManager.ForceLine.DEFAULT;
    }

    private static RigManager.PttMethod pttMethodFor(int stored) {
        if (stored == RIG_PTT_METHOD_VOX) {
            return RigManager.PttMethod.VOX;
        } else if (stored == RIG_PTT_METHOD_DTR) {
            return RigManager.PttMethod.DTR;
        } else if (stored == RIG_PTT_METHOD_RTS) {
            return RigManager.PttMethod.RTS;
        }
        return RigManager.PttMethod.CAT;
    }

    /** The USB device last successfully connected to (vendor/product ID only -- a device ID isn't
     * stable across replug/reboot) -- MainActivity's auto-reconnect prefers this exact device over
     * guessing when more than one USB serial device happens to be present. -1 means none yet. */
    static int lastUsbVendorId(Context context) {
        return prefs(context).getInt(KEY_LAST_USB_VENDOR_ID, -1);
    }

    static int lastUsbProductId(Context context) {
        return prefs(context).getInt(KEY_LAST_USB_PRODUCT_ID, -1);
    }

    static void setLastUsbDevice(Context context, int vendorId, int productId) {
        prefs(context).edit()
                .putInt(KEY_LAST_USB_VENDOR_ID, vendorId)
                .putInt(KEY_LAST_USB_PRODUCT_ID, productId)
                .apply();
    }

    static int rigBaudRate(Context context) {
        return prefs(context).getInt(KEY_RIG_BAUD_RATE, DEFAULT_RIG_BAUD_RATE);
    }

    static void setRigBaudRate(Context context, int baudRate) {
        prefs(context).edit().putInt(KEY_RIG_BAUD_RATE, baudRate).apply();
    }

    /** 7 or 8. */
    static int rigDataBits(Context context) {
        return prefs(context).getInt(KEY_RIG_DATA_BITS, 8);
    }
    static void setRigDataBits(Context context, int dataBits) {
        prefs(context).edit().putInt(KEY_RIG_DATA_BITS, dataBits).apply();
    }

    /** 1 or 2. */
    static int rigStopBits(Context context) {
        return prefs(context).getInt(KEY_RIG_STOP_BITS, 1);
    }
    static void setRigStopBits(Context context, int stopBits) {
        prefs(context).edit().putInt(KEY_RIG_STOP_BITS, stopBits).apply();
    }

    /** One of {@code RIG_HANDSHAKE_*}. */
    static int rigHandshake(Context context) {
        return prefs(context).getInt(KEY_RIG_HANDSHAKE, RIG_HANDSHAKE_NONE);
    }
    static void setRigHandshake(Context context, int handshake) {
        prefs(context).edit().putInt(KEY_RIG_HANDSHAKE, handshake).apply();
    }

    /** One of {@code RIG_FORCE_LINE_*} -- a permanent idle-state override, independent of PTT method. */
    static int rigForceDtr(Context context) {
        return prefs(context).getInt(KEY_RIG_FORCE_DTR, RIG_FORCE_LINE_DEFAULT);
    }
    static void setRigForceDtr(Context context, int value) {
        prefs(context).edit().putInt(KEY_RIG_FORCE_DTR, value).apply();
    }

    /** @see #rigForceDtr */
    static int rigForceRts(Context context) {
        return prefs(context).getInt(KEY_RIG_FORCE_RTS, RIG_FORCE_LINE_DEFAULT);
    }
    static void setRigForceRts(Context context, int value) {
        prefs(context).edit().putInt(KEY_RIG_FORCE_RTS, value).apply();
    }

    /** One of {@code RIG_PTT_METHOD_*}. */
    static int rigPttMethod(Context context) {
        return prefs(context).getInt(KEY_RIG_PTT_METHOD, RIG_PTT_METHOD_CAT);
    }
    static void setRigPttMethod(Context context, int method) {
        prefs(context).edit().putInt(KEY_RIG_PTT_METHOD, method).apply();
    }

    /** One of {@code RIG_MODE_SETTING_*}. */
    static int rigModeSetting(Context context) {
        return prefs(context).getInt(KEY_RIG_MODE_SETTING, RIG_MODE_SETTING_NONE);
    }
    static void setRigModeSetting(Context context, int mode) {
        prefs(context).edit().putInt(KEY_RIG_MODE_SETTING, mode).apply();
    }

    /** One of {@code RIG_SPLIT_OPERATION_*}. */
    static int rigSplitOperation(Context context) {
        return prefs(context).getInt(KEY_RIG_SPLIT_OPERATION, RIG_SPLIT_OPERATION_NONE);
    }
    static void setRigSplitOperation(Context context, int splitOperation) {
        prefs(context).edit().putInt(KEY_RIG_SPLIT_OPERATION, splitOperation).apply();
    }

    /** 0 = polling off. */
    static int rigPollIntervalSeconds(Context context) {
        return prefs(context).getInt(KEY_RIG_POLL_INTERVAL_SECONDS, DEFAULT_RIG_POLL_INTERVAL_SECONDS);
    }

    static void setRigPollIntervalSeconds(Context context, int seconds) {
        prefs(context).edit().putInt(KEY_RIG_POLL_INTERVAL_SECONDS, seconds).apply();
    }

    static String dxCall(Context context) {
        return prefs(context).getString(KEY_DX_CALL, "");
    }

    static void setDxCall(Context context, String call) {
        prefs(context).edit().putString(KEY_DX_CALL, call.trim().toUpperCase(java.util.Locale.US)).apply();
    }

    /** Real app's dxGridEntry: a separate, independently-settable field next to dxCallEntry (not derived from it). */
    static String dxGrid(Context context) {
        return prefs(context).getString("dx_grid", "");
    }

    static void setDxGrid(Context context, String grid) {
        prefs(context).edit().putString("dx_grid", grid.trim().toUpperCase(java.util.Locale.US)).apply();
    }

    /** Real app default: true (Configuration::TX_messages_, "Tx2QSO" setting) -- echoes sent Tx text into the Rx Frequency window. */
    static boolean txMessagesToRxWindow(Context context) {
        return prefs(context).getBoolean(KEY_TX_TO_RX_WINDOW, true);
    }

    static void setTxMessagesToRxWindow(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_TX_TO_RX_WINDOW, value).apply();
    }

    /** Real app default: false (Configuration::highlightDX_, "highlightDX" setting) -- highlights the current DX Call's own decodes in Band Activity. */
    static boolean highlightDx(Context context) {
        return prefs(context).getBoolean(KEY_HIGHLIGHT_DX, false);
    }

    static void setHighlightDx(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_HIGHLIGHT_DX, value).apply();
    }

    /** Real app's cbHighlightDXcall/cbHighlightDXgrid (Configuration.ui's display_group_box):
     * highlights occurrences of the current DX callsign/grid substring within each decoded
     * message's own text, a different feature from highlightDx above (which highlights the whole
     * decode line). Persisted stub: this port's Band Activity rendering has no per-substring
     * highlighting pass yet, only whole-line highlighting. */
    static boolean highlightDxCallInMessage(Context context) {
        return prefs(context).getBoolean(KEY_HIGHLIGHT_DX_CALL_IN_MESSAGE, false);
    }

    static void setHighlightDxCallInMessage(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_HIGHLIGHT_DX_CALL_IN_MESSAGE, value).apply();
    }

    static boolean highlightDxGridInMessage(Context context) {
        return prefs(context).getBoolean(KEY_HIGHLIGHT_DX_GRID_IN_MESSAGE, false);
    }

    static void setHighlightDxGridInMessage(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_HIGHLIGHT_DX_GRID_IN_MESSAGE, value).apply();
    }

    /** Real app default: false (Configuration::removeExtra_, "removeExtra" setting) -- strips the real app's kReRemoveExtra pattern ("a1".."a9", optionally preceded by "? ") from each decode's displayed message. */
    static boolean removeExtraChars(Context context) { return flag(context, "remove_extra_chars", false); }
    static void setRemoveExtraChars(Context context, boolean value) { setFlag(context, "remove_extra_chars", value); }

    /** Real app's cb_copyOnClickBA ("Band Activity click to clipboard"), default false -- this port's "click" is a long-press, since a plain tap is already tap-to-track. */
    static boolean copyOnClickBandActivity(Context context) { return flag(context, "copy_on_click_band_activity", false); }
    static void setCopyOnClickBandActivity(Context context, boolean value) { setFlag(context, "copy_on_click_band_activity", value); }

    /** Real app default: false (Configuration::monitor_last_used_, "MonitorLastUsed" setting). */
    static boolean monitorLastUsed(Context context) {
        return prefs(context).getBoolean(KEY_MONITOR_LAST_USED, false);
    }

    static void setMonitorLastUsed(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_MONITOR_LAST_USED, value).apply();
    }

    /** Remembered purely in-app (no CAT read required) each time Monitor is stopped. */
    static int lastMonitoredFrequencyHz(Context context) {
        return prefs(context).getInt(KEY_LAST_MONITORED_FREQUENCY_HZ, -1);
    }

    static void setLastMonitoredFrequencyHz(Context context, int hz) {
        prefs(context).edit().putInt(KEY_LAST_MONITORED_FREQUENCY_HZ, hz).apply();
    }

    /** The Band spinner's last selection (a {@link Band} enum name), empty string if none chosen yet this install. */
    static String lastBand(Context context) {
        return prefs(context).getString(KEY_LAST_BAND, "");
    }

    static void setLastBand(Context context, String bandName) {
        prefs(context).edit().putString(KEY_LAST_BAND, bandName).apply();
    }

    /** Which Hamlib rig (a {@code RIG_MODEL_*} id) the Radio tab's search picked, -1 if none chosen yet. */
    static int hamlibModelId(Context context) {
        return prefs(context).getInt(KEY_HAMLIB_MODEL_ID, -1);
    }

    static void setHamlibModelId(Context context, int modelId) {
        prefs(context).edit().putInt(KEY_HAMLIB_MODEL_ID, modelId).apply();
    }

    /** The main screen's RF Pwr slider's last position, 0-100% -- Hamlib-only (see {@link com.wsjtz.android.rig.RigProtocol#setPowerPercent}). */
    static int rfPowerPercent(Context context) {
        return prefs(context).getInt(KEY_RF_POWER_PERCENT, DEFAULT_RF_POWER_PERCENT);
    }

    static void setRfPowerPercent(Context context, int percent) {
        prefs(context).edit().putInt(KEY_RF_POWER_PERCENT, percent).apply();
    }

    /** Settings > Audio > "Remember power settings by band": Transmit -- real app default: unchecked. */
    static boolean rememberPowerTransmit(Context context) {
        return prefs(context).getBoolean(KEY_REMEMBER_POWER_TRANSMIT, false);
    }

    static void setRememberPowerTransmit(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_REMEMBER_POWER_TRANSMIT, value).apply();
    }

    /** Settings > Audio > "Remember power settings by band": Tune -- real app default: unchecked. */
    static boolean rememberPowerTune(Context context) {
        return prefs(context).getBoolean(KEY_REMEMBER_POWER_TUNE, false);
    }

    static void setRememberPowerTune(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_REMEMBER_POWER_TUNE, value).apply();
    }

    /** -1 if this band has no remembered Transmit power yet. */
    static int txPowerForBand(Context context, String bandName) {
        return prefs(context).getInt(KEY_TX_POWER_BY_BAND_PREFIX + bandName, -1);
    }

    static void setTxPowerForBand(Context context, String bandName, int percent) {
        prefs(context).edit().putInt(KEY_TX_POWER_BY_BAND_PREFIX + bandName, percent).apply();
    }

    /** -1 if this band has no remembered Tune power yet. */
    static int tunePowerForBand(Context context, String bandName) {
        return prefs(context).getInt(KEY_TUNE_POWER_BY_BAND_PREFIX + bandName, -1);
    }

    static void setTunePowerForBand(Context context, String bandName, int percent) {
        prefs(context).edit().putInt(KEY_TUNE_POWER_BY_BAND_PREFIX + bandName, percent).apply();
    }

    /** Main screen's "Auto CQ" checkbox -- mutually exclusive with {@link #autoCall}, same as the real app's cbAutoCQ/cbAutoCall. */
    static boolean autoCq(Context context) {
        return prefs(context).getBoolean(KEY_AUTO_CQ, false);
    }
    static void setAutoCq(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_AUTO_CQ, value).apply();
    }

    /** Main screen's "Auto Call" checkbox -- mutually exclusive with {@link #autoCq}. */
    static boolean autoCall(Context context) {
        return prefs(context).getBoolean(KEY_AUTO_CALL, false);
    }
    static void setAutoCall(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_AUTO_CALL, value).apply();
    }

    /** Main screen's "Hold Tx Freq" checkbox: keeps Tx/Rx frequency fixed when tapping a Band Activity decode. */
    static boolean holdTxFreq(Context context) {
        return prefs(context).getBoolean(KEY_HOLD_TX_FREQ, false);
    }
    static void setHoldTxFreq(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_HOLD_TX_FREQ, value).apply();
    }

    /** Real app: m_send_RR73, toggled by double-clicking txrb4/txb4 -- here, double-tapping the Tx5
     * radio button (this port's Tx5 carries the real app's combined Tx4 "RRR"/"RR73" message). */
    static boolean sendRr73(Context context) {
        return prefs(context).getBoolean(KEY_SEND_RR73, false);
    }
    static void setSendRr73(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_SEND_RR73, value).apply();
    }

    /** Main screen's "Tx even/1st" checkbox: constrains Tx to even-numbered (vs. odd) UTC slot indices. */
    static boolean txFirst(Context context) {
        return prefs(context).getBoolean(KEY_TX_FIRST, false);
    }
    static void setTxFirst(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_TX_FIRST, value).apply();
    }

    /** Real app default: false (Configuration::quick_call_, "QuickCall" setting) -- double-clicking a call also arms Tx. */
    static boolean quickCall(Context context) {
        return prefs(context).getBoolean(KEY_QUICK_CALL, false);
    }

    static void setQuickCall(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_QUICK_CALL, value).apply();
    }

    /** Real app's cb_autoCallNext ("Pounce"): auto-calls whatever's already in DX Call the instant it CQs or sends 73, distinct from the general "Auto Call" (cbAutoCall) toggle. Real default: unchecked. */
    static boolean pounce(Context context) {
        return prefs(context).getBoolean("pounce", false);
    }

    static void setPounce(Context context, boolean value) {
        prefs(context).edit().putBoolean("pounce", value).apply();
    }

    /** Real app default: false (Configuration::disable_TX_on_73_, "disable_TX_on_73" setting). */
    static boolean disableTxOn73(Context context) {
        return prefs(context).getBoolean(KEY_DISABLE_TX_ON_73, false);
    }

    static void setDisableTxOn73(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_DISABLE_TX_ON_73, value).apply();
    }

    /** Real app default: false (Configuration::force_call_1st_, "ForceCallFirst" setting). */
    static boolean forceCall1st(Context context) {
        return prefs(context).getBoolean(KEY_FORCE_CALL_1ST, false);
    }

    static void setForceCall1st(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_FORCE_CALL_1ST, value).apply();
    }

    /** Real app default: false (Configuration's "AltF1F6" setting) -- swaps F1-F6 from app shortcuts to Tx1-6 send keys. */
    static boolean alternateF1F6(Context context) {
        return prefs(context).getBoolean(KEY_ALTERNATE_F1F6, false);
    }

    static void setAlternateF1F6(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_ALTERNATE_F1F6, value).apply();
    }

    /**
     * Real app default: false ("CWID after 73" setting). Matches real
     * WSJT-Z's own behavior for this port's two modes: {@code
     * mainwindow.cpp} unconditionally forces {@code icw[0]=0} ("No CW ID
     * in FT4 or FT8 mode") regardless of this checkbox, since both
     * modes' Tx periods are far too short to carry a CW ID tail --
     * checking it is real (persists, matches the real UI exactly) but,
     * like the real app, has no audible effect in FT8/FT4.
     */
    static boolean cwIdAfter73(Context context) {
        return prefs(context).getBoolean(KEY_CW_ID_AFTER_73, false);
    }

    static void setCwIdAfter73(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_CW_ID_AFTER_73, value).apply();
    }

    /** Real app default: 0 (off). Same FT8/FT4-is-always-silent caveat as {@link #cwIdAfter73}. */
    static int cwIdIntervalMinutes(Context context) {
        return prefs(context).getInt(KEY_CW_ID_INTERVAL_MINUTES, 0);
    }

    static void setCwIdIntervalMinutes(Context context, int minutes) {
        prefs(context).edit().putInt(KEY_CW_ID_INTERVAL_MINUTES, minutes).apply();
    }

    /**
     * Real app default: false (Configuration::enable_VHF_features_,
     * "VHFUHF" setting). Persists and matches the real UI, but most of
     * the real effect (deepening decode search via {@code nexp_decode},
     * extra VHF-only mode choices) needs decode-engine internals
     * ({@code ndepth}) this project fixed by design in earlier phases --
     * see the Band Activity VHF-contest exchange format, the one real
     * per-decode-line effect this port can apply without touching that.
     */
    static boolean enableVhfFeatures(Context context) {
        return prefs(context).getBoolean(KEY_ENABLE_VHF_FEATURES, false);
    }

    static void setEnableVhfFeatures(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_ENABLE_VHF_FEATURES, value).apply();
    }

    /** Real app's use_dynamic_grid ("AutoGrid"): default false, same as Configuration.ui. */
    static boolean autoGrid(Context context) {
        return prefs(context).getBoolean(KEY_AUTO_GRID, false);
    }

    static void setAutoGrid(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_AUTO_GRID, value).apply();
    }

    /** Real app's region_combo_box: index into {"All", "1", "2", "3"}, default 0 ("All"). */
    static int iaruRegion(Context context) {
        return prefs(context).getInt(KEY_IARU_REGION, 0);
    }

    static void setIaruRegion(Context context, int index) {
        prefs(context).edit().putInt(KEY_IARU_REGION, index).apply();
    }

    /** Real app's type_2_msg_gen_combo_box: index into {"Full call in Tx1", "Full call in Tx3",
     * "Full call in Tx5 only"}, default 1 ("Full call in Tx3"), same as Configuration.ui's
     * currentIndex. */
    static int type2MsgGen(Context context) {
        return prefs(context).getInt(KEY_TYPE2_MSG_GEN, 1);
    }

    static void setType2MsgGen(Context context, int index) {
        prefs(context).edit().putInt(KEY_TYPE2_MSG_GEN, index).apply();
    }

    /** Real app default: false (Configuration::tx_QSY_allowed_, "TxQSYAllowed" setting). */
    static boolean txQsyAllowed(Context context) {
        return prefs(context).getBoolean(KEY_TX_QSY_ALLOWED, false);
    }

    static void setTxQsyAllowed(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_TX_QSY_ALLOWED, value).apply();
    }

    /** Real app default: 6 minutes (Configuration::watchdog_, "TxWatchdog" setting) -- hard ceiling on continuous Tx; 0 disables it (real app allows this too, at the user's own risk). */
    static int txWatchdogMinutes(Context context) {
        return prefs(context).getInt(KEY_TX_WATCHDOG_MINUTES, 6);
    }

    static void setTxWatchdogMinutes(Context context, int minutes) {
        prefs(context).edit().putInt(KEY_TX_WATCHDOG_MINUTES, minutes).apply();
    }

    /**
     * Real app default: false ("Decode after EME delay" setting). Needs
     * {@code emedelay} decode-engine support this project fixed at 0 by
     * design in earlier FST4/FST4W phases (see {@code Fst4BatchDecoder}/
     * {@code Fst4wBatchDecoder}'s own docs) -- persists and matches the
     * real UI, but genuinely has no decode-side effect yet.
     */
    static boolean decodeAfterEmeDelay(Context context) {
        return prefs(context).getBoolean(KEY_DECODE_AFTER_EME_DELAY, false);
    }

    static void setDecodeAfterEmeDelay(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_DECODE_AFTER_EME_DELAY, value).apply();
    }

    /** Call before super.onCreate() in every Activity so the stored theme applies without a flash of the other one. */
    static void applyDarkMode(Context context) {
        AppCompatDelegate.setDefaultNightMode(
                darkMode(context) ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
    }

    /** Others tab's "Min Signal" (sbMindB, -30..30): decodes weaker than this are dropped entirely, same as the real app. Real default: -30 (the bottom of the range), i.e. off. */
    static int minSignalDb(Context context) {
        return prefs(context).getInt("min_signal_db", -30);
    }
    static void setMinSignalDb(Context context, int db) {
        prefs(context).edit().putInt("min_signal_db", db).apply();
    }

    /** Others tab's cbCQonlyIncl73 ("Treat 73's as CQ"): feeds the include73 parameter of isCqMessage() for Auto Call only -- Pounce (maybePounce) always treats 73/RR73 as qualifying regardless, matching the real app's own fixed is_73 check there. Real default: unchecked. */
    static boolean treat73AsCq(Context context) {
        return prefs(context).getBoolean("treat_73_as_cq", false);
    }
    static void setTreat73AsCq(Context context, boolean value) {
        prefs(context).edit().putBoolean("treat_73_as_cq", value).apply();
    }

    /** Others tab's cb_IgnoreAfterWD ("Auto ignore"): auto-adds the current DX Call to the Ignore List whenever the Tx watchdog force-stops a stuck transmission. Real default: unchecked. */
    static boolean ignoreAfterWatchdog(Context context) {
        return prefs(context).getBoolean("ignore_after_watchdog", false);
    }
    static void setIgnoreAfterWatchdog(Context context, boolean value) {
        prefs(context).edit().putBoolean("ignore_after_watchdog", value).apply();
    }

    /** Prefixes tab's cb_prefixFilter (Off/Include/Exclude) + pte_prefixFilter (band:prefix,prefix syntax). Real default: Off. Persisted but not yet applied -- this port has no per-band prefix-availability table to check against. */
    static String prefixFilterMode(Context context) {
        return prefs(context).getString("prefix_filter_mode", "Off");
    }
    static void setPrefixFilterMode(Context context, String mode) {
        prefs(context).edit().putString("prefix_filter_mode", mode).apply();
    }
    static String prefixFilterText(Context context) {
        return prefs(context).getString("prefix_filter_text", "");
    }
    static void setPrefixFilterText(Context context, String text) {
        prefs(context).edit().putString("prefix_filter_text", text).apply();
    }

    /** Prefixes tab's cb_filter_CQDX_Continent + cb_ignoreCQTarget/le_ignoreCQXX ("Ignore CQ DX from"). Real default: Off. Applied in MainActivity#maybeAutoCall/#maybePounce -- a real, working filter, unlike prefix/state filtering above. */
    static String cqTargetMode(Context context) {
        return prefs(context).getString("cq_target_mode", "Off");
    }
    static void setCqTargetMode(Context context, String mode) {
        prefs(context).edit().putString("cq_target_mode", mode).apply();
    }
    static String cqTargetList(Context context) {
        return prefs(context).getString("cq_target_list", "");
    }
    static void setCqTargetList(Context context, String text) {
        prefs(context).edit().putString("cq_target_list", text).apply();
    }

    /** States tab's cb_stateFilter (Off/Include/Exclude) + pte_stateFilter (band:state,state syntax). Persisted but not yet applied -- this port has no per-QSO US-state data source (no callbook lookup) to filter against. */
    static String stateFilterMode(Context context) {
        return prefs(context).getString("state_filter_mode", "Off");
    }
    static void setStateFilterMode(Context context, String mode) {
        prefs(context).edit().putString("state_filter_mode", mode).apply();
    }
    static String stateFilterText(Context context) {
        return prefs(context).getString("state_filter_text", "");
    }
    static void setStateFilterText(Context context, String text) {
        prefs(context).edit().putString("state_filter_text", text).apply();
    }

    /** Alerts tab's le_CustomAlerts -- a free-text list of calls/prefixes the user wants flagged (not filtered) when heard; see MainActivity's alert log. */
    static List<String> customAlerts(Context context) {
        return splitLines(prefs(context).getString("custom_alerts", ""));
    }
    static void setCustomAlerts(Context context, List<String> calls) {
        prefs(context).edit().putString("custom_alerts", joinLines(calls)).apply();
    }

    /**
     * Configuration.ui's gbSpecialOpActivity radio group, same ids as the real app's
     * Configuration::SpecialOperatingActivity enum (NONE, NA_VHF, EU_VHF, FIELD_DAY, RTTY,
     * WW_DIGI, FOX, HOUND, ARRL_DIGI, Q65_PILEUP). FOX/HOUND are selectable here (matching the
     * real radio group) but have no engine behind them yet -- that's Phase 7, not this phase.
     */
    static int specialOp(Context context) { return prefs(context).getInt("special_op", 0); }
    static void setSpecialOp(Context context, int value) { prefs(context).edit().putInt("special_op", value).apply(); }

    /** Real app default "6A SNJ" (Configuration.ui's Field_Day_Exchange). */
    static String fieldDayExchange(Context context) { return prefs(context).getString("field_day_exchange", "6A SNJ"); }
    static void setFieldDayExchange(Context context, String value) { prefs(context).edit().putString("field_day_exchange", value).apply(); }

    /** Real app default "NJ" (Configuration.ui's RTTY_Exchange, used for the FT Roundup contest despite the name). */
    static String rttyExchange(Context context) { return prefs(context).getString("rtty_exchange", "NJ"); }
    static void setRttyExchange(Context context, String value) { prefs(context).edit().putString("rtty_exchange", value).apply(); }

    /** Real app's Contest_Name (max 4 chars) + cbContestName ("CQ with individual contest name") -- persisted, but this port's Tx message generator has no contest-exchange awareness yet, so this doesn't change any CQ message text. */
    static String contestName(Context context) { return prefs(context).getString("contest_name", ""); }
    static void setContestName(Context context, String value) { prefs(context).edit().putString("contest_name", value).apply(); }
    static boolean cqWithContestName(Context context) { return flag(context, "cq_with_contest_name", false); }
    static void setCqWithContestName(Context context, boolean value) { setFlag(context, "cq_with_contest_name", value); }

    /** ExportCabrillo.ui's header fields, persisted the same way the real app's QSettings does -- so reopening Export Cabrillo later remembers the previous contest's details. */
    static String cabrilloLocation(Context context) { return prefs(context).getString("cabrillo_location", ""); }
    static void setCabrilloLocation(Context context, String v) { prefs(context).edit().putString("cabrillo_location", v).apply(); }
    static String cabrilloContest(Context context) { return prefs(context).getString("cabrillo_contest", ""); }
    static void setCabrilloContest(Context context, String v) { prefs(context).edit().putString("cabrillo_contest", v).apply(); }
    static String cabrilloCallsign(Context context) { return prefs(context).getString("cabrillo_callsign", ""); }
    static void setCabrilloCallsign(Context context, String v) { prefs(context).edit().putString("cabrillo_callsign", v).apply(); }
    static String cabrilloCategoryOperator(Context context) { return prefs(context).getString("cabrillo_category_operator", ""); }
    static void setCabrilloCategoryOperator(Context context, String v) { prefs(context).edit().putString("cabrillo_category_operator", v).apply(); }
    static String cabrilloCategoryTransmitter(Context context) { return prefs(context).getString("cabrillo_category_transmitter", ""); }
    static void setCabrilloCategoryTransmitter(Context context, String v) { prefs(context).edit().putString("cabrillo_category_transmitter", v).apply(); }
    static String cabrilloCategoryPower(Context context) { return prefs(context).getString("cabrillo_category_power", ""); }
    static void setCabrilloCategoryPower(Context context, String v) { prefs(context).edit().putString("cabrillo_category_power", v).apply(); }
    static String cabrilloCategoryAssisted(Context context) { return prefs(context).getString("cabrillo_category_assisted", ""); }
    static void setCabrilloCategoryAssisted(Context context, String v) { prefs(context).edit().putString("cabrillo_category_assisted", v).apply(); }
    static String cabrilloCategoryBand(Context context) { return prefs(context).getString("cabrillo_category_band", ""); }
    static void setCabrilloCategoryBand(Context context, String v) { prefs(context).edit().putString("cabrillo_category_band", v).apply(); }
    static String cabrilloClaimedScore(Context context) { return prefs(context).getString("cabrillo_claimed_score", ""); }
    static void setCabrilloClaimedScore(Context context, String v) { prefs(context).edit().putString("cabrillo_claimed_score", v).apply(); }
    static String cabrilloOperators(Context context) { return prefs(context).getString("cabrillo_operators", ""); }
    static void setCabrilloOperators(Context context, String v) { prefs(context).edit().putString("cabrillo_operators", v).apply(); }
    static String cabrilloClub(Context context) { return prefs(context).getString("cabrillo_club", ""); }
    static void setCabrilloClub(Context context, String v) { prefs(context).edit().putString("cabrillo_club", v).apply(); }
    static String cabrilloName(Context context) { return prefs(context).getString("cabrillo_name", ""); }
    static void setCabrilloName(Context context, String v) { prefs(context).edit().putString("cabrillo_name", v).apply(); }
    static String cabrilloAddress1(Context context) { return prefs(context).getString("cabrillo_address1", ""); }
    static void setCabrilloAddress1(Context context, String v) { prefs(context).edit().putString("cabrillo_address1", v).apply(); }
    static String cabrilloAddress2(Context context) { return prefs(context).getString("cabrillo_address2", ""); }
    static void setCabrilloAddress2(Context context, String v) { prefs(context).edit().putString("cabrillo_address2", v).apply(); }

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
