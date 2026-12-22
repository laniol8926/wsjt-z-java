package com.wsjtz.android;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.BackgroundColorSpan;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ToggleButton;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.tabs.TabLayout;
import com.wsjtz.ft8.message.Callsign;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Single Activity recreating the real mainwindow.ui's shape (toolbar/menu,
 * top control row, Band Activity + Rx Frequency decode panes, a QSO-controls
 * tab strip with Tx1-6 macro rows, a status bar) -- see activity_main.xml.
 * Only live FT8/FT4 Rx decode, mode switching, and tap-to-track into Rx
 * Frequency are actually wired up this phase; everything else is present
 * but inert, same "load the real shape, wire a slice" approach Phase 18
 * used for the desktop app's real .ui file.
 */
public final class MainActivity extends AppCompatActivity {
    private static final int REQUEST_RECORD_AUDIO = 1;
    // "%6s %4.0f %5s %5.0f ~  %s" from SlotDecode.formatLine(), parsed back
    // out to find which frequency a tapped Band Activity line belongs to.
    private static final Pattern DECODE_LINE = Pattern.compile(
            "^\\s*(\\S+)\\s+(-?\\d+)\\s+(\\S+)\\s+(-?\\d+)\\s*~\\s*(.*)$");
    // "CALL" stays a literal placeholder (the other station's callsign --
    // unknown until QSO automation exists); MYCALL/GRID get substituted
    // with the configured station's own call/grid in refreshTxMacroText().
    private static final String[] TX_TEMPLATES = {
        "CQ CALL GRID", "CALL MYCALL GRID", "CALL MYCALL +18", "CALL MYCALL R+18",
        "CALL MYCALL RRR", "CALL MYCALL 73"
    };
    private static final Pattern GRID_TOKEN = Pattern.compile("^[A-Ra-r]{2}[0-9]{2}([A-Xa-x]{2})?$");
    private static final int COLOR_NEW_CALL = 0xFFC8E6C9; // light green
    private static final int COLOR_NEW_GRID = 0xFFFFF9C4; // light yellow
    private static final int COLOR_WORKED_B4 = 0xFFE0E0E0; // light gray
    private static final int COLOR_CQ = 0xFFB3E5FC; // light blue -- real app default is Highlight::CQ
    private static final int COLOR_MY_CALL = 0xFFFFCDD2; // light red -- real app default is Highlight::MyCall, and always wins (see renderDecodeList)

    private TextView bandActivityText;
    private TextView rxFrequencyText;
    private TextView statusBarText;
    private ToggleButton btnMonitor;
    private MaterialToolbar toolbar;
    private WaterfallView waterfallView;
    private TextView waterfallFreqLabel;
    private View waterfallContainer;
    private int currentRxFrequencyHz = 1500;

    // Grouped for View > Mini (on_cbMini_toggled in the real mainwindow.cpp).
    private View pwrRow;
    private TabLayout qsoTabs;
    private View qsoControlsScroll;
    private Button btnLogQso;
    private Button btnDecode;

    // Grouped for View > SWL Mode -- Tx-related controls (this port is Rx-only anyway).
    private ToggleButton btnEnableTx;
    private Button btnHaltTx;
    private Button btnTune;
    private ToggleButton btnPounce;

    private SlotCaptureEngine engine;
    private boolean autoStartHandled;
    private final List<SlotDecode> bandActivityDecodes = new ArrayList<>();
    private final List<EditText> txMacroEditTexts = new ArrayList<>();
    private String currentMode = "FT8";

    // WSJT-Z tab's "List reset interval": a periodic tick while monitoring,
    // independent of whether anything actually decodes -- onDecode() only
    // fires per decode, so a dead band would otherwise starve the check
    // forever, unlike the real app's own always-running ZProcess() loop.
    private final Handler ignoreListResetHandler = new Handler(Looper.getMainLooper());
    private Runnable ignoreListResetTicker;
    private static final long IGNORE_LIST_RESET_CHECK_MS = 15000;

    // Built from AdifLog.readAll() -- Settings/Colors' New Call/New Grid/Worked B4 highlighting.
    private final Set<String> workedCalls = new HashSet<>();
    private final Set<String> workedGrids = new HashSet<>();
    // Built alongside workedCalls -- Settings/General's "Show DXCC, grid, and
    // worked-before status": DXCC entity names already in the log, keyed by
    // CtyDatabase.lookup()'s own entity_name (this port has no per-band/mode
    // log fields, so "worked before" here means "ever", not "on this band").
    private final Set<String> workedCountries = new HashSet<>();
    private CtyDatabase ctyDatabase;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        StationSettings.applyDarkMode(this);
        super.onCreate(savedInstanceState);
        // Must run before bindViews(): a genuinely fresh launch (engine == null)
        // can auto-start Monitor from inside bindViews() (Settings > General >
        // "Monitor off at startup"), which needs engine to already exist.
        engine = new SlotCaptureEngine(this::onDecode, currentMode);
        bindViews();
    }

    /**
     * Rotation is declared in the manifest as a configChanges this Activity
     * handles itself (not letting Android destroy/recreate it), so Monitor's
     * AudioRecord/capture threads survive a rotation -- but that also means
     * Android never re-inflates a different resource-qualified layout (e.g.
     * layout-land/activity_main.xml) on its own the way it would for an
     * Activity it recreates. Re-inflating by hand here is what actually
     * picks up the landscape layout; confirmed live that without this,
     * rotating just re-measures the portrait view tree into landscape's much
     * shorter height, squeezing the decode panes down to nothing.
     */
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        bindViews();
        refreshTxMacroText();
        applyDecodedTextSize();
        renderBandActivity();
    }

    /** Builds/rebinds every view in activity_main.xml -- called once from onCreate, and again from onConfigurationChanged to pick up a rotation's resource-qualified layout (see that method's note). */
    private void bindViews() {
        setContentView(R.layout.activity_main);

        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        bandActivityText = findViewById(R.id.bandActivityText);
        rxFrequencyText = findViewById(R.id.rxFrequencyText);
        statusBarText = findViewById(R.id.statusBarText);
        btnMonitor = findViewById(R.id.btnMonitor);
        pwrRow = findViewById(R.id.pwrRow);
        qsoControlsScroll = findViewById(R.id.qsoControlsScroll);
        btnLogQso = findViewById(R.id.btnLogQso);
        btnDecode = findViewById(R.id.btnDecode);
        btnEnableTx = findViewById(R.id.btnEnableTx);
        btnHaltTx = findViewById(R.id.btnHaltTx);
        btnTune = findViewById(R.id.btnTune);
        btnPounce = findViewById(R.id.btnPounce);

        findViewById(R.id.btnErase).setOnClickListener(v -> {
            bandActivityDecodes.clear();
            bandActivityText.setText("");
            rxFrequencyText.setText("");
        });

        btnLogQso.setOnClickListener(v -> showLogQsoDialog());
        refreshWorkedIndex();

        // Set before attaching the listener: reflects engine's real state
        // (already running, across a bindViews() rebind on rotation) without
        // re-triggering startMonitoring()/stopMonitoring() for a freshly
        // re-inflated button that otherwise defaults to unchecked.
        boolean monitoring = engine.isRunning();
        btnMonitor.setChecked(monitoring);
        statusBarText.setText(monitoring ? "Rx -- monitoring " + currentMode : "Idle");
        btnMonitor.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                startMonitoring();
            } else {
                stopMonitoring();
            }
        });

        // Real app (mainwindow.cpp): on_monitorButton_clicked(!monitor_off_at_startup())
        // -- Monitor auto-starts on a genuinely fresh launch unless suppressed by
        // Settings > General > "Monitor off at startup". Gated on a dedicated flag
        // (not engine state) so this only ever fires once per process -- a rotation
        // re-runs bindViews() against the same already-running engine, and must not
        // force Monitor back on after the user explicitly turned it off this session.
        if (!autoStartHandled) {
            autoStartHandled = true;
            if (!monitoring && !StationSettings.monitorOffAtStartup(this)) {
                btnMonitor.setChecked(true);
            }
        }

        setUpBandActivityTapToTrack();
        setUpQsoTabs();
        buildTxMacroRows();
        setUpMenusAndMiniCheckboxes();
        setUpWaterfall();
        applySwlMode(StationSettings.swlMode(this));
    }

    /**
     * View > Waterfall: real app's WideGraph condensed into one embeddable
     * strip. Tapping it sets the Rx frequency this port decodes around --
     * the real "see what's active, pick a clear spot" job a waterfall does,
     * and (with Settings > General > "Single decode" also on) what narrows
     * the decode engine's own search window.
     */
    private void setUpWaterfall() {
        waterfallView = findViewById(R.id.waterfallView);
        waterfallFreqLabel = findViewById(R.id.waterfallFreqLabel);
        waterfallContainer = findViewById(R.id.waterfallContainer);
        waterfallView.configure(3000.0);
        waterfallContainer.setVisibility(StationSettings.waterfallVisible(this) ? View.VISIBLE : View.GONE);
        updateWaterfallFreqLabel();

        waterfallView.setOnFrequencySelected(freqHz -> {
            currentRxFrequencyHz = freqHz;
            updateWaterfallFreqLabel();
            engine.setSingleDecode(StationSettings.singleDecode(this), currentRxFrequencyHz);
        });

        engine.setWaterfallListener(db -> runOnUiThread(() -> waterfallView.pushRow(db)));
        engine.setSingleDecode(StationSettings.singleDecode(this), currentRxFrequencyHz);
    }

    private void updateWaterfallFreqLabel() {
        waterfallFreqLabel.setText("Tx: " + currentRxFrequencyHz + " Hz");
    }

    /** View > Menus and View > Mini also live here as always-reachable bottom checkboxes, mirroring cbMenus/cbMini in the real mainwindow.ui -- toggling Menus can hide the toolbar these live under the overflow of. */
    private void setUpMenusAndMiniCheckboxes() {
        CheckBox cbMenus = findViewById(R.id.cbMenus);
        CheckBox cbMini = findViewById(R.id.cbMini);

        boolean showMenus = StationSettings.showMenus(this);
        cbMenus.setChecked(showMenus);
        toolbar.setVisibility(showMenus ? View.VISIBLE : View.GONE);
        cbMenus.setOnCheckedChangeListener((button, checked) -> {
            StationSettings.setShowMenus(this, checked);
            toolbar.setVisibility(checked ? View.VISIBLE : View.GONE);
        });

        // Mini isn't persisted in the real app either -- it always starts unchecked.
        cbMini.setOnCheckedChangeListener((button, checked) -> applyMiniMode(checked));
    }

    /** View > Mini: matches on_cbMini_toggled() in the real mainwindow.cpp. */
    private void applyMiniMode(boolean mini) {
        int visibility = mini ? View.GONE : View.VISIBLE;
        pwrRow.setVisibility(visibility);
        qsoTabs.setVisibility(visibility);
        qsoControlsScroll.setVisibility(visibility);
        btnLogQso.setVisibility(visibility);
        btnMonitor.setVisibility(visibility);
        btnDecode.setVisibility(visibility);
    }

    /** View > SWL Mode: this port is Rx-only already, so this just hides the (inert) Tx-related controls. */
    private void applySwlMode(boolean swl) {
        int visibility = swl ? View.GONE : View.VISIBLE;
        btnEnableTx.setVisibility(visibility);
        btnHaltTx.setVisibility(visibility);
        btnTune.setVisibility(visibility);
        btnPounce.setVisibility(visibility);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshTxMacroText();
        applyDecodedTextSize();
        refreshWorkedIndex(); // picks up a wsjtx_log.adi pushed onto the phone while this app was backgrounded
        renderBandActivity();
        applySwlMode(StationSettings.swlMode(this)); // picks up a Switch To/Clone Into/Reset from Configurations
        engine.setSingleDecode(StationSettings.singleDecode(this), currentRxFrequencyHz); // picks up a Settings/General change
    }

    private void refreshWorkedIndex() {
        if (ctyDatabase == null) {
            ctyDatabase = CtyDatabase.get(this);
        }
        workedCalls.clear();
        workedGrids.clear();
        workedCountries.clear();
        for (AdifLog.Qso qso : AdifLog.readAll(this)) {
            workedCalls.add(qso.call);
            if (!qso.grid.isEmpty()) {
                workedGrids.add(qso.grid);
            }
            String entityName = ctyDatabase.lookup(qso.call).entityName;
            if (!entityName.isEmpty()) {
                workedCountries.add(entityName);
            }
        }
    }

    /** Main screen's Log QSO button: a manual-entry form, since this port has no QSO-automation state to log from automatically. */
    private void showLogQsoDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_log_qso, null);
        EditText callInput = view.findViewById(R.id.logQsoCall);
        EditText gridInput = view.findViewById(R.id.logQsoGrid);
        EditText rstSentInput = view.findViewById(R.id.logQsoRstSent);
        EditText rstRcvdInput = view.findViewById(R.id.logQsoRstRcvd);

        new AlertDialog.Builder(this)
                .setTitle("Log QSO (" + currentMode + ")")
                .setView(view)
                .setPositiveButton("Log", (dialog, which) -> {
                    String call = callInput.getText().toString().trim().toUpperCase(Locale.US);
                    if (call.isEmpty()) {
                        Toast.makeText(this, "Call is required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String grid = gridInput.getText().toString().trim().toUpperCase(Locale.US);
                    String rstSent = rstSentInput.getText().toString().trim();
                    String rstRcvd = rstRcvdInput.getText().toString().trim();
                    AdifLog.append(this, call, grid, currentMode, rstSent, rstRcvd,
                            StationSettings.myCall(this), StationSettings.myGrid(this));
                    refreshWorkedIndex();
                    renderBandActivity();
                    Toast.makeText(this, "Logged " + call, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void applyDecodedTextSize() {
        float sizeSp = StationSettings.decodedTextSizeSp(this);
        bandActivityText.setTextSize(sizeSp);
        rxFrequencyText.setTextSize(sizeSp);
    }

    private void startMonitoring() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                    this, new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST_RECORD_AUDIO);
            return;
        }
        engine.setPreferredAudioDevice(findPreferredAudioDevice());
        engine.start();
        statusBarText.setText("Rx -- monitoring " + currentMode);
        ignoreListResetTicker = () -> {
            StationSettings.maybeAutoResetIgnoreList(this);
            ignoreListResetHandler.postDelayed(ignoreListResetTicker, IGNORE_LIST_RESET_CHECK_MS);
        };
        ignoreListResetHandler.postDelayed(ignoreListResetTicker, IGNORE_LIST_RESET_CHECK_MS);
    }

    /** Resolves the device id saved from SettingsActivity to a live AudioDeviceInfo, if still connected. */
    private AudioDeviceInfo findPreferredAudioDevice() {
        int preferredId = StationSettings.preferredAudioDeviceId(this);
        if (preferredId == StationSettings.NO_DEVICE_ID) {
            return null;
        }
        AudioManager audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        for (AudioDeviceInfo device : audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            if (device.getId() == preferredId) {
                return device;
            }
        }
        return null; // saved device no longer connected -- fall back to system default
    }

    private void refreshTxMacroText() {
        String call = StationSettings.myCall(this);
        String grid = StationSettings.myGrid(this);
        String callText = call.isEmpty() ? "MYCALL" : call;
        String gridText = grid.isEmpty() ? "GRID" : grid;
        for (int i = 0; i < txMacroEditTexts.size(); i++) {
            String text = TX_TEMPLATES[i]
                    .replaceAll("\\bMYCALL\\b", callText)
                    .replaceAll("\\bGRID\\b", gridText);
            txMacroEditTexts.get(i).setText(text);
        }
    }

    private void stopMonitoring() {
        engine.stop();
        statusBarText.setText("Idle");
        if (ignoreListResetTicker != null) {
            ignoreListResetHandler.removeCallbacks(ignoreListResetTicker);
            ignoreListResetTicker = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startMonitoring();
            } else {
                btnMonitor.setChecked(false);
                Toast.makeText(this, "Microphone permission is required to monitor", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void onDecode(SlotDecode decode) {
        if (isIgnored(decode.message)) {
            return;
        }
        runOnUiThread(() -> {
            bandActivityDecodes.add(decode);
            renderBandActivity();
        });
    }

    /** Set from the WSJT-Z Settings tab's Ignore List. */
    private boolean isIgnored(String message) {
        for (String call : StationSettings.ignoreList(this)) {
            if (Pattern.compile("\\b" + Pattern.quote(call) + "\\b").matcher(message).find()) {
                return true;
            }
        }
        return false;
    }

    /** Rebuilds Band Activity from the full decode list per the General tab's display-format settings. */
    private void renderBandActivity() {
        renderDecodeList(bandActivityText, bandActivityDecodes);
    }

    private void renderDecodeList(TextView target, List<SlotDecode> decodes) {
        List<SlotDecode> ordered = new ArrayList<>(decodes);
        if (StationSettings.startNewPeriodAtTop(this)) {
            Collections.reverse(ordered);
        }
        boolean blankLineBetweenPeriods = StationSettings.blankLineBetweenPeriods(this);
        boolean highlightNewCall = StationSettings.highlightNewCall(this);
        boolean highlightNewGrid = StationSettings.highlightNewGrid(this);
        boolean highlightWorkedB4 = StationSettings.highlightWorkedB4(this);
        boolean highlightCq = StationSettings.highlightCq(this);
        boolean highlightMyCall = StationSettings.highlightMyCall(this);
        boolean highlight73 = StationSettings.highlight73(this);
        boolean filteringEnabled = StationSettings.filteringEnabled(this);
        String myCall = StationSettings.myCall(this);
        String myGrid = StationSettings.myGrid(this);
        boolean showDistance = StationSettings.showDistance(this);
        boolean showBearing = StationSettings.showBearing(this);
        boolean miles = StationSettings.miles(this);
        boolean showDxcc = StationSettings.showDxcc(this);
        boolean principalPrefix = StationSettings.principalPrefix(this);

        SpannableStringBuilder sb = new SpannableStringBuilder();
        String lastHhmmss = null;
        for (SlotDecode d : ordered) {
            if (blankLineBetweenPeriods && lastHhmmss != null && !lastHhmmss.equals(d.hhmmss)) {
                sb.append('\n');
            }
            int lineStart = sb.length();
            sb.append(d.formatLine());
            String call = extractCallsign(d.message, myCall);
            // Real app (mainwindow.cpp): distance/bearing to the decoded station is
            // its own column, independent of the Filtering-gated highlight colors
            // below -- computed from our own grid and whatever grid the decode
            // itself reports, so it's only ever shown for grid-bearing messages.
            if (showDistance || showBearing) {
                String theirGrid = extractGrid(d.message);
                if (theirGrid != null && !myGrid.isEmpty()) {
                    String distance = GridLocator.format(myGrid, theirGrid, showDistance, showBearing, miles);
                    if (!distance.isEmpty()) {
                        sb.append("  ").append(distance);
                    }
                }
            }
            // Real app (widgets/displaytext.cpp's appendWorkedB4): DXCC entity name
            // (or principal prefix) plus a worked-before marker, its own column
            // alongside distance/bearing above -- same CtyDatabase.lookup() this
            // port also uses to build workedCountries from the ADIF log.
            if (showDxcc && call != null) {
                CtyDatabase.Record entity = ctyDatabase.lookup(call);
                if (!entity.entityName.isEmpty()) {
                    String label = principalPrefix ? entity.primaryPrefix : entity.entityName;
                    boolean countryB4 = workedCountries.contains(entity.entityName);
                    sb.append("  ").append(label);
                    if (countryB4) {
                        sb.append(" (B4)");
                    }
                }
            }
            int lineEnd = sb.length();
            sb.append('\n');
            lastHhmmss = d.hhmmss;

            Integer color = null;
            // Real app (widgets/mainwindow.cpp): the New/Grid/WorkedB4 callsign
            // classification that feeds these colors is itself computed inside
            // callsignFiltered(), which short-circuits before ever reaching that
            // classification when the Filtering checkbox (cb_filtering) is
            // unchecked -- so without Filtering on, nothing is colored at all.
            if (filteringEnabled) {
                if (call != null) {
                    boolean newCall = !workedCalls.contains(call);
                    String grid = extractGrid(d.message);
                    boolean newGrid = grid != null && !workedGrids.contains(grid);
                    if (highlightNewCall && newCall) {
                        color = COLOR_NEW_CALL;
                    } else if (highlightNewGrid && newGrid) {
                        color = COLOR_NEW_GRID;
                    } else if (highlightWorkedB4 && !newCall) {
                        color = COLOR_WORKED_B4;
                    }
                }
                // CQ-type coloring is the fallback, My Call unconditionally overrides
                // everything else afterward -- someone addressing you directly
                // outranks every other category.
                if (color == null && highlightCq && isCqMessage(d.message, highlight73)) {
                    color = COLOR_CQ;
                }
                if (highlightMyCall && !myCall.isEmpty() && isForUs(d.message, myCall)) {
                    color = COLOR_MY_CALL;
                }
            }
            if (color != null) {
                sb.setSpan(new BackgroundColorSpan(color), lineStart, lineEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        target.setText(sb);

        // Each panel's TextView lives directly inside its own ScrollView (see
        // activity_main.xml); auto-scroll to the newest decode at the bottom
        // instead of leaving the view wherever the user last left it, which
        // otherwise silently misses the current slot.
        ViewParent viewParent = target.getParent();
        if (viewParent instanceof ScrollView) {
            ScrollView scrollView = (ScrollView) viewParent;
            scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
        }
    }

    /** Picks the "subject" callsign out of a decode message -- the one that isn't our own, or the only one found. Uses the real app's own chkcall-derived validity check (Callsign.check) to tell callsigns apart from grids/reports/control words like "CQ"/"RRR"/"73". */
    private static String extractCallsign(String message, String myCall) {
        String first = null;
        for (String token : message.split("\\s+")) {
            if (token.isEmpty() || !Callsign.check(token).ok) {
                continue;
            }
            if (first == null) {
                first = token;
            }
            if (!token.equalsIgnoreCase(myCall)) {
                return token;
            }
        }
        return first;
    }

    private static String extractGrid(String message) {
        for (String token : message.split("\\s+")) {
            if (GRID_TOKEN.matcher(token).matches()) {
                return token.toUpperCase(Locale.US);
            }
        }
        return null;
    }

    /** Settings/Colors' "CQ in message" (+ "Highlight also messages with 73 or RR73"): matches displaytext.cpp's CQcall detection (message.contains(" CQ "/" CQDX "/" QRZ "), or a bare 73/RR73 reply when that extra setting is on). */
    private static boolean isCqMessage(String message, boolean include73) {
        String padded = " " + message + " ";
        if (padded.contains(" CQ ") || padded.contains(" CQDX ") || padded.contains(" QRZ ")) {
            return true;
        }
        if (include73) {
            String trimmed = message.trim();
            return trimmed.equalsIgnoreCase("73") || trimmed.equalsIgnoreCase("RR73");
        }
        return false;
    }

    /** Settings/Colors' "My Call in message": matches displaytext.cpp's for_us detection -- myCall appearing as its own word, not a substring of a longer callsign. */
    private static boolean isForUs(String message, String myCall) {
        for (String token : message.split("\\s+")) {
            String bare = token;
            int slash = bare.indexOf('/');
            if (slash >= 0) {
                bare = bare.substring(0, slash);
            }
            if (bare.equalsIgnoreCase(myCall)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        menu.findItem(R.id.menu_view_swl_mode).setChecked(StationSettings.swlMode(this));
        menu.findItem(R.id.menu_view_dark_mode).setChecked(StationSettings.darkMode(this));
        menu.findItem(R.id.menu_view_waterfall).setChecked(StationSettings.waterfallVisible(this));
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.menu_mode_ft8 || id == R.id.menu_mode_ft4) {
            item.setChecked(true);
            currentMode = (id == R.id.menu_mode_ft8) ? "FT8" : "FT4";
            engine.setMode(currentMode);
            if (btnMonitor.isChecked()) {
                statusBarText.setText("Rx -- monitoring " + currentMode);
            }
            return true;
        }
        if (id == R.id.menu_config_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        if (id == R.id.menu_file_configurations) {
            startActivity(new Intent(this, ConfigurationsActivity.class));
            return true;
        }
        if (id == R.id.menu_view_colors) {
            Intent intent = new Intent(this, SettingsActivity.class);
            intent.putExtra(SettingsActivity.EXTRA_OPEN_TAB, SettingsActivity.TAB_COLORS);
            startActivity(intent);
            return true;
        }
        if (id == R.id.menu_view_swl_mode) {
            boolean enabled = !item.isChecked();
            item.setChecked(enabled);
            StationSettings.setSwlMode(this, enabled);
            applySwlMode(enabled);
            return true;
        }
        if (id == R.id.menu_view_waterfall) {
            boolean enabled = !item.isChecked();
            item.setChecked(enabled);
            StationSettings.setWaterfallVisible(this, enabled);
            waterfallContainer.setVisibility(enabled ? View.VISIBLE : View.GONE);
            return true;
        }
        if (id == R.id.menu_view_dark_mode) {
            boolean enabled = !item.isChecked();
            item.setChecked(enabled);
            StationSettings.setDarkMode(this, enabled);
            if (btnMonitor.isChecked()) {
                btnMonitor.setChecked(false); // stops monitoring cleanly before this Activity is torn down below
            }
            AppCompatDelegate.setDefaultNightMode(
                    enabled ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
            recreate();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** Tapping a Band Activity line tracks that frequency into Rx Frequency -- real WSJT-X behavior (there, a double-click). */
    private void setUpBandActivityTapToTrack() {
        GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                Layout layout = bandActivityText.getLayout();
                if (layout == null) {
                    return false;
                }
                int line = layout.getLineForVertical((int) e.getY());
                int start = layout.getLineStart(line);
                int end = layout.getLineEnd(line);
                CharSequence tapped = bandActivityText.getText().subSequence(start, end);
                trackFrequencyOf(tapped.toString());
                return true;
            }
        });
        bandActivityText.setOnTouchListener((v, event) -> detector.onTouchEvent(event));
    }

    private void trackFrequencyOf(String tappedLine) {
        Matcher m = DECODE_LINE.matcher(tappedLine);
        if (!m.matches()) {
            return;
        }
        int freq = Integer.parseInt(m.group(4).trim());

        List<SlotDecode> matching = new ArrayList<>();
        for (SlotDecode d : bandActivityDecodes) {
            if (Math.round(d.freqHz) == freq) {
                matching.add(d);
            }
        }
        renderDecodeList(rxFrequencyText, matching);
    }

    private void setUpQsoTabs() {
        qsoTabs = findViewById(R.id.qsoTabs);
        View standardPage = findViewById(R.id.qsoStandardPage);
        View otherPage = findViewById(R.id.qsoOtherPage);
        View filteringPage = findViewById(R.id.qsoFilteringPage);

        CheckBox cbFiltering = findViewById(R.id.cbFiltering);
        cbFiltering.setChecked(StationSettings.filteringEnabled(this));
        cbFiltering.setOnCheckedChangeListener((button, checked) -> {
            StationSettings.setFilteringEnabled(this, checked);
            renderDecodeList(bandActivityText, bandActivityDecodes);
        });

        qsoTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                int position = tab.getPosition();
                standardPage.setVisibility(position == 0 ? View.VISIBLE : View.GONE);
                otherPage.setVisibility(position == 1 ? View.VISIBLE : View.GONE);
                filteringPage.setVisibility(position == 2 ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });
    }

    /**
     * Tx1-6 macro rows (real app: txrb1-6 radio buttons + tx1-6 text + txb1/
     * 2/4/5 send buttons). Sending is not yet implemented -- WSJT-Z's real Tx
     * path needs a GFSK-shaped audio synthesizer from channel tones, which
     * doesn't exist anywhere in this port yet (Ft8Encode only derives the
     * tones themselves, for comparing against the real ft8code tool -- it
     * was never an audio encoder). Flagged here rather than silently
     * stubbed, so tapping Send says so instead of doing nothing.
     */
    private void buildTxMacroRows() {
        // bindViews() can run again (rotation); qsoStandardPage is a fresh,
        // empty container each time, but this list is an instance field, so
        // it needs clearing too or old EditTexts from the previous layout
        // pile up stale entries alongside the new ones.
        txMacroEditTexts.clear();
        LinearLayout container = findViewById(R.id.qsoStandardPage);
        // Not nested in a single RadioGroup: each row is its own
        // LinearLayout (a RadioButton can only have one parent, and a
        // RadioGroup IS that parent, which would conflict with laying
        // each one out alongside its EditText/Button). Exclusivity across
        // rows is managed by hand below instead.
        List<RadioButton> allTxRadios = new ArrayList<>();

        for (int i = 0; i < TX_TEMPLATES.length; i++) {
            int txNumber = i + 1;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 4, 0, 4);

            RadioButton radioButton = new RadioButton(this);
            radioButton.setId(View.generateViewId());
            if (txNumber == 1) {
                radioButton.setChecked(true);
            }
            allTxRadios.add(radioButton);
            radioButton.setOnClickListener(v -> {
                for (RadioButton rb : allTxRadios) {
                    rb.setChecked(rb == radioButton);
                }
            });
            row.addView(radioButton);

            EditText editText = new EditText(this);
            editText.setText(TX_TEMPLATES[i]);
            editText.setTypeface(Typeface.MONOSPACE);
            LinearLayout.LayoutParams editParams =
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            row.addView(editText, editParams);
            txMacroEditTexts.add(editText);

            Button sendButton = new Button(this);
            sendButton.setText("Tx" + txNumber);
            sendButton.setOnClickListener(v -> Toast.makeText(this,
                    "Tx not implemented yet -- needs a GFSK audio synthesizer (not built in this port)",
                    Toast.LENGTH_LONG).show());
            row.addView(sendButton);

            container.addView(row);
        }
    }
}
