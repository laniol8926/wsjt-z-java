package com.wsjtz.android;

import android.Manifest;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.hardware.usb.UsbDevice;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ToggleButton;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.tabs.TabLayout;
import com.wsjtz.android.rig.RigConnectionHolder;
import com.wsjtz.android.rig.RigManager;
import com.wsjtz.ft8.message.Callsign;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.function.Supplier;

import static com.wsjtz.android.MenuBarController.Entry.action;
import static com.wsjtz.android.MenuBarController.Entry.checkable;
import static com.wsjtz.android.MenuBarController.Entry.disabled;
import static com.wsjtz.android.MenuBarController.Entry.radio;
import static com.wsjtz.android.MenuBarController.Entry.separator;
import static com.wsjtz.android.MenuBarController.Entry.submenu;

/**
 * Single Activity recreating the real mainwindow.ui's shape (a real menu bar --
 * File/Configurations/View/Mode/Decode/Save/Tools/Help, see MenuBarController --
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
    // CALL/MYCALL/GRID get substituted with the DX Call field / configured
    // station's own call+grid in refreshTxMacroText(). Tx1 (CQ) never
    // references the DX call -- a CQ call is from and about MYCALL only.
    private static final String[] TX_TEMPLATES = {
        "CQ MYCALL GRID", "CALL MYCALL GRID", "CALL MYCALL RPT", "CALL MYCALL RRPT",
        "CALL MYCALL RRR", "CALL MYCALL 73"
    };
    private static final Pattern GRID_TOKEN = Pattern.compile("^[A-Ra-r]{2}[0-9]{2}([A-Xa-x]{2})?$");
    private static final Pattern REPORT_TOKEN = Pattern.compile("^R?[+-]\\d{2}$");

    /** Settings/Colors' per-row background color, honoring a user override or else the category's own default; null means "no color" (explicit None, or an un-set LoTW-style default). */
    private Integer categoryBg(HighlightCategories.Category category) {
        int v = StationSettings.color(this, "highlight_" + category.key + "_bg", category.defaultBg);
        return v == 0 ? null : v;
    }

    /** Settings/Colors' per-row foreground color -- see {@link #categoryBg}. */
    private Integer categoryFg(HighlightCategories.Category category) {
        int v = StationSettings.color(this, "highlight_" + category.key + "_fg", category.defaultFg);
        return v == 0 ? null : v;
    }

    private TextView bandActivityText;
    private TextView rxFrequencyText;
    private TextView statusBarText;
    private ToggleButton btnMonitor;
    private int currentRxFrequencyHz = 1500;
    private Spinner bandSpinner;
    private TextView bandDialFreqText;
    private Button readFreqStatus;
    private TextView bandUtcClockText;
    private final Handler utcClockHandler = new Handler(Looper.getMainLooper());
    private Band currentBand; // null until the user picks one -- no band tagged in ADIF until then, same as the real app's "OOB" state
    private SeekBar rfPowerSlider;
    private TextView rfPowerText;
    private boolean suppressRfPowerCallback; // set while programmatically moving the slider (Band change, Tune start/stop restores), so that doesn't re-trigger the user-drag listener and store a redundant/wrong per-band value
    private EditText rxFreqEditText;
    private EditText txFreqEditText;
    private boolean suppressRxTxFreqCallback; // set while programmatically syncing the two fields, so that doesn't re-trigger the user-edit TextWatcher

    // Grouped for View > Mini (on_cbMini_toggled in the real mainwindow.cpp).
    private View pwrRow;
    private TabLayout qsoTabs;
    private View qsoControlsScroll;
    private View qsoTabsContainer;
    private View wsprControlsPage;
    private View wsprRoundRobinRow;
    private Button btnLogQso;
    private Button btnDecode;

    // Grouped for View > SWL Mode -- Tx-related controls.
    private ToggleButton btnEnableTx;
    private Button btnHaltTx;
    private ToggleButton btnTune;
    private CheckBox btnPounce;
    private CheckBox btnCqOnly;
    private Button btnClrAvg;
    private ToggleButton pbBestSP;
    private EditText dxCallEditText;
    private EditText dxGridEditText;
    // Real app's m_rptSent/m_rptRcvd: the live exchange-report state Tx3/Tx4's macro text and Log
    // QSO's RST fields both read from -- "" until a decode of the current DX Call supplies a value,
    // reset whenever DX Call itself changes (a fresh station means a fresh exchange).
    private String currentRptSent = "";
    private String currentRptRcvd = "";
    private Spinner specialModeSpinner;
    private boolean suppressSpecialModeCallback;
    private View callInfoPanel;
    private EditText ciDxCall;
    private TextView ciDxcc;
    private TextView ciContinent;
    private TextView ciCqZone;
    private TextView ciGrid;
    private TextView ciDistance;
    private TextView ciItuZone;
    private TextView ciBearing;
    private TextView statusMode;
    private TextView statusLastTx;
    private TextView statusNDecodes;
    private TextView statusDate;
    private TextView statusQsoCount;
    private TextView statusAz;
    private TextView statusConfig;
    private TextView statusSlotTiming;
    private TextView statusWatchdog;
    // Real app's m_watchdogAnchorUtc: the wall-clock point idle-minutes grows from, counting
    // continuously whenever the watchdog is enabled (a nonzero StationSettings.txWatchdogMinutes,
    // in a mode other than WSPR/FST4W) -- independent of whether Enable Tx is checked, matching
    // mainwindow.cpp's guiUpdate (the earlier port tied this to Enable Tx instead, which meant the
    // status bar never showed a countdown unless Tx had actually been armed -- confirmed live,
    // the WD field was invisible throughout a whole monitoring session with no Tx attempted).
    // 0 means "not yet started" (real app's m_watchdogAnchorUtc.isValid() == false).
    private long watchdogAnchorMillis;
    private int decodeCount;
    private TextView alertsLogText;

    private SlotCaptureEngine engine;
    private RigManager rigManager;
    private TxEngine txEngine;
    private boolean autoStartHandled;
    private boolean txArmed;
    private final List<SlotDecode> bandActivityDecodes = new ArrayList<>();
    private final List<EditText> txMacroEditTexts = new ArrayList<>();
    private final List<RadioButton> txRadioButtons = new ArrayList<>();
    private String currentMode = "FT8";

    // WSJT-Z tab's "List reset interval": a periodic tick while monitoring,
    // independent of whether anything actually decodes -- onDecode() only
    // fires per decode, so a dead band would otherwise starve the check
    // forever, unlike the real app's own always-running ZProcess() loop.
    private final Handler ignoreListResetHandler = new Handler(Looper.getMainLooper());
    private Runnable ignoreListResetTicker;
    private static final long IGNORE_LIST_RESET_CHECK_MS = 15000;

    // Built from AdifLog.readAll() -- Settings/Colors' New Call/New Grid/Worked B4 highlighting.
    // Deliberately "ever worked", not per-band -- a simpler, coarser notion than the Filtering
    // tab's own New-on-band criteria below, which does need the per-band breakdown.
    private final Set<String> workedCalls = new HashSet<>();
    private final Set<String> workedGrids = new HashSet<>();
    // Real app: MainWindow::updateQsoCounter() -- qso_new resets to 0 each run and counts only
    // QSOs logged this session, while qso_total is the all-time count from the ADIF log. The
    // status bar reads "<new> New / <total> Total".
    private int sessionNewQsoCount = 0;
    // Built alongside workedCalls -- Settings/General's "Show DXCC, grid, and
    // worked-before status": DXCC entity names already in the log, keyed by
    // CtyDatabase.lookup()'s own entity_name.
    private final Set<String> workedCountries = new HashSet<>();
    // Main screen's Filtering tab (New/New-on-band/Continents criteria) -- a separate, richer
    // index than the three sets above, with per-band breakdowns and continent/zone tracking.
    private final WorkedIndex workedIndex = new WorkedIndex();
    private CtyDatabase ctyDatabase;
    private LotwUsers lotwUsers;

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(StationSettings.withAppFontScale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        StationSettings.applyDarkMode(this);
        super.onCreate(savedInstanceState);
        // Must run before bindViews(): a genuinely fresh launch (engine == null)
        // can auto-start Monitor from inside bindViews() (Settings > General >
        // "Monitor off at startup"), which needs engine to already exist.
        engine = new SlotCaptureEngine(this::onDecode, currentMode);
        rigManager = RigConnectionHolder.get(this);
        txEngine = new TxEngine(rigManager);
        autoReconnectRigIfNeeded();
        bindViews();
    }

    /**
     * Reconnects to the configured rig on a fresh process start without making the user go back
     * into Settings > Radio and tap Connect by hand every time -- RigConnectionHolder already
     * keeps a live connection across an Activity recreation within the same process, so this only
     * ever has anything to do right after a genuinely cold start (process death, device reboot,
     * app force-stopped). Prefers the exact USB device last successfully connected to
     * (StationSettings.setLastUsbDevice, set from here and from SettingsActivity's own Connect
     * button); falls back to "the only USB serial device present" when nothing's remembered yet or
     * it's no longer plugged in, same as a first-time setup would require picking by hand if more
     * than one candidate were present. Silent on failure/no match -- identical to a cold start with
     * no rig connected at all; Settings > Radio still shows and surfaces the real error if the user
     * goes looking.
     */
    private void autoReconnectRigIfNeeded() {
        if (rigManager.isConnected()) {
            return;
        }
        RigManager.ProtocolType protocolType = StationSettings.rigProtocolType(this);
        if (protocolType == null) {
            return;
        }
        List<RigManager.DeviceInfo> devices = rigManager.listAvailableDevices();
        if (devices.isEmpty()) {
            return;
        }
        int lastVendorId = StationSettings.lastUsbVendorId(this);
        int lastProductId = StationSettings.lastUsbProductId(this);
        UsbDevice target = null;
        for (RigManager.DeviceInfo info : devices) {
            if (info.device.getVendorId() == lastVendorId && info.device.getProductId() == lastProductId) {
                target = info.device;
                break;
            }
        }
        if (target == null && devices.size() == 1) {
            target = devices.get(0).device;
        }
        if (target == null) {
            return;
        }
        UsbDevice device = target;
        rigManager.connect(device, protocolType, StationSettings.serialConfig(this), StationSettings.hamlibModelId(this), new RigManager.ResultCallback<Void>() {
            @Override
            public void onResult(Void value) {
                StationSettings.setLastUsbDevice(MainActivity.this, device.getVendorId(), device.getProductId());
            }

            @Override
            public void onError(String message) {
            }
        });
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
        applyDecodedTextFont();
        applyAppFont(getWindow().getDecorView());
        renderBandActivity();
    }

    /**
     * Sees every touch on the Activity before any child view does, regardless of which widget
     * ends up handling it -- postpones Tune's open-ended watchdog (see
     * {@link TxEngine#resetWatchdog}) on any tap anywhere on screen, since that's direct evidence
     * the user is actually there watching, not away with the rig stuck keyed. Deliberately global
     * rather than attached to one specific view: the user shouldn't have to tap some particular
     * "I'm still here" button to get credit for being present.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN) {
            txEngine.resetWatchdog();
        }
        return super.dispatchTouchEvent(ev);
    }

    /** Builds/rebinds every view in activity_main.xml -- called once from onCreate, and again from onConfigurationChanged to pick up a rotation's resource-qualified layout (see that method's note). */
    private void bindViews() {
        setContentView(R.layout.activity_main);

        setUpMenuBar();

        bandActivityText = findViewById(R.id.bandActivityText);
        rxFrequencyText = findViewById(R.id.rxFrequencyText);
        statusBarText = findViewById(R.id.statusBarText);
        statusMode = findViewById(R.id.statusMode);
        statusLastTx = findViewById(R.id.statusLastTx);
        statusNDecodes = findViewById(R.id.statusNDecodes);
        statusDate = findViewById(R.id.statusDate);
        statusQsoCount = findViewById(R.id.statusQsoCount);
        statusAz = findViewById(R.id.statusAz);
        statusSlotTiming = findViewById(R.id.statusSlotTiming);
        statusWatchdog = findViewById(R.id.statusWatchdog);
        statusConfig = findViewById(R.id.statusConfig);
        updateStatusModeText();
        decodeCount = 0;
        statusNDecodes.setText("0");
        String configName = MultiSettings.currentName(this);
        if ("Default".equals(configName)) {
            statusConfig.setVisibility(View.GONE);
        } else {
            statusConfig.setVisibility(View.VISIBLE);
            statusConfig.setText(configName);
        }
        btnMonitor = findViewById(R.id.btnMonitor);
        pwrRow = findViewById(R.id.pwrRow);
        qsoControlsScroll = findViewById(R.id.qsoControlsScroll);
        btnLogQso = findViewById(R.id.btnLogQso);
        btnDecode = findViewById(R.id.btnDecode);
        btnEnableTx = findViewById(R.id.btnEnableTx);
        btnHaltTx = findViewById(R.id.btnHaltTx);
        btnTune = findViewById(R.id.btnTune);
        btnPounce = findViewById(R.id.btnPounce);
        btnCqOnly = findViewById(R.id.btnCqOnly);
        btnClrAvg = findViewById(R.id.btnClrAvg);
        pbBestSP = findViewById(R.id.pbBestSP);
        // Real app (on_cbCQonly_toggled): not persisted across restarts, so it always starts
        // unchecked here too -- a per-session filter, not a sticky preference.
        btnCqOnly.setOnCheckedChangeListener((button, checked) -> renderBandActivity());

        // Real app's cb_autoCallNext: unlike cbAutoCall (any qualifying new caller), Pounce
        // targets only the station already typed into DX Call, the instant it CQs or sends 73.
        btnPounce.setChecked(StationSettings.pounce(this));
        btnPounce.setOnCheckedChangeListener((button, checked) -> StationSettings.setPounce(this, checked));

        // Real app's ClrAvgButton/pbBestSP visibility: averaging-dependent and FT4/FT2-only
        // respectively. Neither has real backend behind it yet (no message-average accumulator,
        // no Fox/Hound), so both are present and correctly shown/hidden but inert on tap, same
        // "shape present, some wired, some not" precedent used throughout this port.
        btnClrAvg.setVisibility(StationSettings.menuFlag(this, "include_averaging", false) ? View.VISIBLE : View.GONE);
        pbBestSP.setVisibility("FT4".equals(currentMode) || "FT2".equals(currentMode) ? View.VISIBLE : View.GONE);
        dxCallEditText = findViewById(R.id.dxCallEditText);

        dxCallEditText.setText(StationSettings.dxCall(this));
        dxCallEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                StationSettings.setDxCall(MainActivity.this, s.toString());
                // A new DX Call means a fresh exchange -- the old report values would otherwise
                // keep showing in Tx3/Tx4 against a station they were never actually measured from.
                currentRptSent = "";
                currentRptRcvd = "";
                refreshTxMacroText();
                renderBandActivity();
                updateCallInfo(s.toString(), dxGridEditText.getText().toString());
            }
        });

        // Real app: dxGridEntry, a separate field next to dxCallEntry (see activity_main.xml's own
        // note there) -- feeds Call Info's Grid/Distance/Bearing and the status bar's azimuth.
        dxGridEditText = findViewById(R.id.dxGridEditText);
        dxGridEditText.setText(StationSettings.dxGrid(this));
        dxGridEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                StationSettings.setDxGrid(MainActivity.this, s.toString());
                updateCallInfo(dxCallEditText.getText().toString(), s.toString());
            }
        });

        setUpSpecialModeSpinner();
        setUpCallInfoPanel();
        updateCallInfo(dxCallEditText.getText().toString(), dxGridEditText.getText().toString());

        // Set before attaching the listener, same reasoning as btnMonitor just below.
        btnEnableTx.setChecked(txArmed);
        btnEnableTx.setOnCheckedChangeListener((button, checked) -> {
            txArmed = checked;
            // Real app's watchdog (update_watchdog_label()/tx_watchdog()) runs off a wall-clock
            // anchor independent of Enable Tx -- see refreshWatchdogLabel() -- so there is nothing
            // to arm/disarm here beyond aborting an in-progress Tx when disabled directly.
            if (!checked && txEngine.isTransmitting()) {
                txEngine.abort();
            }
        });
        btnHaltTx.setOnClickListener(v -> {
            txEngine.abort();
            Toast.makeText(this, "Tx halted", Toast.LENGTH_SHORT).show();
        });

        btnTune.setChecked(false); // Tune never persists across a rotation/relaunch, matching the real app
        btnTune.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                if (!btnEnableTx.isChecked()) {
                    btnEnableTx.setChecked(true); // Tune arms Tx itself, same as the real app -- no separate "enable first" step
                }
                // Settings/Audio's "Remember power settings by band": Tune -- apply
                // the band's remembered Tune power (typically lower, to protect the
                // antenna tuner/finals) before keying, same as the real app.
                if (rfPowerSlider != null && currentBand != null && StationSettings.rememberPowerTune(this)) {
                    int remembered = StationSettings.tunePowerForBand(this, currentBand.name());
                    if (remembered >= 0) {
                        setRfPowerPercentSilently(remembered);
                    }
                }
                statusBarText.setText("Tuning: " + currentRxFrequencyHz + " Hz");
                WaterfallData.get().setTransmitting(true);
                txEngine.setPreferredOutputDevice(findPreferredAudioOutputDevice());
                txEngine.setOutputChannel(StationSettings.audioOutputChannel(this));
                txEngine.startTune(currentRxFrequencyHz, StationSettings.txWatchdogMinutes(this), new TxEngine.TuneListener() {
                    @Override
                    public void onTuneFinished(boolean watchdogTriggered) {
                        statusBarText.setText(engine.isRunning() ? "Rx -- monitoring " + currentMode : "Idle");
                        btnTune.setChecked(false);
                        WaterfallData.get().setTransmitting(false);
                        restoreTransmitPowerAfterTune();
                        if (watchdogTriggered) {
                            Toast.makeText(MainActivity.this, "Tx watchdog: Tune stopped after " + StationSettings.txWatchdogMinutes(MainActivity.this) + " min", Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onTuneError(String reason) {
                        statusBarText.setText(engine.isRunning() ? "Rx -- monitoring " + currentMode : "Idle");
                        btnTune.setChecked(false);
                        WaterfallData.get().setTransmitting(false);
                        restoreTransmitPowerAfterTune();
                        Toast.makeText(MainActivity.this, "Tune failed: " + reason, Toast.LENGTH_LONG).show();
                    }
                });
            } else if (txEngine.isTransmitting()) {
                txEngine.abort();
                WaterfallData.get().setTransmitting(false);
                restoreTransmitPowerAfterTune();
            }
        });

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
        setUpFilteringTab();
        setUpAdvancedTab();
        setUpPrefixesTab();
        setUpStatesTab();
        setUpIgnoreTab();
        setUpAlertsTab();
        setUpOthersTab();
        setUpWsprControlsTab();
        updateControlsPageForMode();
        setUpWaterfallFeed();
        setUpBandSpinner();
        setUpRfPowerSlider();
        setUpAutomationRow();
        setUpRxTxFreqRow();
        applySwlMode(StationSettings.swlMode(this));
    }

    /**
     * Auto CQ / Auto Call / Hold Tx Freq / Tx even-1st (real app:
     * cbAutoCQ/cbAutoCall/cbHoldTxFreq/txFirstCheckBox). Auto CQ and Auto
     * Call are mutually exclusive, same as the real app's own
     * on_cbAutoCQ_toggled/on_cbAutoCall_toggled -- checking one unchecks
     * and disables the other. Hold Tx Freq and Tx even/1st are plain,
     * independent persisted checkboxes read elsewhere ({@link
     * #trackFrequencyOf}, {@link #sendTx}).
     */
    private void setUpAutomationRow() {
        CheckBox cbAutoCq = findViewById(R.id.cbAutoCq);
        CheckBox cbAutoCall = findViewById(R.id.cbAutoCall);
        CheckBox cbHoldTxFreq = findViewById(R.id.cbHoldTxFreq);
        CheckBox cbTxFirst = findViewById(R.id.cbTxFirst);

        cbAutoCq.setChecked(StationSettings.autoCq(this));
        cbAutoCall.setChecked(StationSettings.autoCall(this));
        cbAutoCall.setEnabled(!cbAutoCq.isChecked());
        cbAutoCq.setEnabled(!cbAutoCall.isChecked());
        cbHoldTxFreq.setChecked(StationSettings.holdTxFreq(this));
        cbTxFirst.setChecked(StationSettings.txFirst(this));

        cbAutoCq.setOnCheckedChangeListener((button, checked) -> {
            StationSettings.setAutoCq(this, checked);
            cbAutoCall.setEnabled(!checked);
            if (checked) {
                cbAutoCall.setChecked(false);
                maybeAutoCq();
            }
        });
        cbAutoCall.setOnCheckedChangeListener((button, checked) -> {
            StationSettings.setAutoCall(this, checked);
            cbAutoCq.setEnabled(!checked);
            if (checked) {
                cbAutoCq.setChecked(false);
            }
        });
        cbHoldTxFreq.setOnCheckedChangeListener((button, checked) ->
                StationSettings.setHoldTxFreq(this, checked));
        cbTxFirst.setOnCheckedChangeListener((button, checked) ->
                StationSettings.setTxFirst(this, checked));
    }

    /**
     * RF Pwr (no direct real-app equivalent -- WSJT-X itself has no Tx-power
     * UI; this is the manual control Settings/Audio's "Remember power
     * settings by band" needs something to actually remember). Hamlib-only:
     * {@link RigManager#setPowerPercentAsync}, {@code RIG_LEVEL_RFPOWER} --
     * the hand-rolled Yaesu/Kenwood CAT dialects have no power-level command
     * at all, so dragging this without a Hamlib rig connected just surfaces
     * an error Toast, same "can't, and says so" treatment as other
     * rig-dependent controls.
     */
    private void setUpRfPowerSlider() {
        rfPowerSlider = findViewById(R.id.rfPowerSlider);
        rfPowerText = findViewById(R.id.rfPowerText);

        int stored = StationSettings.rfPowerPercent(this);
        suppressRfPowerCallback = true;
        rfPowerSlider.setProgress(stored);
        suppressRfPowerCallback = false;
        rfPowerText.setText(stored + "%");

        rfPowerSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                rfPowerText.setText(progress + "%");
                if (!fromUser || suppressRfPowerCallback) {
                    return;
                }
                applyRfPowerPercent(progress, true);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
    }

    /**
     * Sends a power level to the rig (no-op Toast if none connected/Hamlib
     * doesn't support it for this backend), persists it as the slider's own
     * last position, and -- Settings/Audio's "Remember power settings by
     * band" -- remembers it per-band for whichever of Transmit/Tune is
     * currently in effect (Tune while {@code btnTune} is checked, Transmit
     * otherwise), same split the real app's own two separate checkboxes
     * imply.
     */
    private void applyRfPowerPercent(int percent, boolean rememberByBand) {
        StationSettings.setRfPowerPercent(this, percent);
        // The real, always-working RF power control: scales the synthesized Tx tone/waveform's
        // own amplitude (the audio drive level fed to the radio), confirmed as the mechanism that
        // actually matters -- the user's own prior workaround was reaching for the phone's
        // hardware volume buttons to do exactly this, since neither hand-rolled CAT dialect below
        // implements a power-level command at all, and even a connected Hamlib backend may not
        // (e.g. the mcHF's own backend only supports RIG_LEVEL_BAND_SELECT).
        txEngine.setPowerPercent(percent);
        if (rigManager.isConnected()) {
            // Best-effort CAT power-level command too, for any rig/backend where it does exist --
            // no Toast on failure since that's the expected case for most of this port's
            // configurations and would otherwise read as "the slider didn't work" when it did
            // (via the audio-drive path above).
            rigManager.setPowerPercentAsync(percent, new RigManager.ResultCallback<Void>() {
                @Override
                public void onResult(Void value) {
                }

                @Override
                public void onError(String message) {
                }
            });
        }
        if (rememberByBand && currentBand != null) {
            if (btnTune.isChecked()) {
                if (StationSettings.rememberPowerTune(this)) {
                    StationSettings.setTunePowerForBand(this, currentBand.name(), percent);
                }
            } else if (StationSettings.rememberPowerTransmit(this)) {
                StationSettings.setTxPowerForBand(this, currentBand.name(), percent);
            }
        }
    }

    /** Programmatically moves the slider (Band change / Tune start-stop restores) without re-triggering {@link #applyRfPowerPercent}'s own per-band bookkeeping -- the caller already knows which band/mode this value belongs to. */
    private void setRfPowerPercentSilently(int percent) {
        suppressRfPowerCallback = true;
        rfPowerSlider.setProgress(percent);
        suppressRfPowerCallback = false;
        rfPowerText.setText(percent + "%");
        applyRfPowerPercent(percent, false);
    }

    /** Hands Tx power back to the band's remembered Transmit level (or just leaves the Tune level in place if nothing's remembered/enabled) once Tune stops, same "give the knob back" behavior the real app's own two separate Transmit/Tune memories imply. */
    private void restoreTransmitPowerAfterTune() {
        if (rfPowerSlider == null || currentBand == null || !StationSettings.rememberPowerTransmit(this)) {
            return;
        }
        int remembered = StationSettings.txPowerForBand(this, currentBand.name());
        if (remembered >= 0) {
            setRfPowerPercentSilently(remembered);
        }
    }

    /**
     * Band (real app: ui->bandComboBox): picks the standard FT8/FT4 calling
     * frequency for the chosen band. Retunes the rig via CAT when one's
     * connected (audio-only otherwise -- this port has no rig dial frequency
     * of its own to fall back on, same "proceed without a rig" treatment
     * {@link RigManager#setPttForTx} already uses), clears stale decodes
     * from whatever band was previously selected, and tags the Band field
     * for ADIF logging.
     */
    private void setUpBandSpinner() {
        bandSpinner = findViewById(R.id.bandSpinner);
        bandDialFreqText = findViewById(R.id.bandDialFreqText);
        readFreqStatus = findViewById(R.id.readFreqStatus);
        bandUtcClockText = findViewById(R.id.bandUtcClockText);
        readFreqStatus.setOnClickListener(v -> refreshReadFreqStatus());
        refreshReadFreqStatus();
        startUtcClock();

        List<String> labels = new ArrayList<>();
        labels.add("--");
        for (Band band : Band.all()) {
            labels.add(band.label);
        }
        bandSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));

        String storedBand = StationSettings.lastBand(this);
        int initialPosition = 0;
        if (!storedBand.isEmpty()) {
            for (int i = 0; i < Band.all().length; i++) {
                if (Band.all()[i].name().equals(storedBand)) {
                    initialPosition = i + 1; // +1 for the leading "--"
                    currentBand = Band.all()[i];
                    break;
                }
            }
        }
        bandSpinner.setSelection(initialPosition, false);
        updateBandDialFreqText();
        // setSelection() above restores currentBand/the spinner's displayed position but,
        // same as any programmatic setSelection() before a listener is attached, never fires
        // onItemSelected -- so without this, a restored band (from a previous session) never
        // gets pushed to the rig at all: the app shows the right band, the rig stays wherever
        // it physically was, and they silently disagree until the user re-picks a *different*
        // band (re-picking the same one doesn't fire the listener either). Caught live: app
        // showed 17m, the radio was still sitting on 20m.
        retuneRigForBand(currentBand);

        bandSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                currentBand = position == 0 ? null : Band.all()[position - 1];
                StationSettings.setLastBand(MainActivity.this, currentBand == null ? "" : currentBand.name());
                updateBandDialFreqText();
                retuneRigForBand(currentBand);
                if (currentBand == null) {
                    return;
                }
                // Stale: last band's decodes don't belong to this one.
                bandActivityDecodes.clear();
                bandActivityText.setText("");
                rxFrequencyText.setText("");
                if (StationSettings.waterfallClearOnBandChange(MainActivity.this)) {
                    WaterfallData.get().clearHistory();
                }

                if (rfPowerSlider != null && StationSettings.rememberPowerTransmit(MainActivity.this)) {
                    int remembered = StationSettings.txPowerForBand(MainActivity.this, currentBand.name());
                    if (remembered >= 0) {
                        setRfPowerPercentSilently(remembered);
                    }
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    /** Retunes a connected rig to match the given band (no-op if none/not connected). Shared by
     * both an explicit spinner pick and the startup restore of a previous session's band. */
    private void retuneRigForBand(Band band) {
        if (band == null || !rigManager.isConnected()) {
            return;
        }
        long dialHz = band.dialHzFor(currentMode);
        rigManager.setFrequencyAsync(dialHz, new RigManager.ResultCallback<Void>() {
            @Override
            public void onResult(Void value) {
                applyConfiguredRigMode();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(MainActivity.this, "Band retune failed: " + message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** Settings > Radio's Mode setting (None/USB/Data-Pkt) -- a no-op unless the user has
     * actually picked a mode to force. Reasserted alongside every retune (same places that call
     * {@link #retuneRigForBand}), not just once at connect time, so it stays correct across a
     * reconnect or a mode the rig's own front panel drifted away from. */
    private void applyConfiguredRigMode() {
        int modeSetting = StationSettings.rigModeSetting(this);
        if (modeSetting == StationSettings.RIG_MODE_SETTING_NONE) {
            return;
        }
        String mode = modeSetting == StationSettings.RIG_MODE_SETTING_DATA_PKT ? "DATA_PKT" : "USB";
        rigManager.setModeAsync(mode, new RigManager.ResultCallback<Void>() {
            @Override
            public void onResult(Void value) {
            }

            @Override
            public void onError(String message) {
                Toast.makeText(MainActivity.this, "Mode set failed: " + message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateBandDialFreqText() {
        if (currentBand == null) {
            bandDialFreqText.setText("");
        } else {
            long hz = currentBand.dialHzFor(currentMode);
            bandDialFreqText.setText(String.format(Locale.US, "%,.3f MHz", hz / 1_000_000.0));
        }
    }

    /**
     * Real app's readFreq: a rig-control-health dot (white "?"/green "ok"/orange "warning"/
     * red "error", QPushButton[state=...] in mainwindow.ui's stylesheet) that also re-reads the
     * dial frequency on click. This port has no per-command CAT health tracking to drive four
     * states from, so it's simplified to two (green when a rig is connected, white otherwise);
     * tapping it just re-checks RigManager's current connection state.
     */
    private void refreshReadFreqStatus() {
        readFreqStatus.setBackgroundResource(
                rigManager.isConnected() ? R.drawable.status_dot_ok : R.drawable.status_dot_default);
    }

    /** Real app's watchdog(): wd_limit > 0 in a mode other than WSPR/FST4W. */
    private boolean watchdogEnabled() {
        return StationSettings.txWatchdogMinutes(this) > 0
                && !"WSPR".equals(currentMode) && !"FST4W".equals(currentMode);
    }

    /**
     * Real app's status bar watchdog_label, driven by update_watchdog_label()/guiUpdate(): a
     * continuously-running "WD:Ns"/"WD:Mm"/"WD:MmSSs" countdown, visible any time a nonzero Tx
     * watchdog is configured in Settings -- independent of whether Enable Tx is checked, since
     * the real feature is an "unattended operation" timeout, not a per-transmission guard. Hidden
     * entirely when no watchdog is configured (or in WSPR/FST4W), matching wd_limit <= 0. Ticks
     * from {@link #watchdogAnchorMillis}, reset by {@code btnWdReset} or on expiry, same as the
     * real app's m_watchdogAnchorUtc reset by pb_WDReset or tx_watchdog(true).
     */
    private void refreshWatchdogLabel() {
        if (!watchdogEnabled()) {
            statusWatchdog.setVisibility(View.GONE);
            watchdogAnchorMillis = 0;
            return;
        }
        long now = System.currentTimeMillis();
        if (watchdogAnchorMillis <= 0) {
            watchdogAnchorMillis = now;
        }
        double wdLimitMinutes = StationSettings.txWatchdogMinutes(this);
        double idleMinutes = Math.min(wdLimitMinutes, (now - watchdogAnchorMillis) / 60000.0);
        long remainingSeconds = Math.round((wdLimitMinutes - idleMinutes) * 60.0);
        String text;
        if (remainingSeconds < 60) {
            text = "WD:" + remainingSeconds + "s";
        } else {
            long minutes = remainingSeconds / 60;
            long seconds = remainingSeconds % 60;
            text = seconds == 0 ? "WD:" + minutes + "m" : String.format(Locale.US, "WD:%dm%02ds", minutes, seconds);
        }
        statusWatchdog.setText(text);
        statusWatchdog.setVisibility(View.VISIBLE);

        if (idleMinutes >= wdLimitMinutes) {
            // Real app's tx_watchdog(true): disable Tx if armed, then reset the anchor.
            if (btnEnableTx.isChecked()) {
                btnEnableTx.setChecked(false);
                Toast.makeText(this, "Tx watchdog: auto-disabled Tx after " + (int) wdLimitMinutes + " min", Toast.LENGTH_LONG).show();
            }
            watchdogAnchorMillis = now;
        }
    }

    /**
     * Real app's status bar progressBar: seconds elapsed in the current Tx/Rx period out of the
     * period's length (e.g. "7/15" for FT8), green while just receiving and red while
     * transmitting -- see status_bar.xml's own comment for why this is a plain text readout
     * instead of an actual ProgressBar. Matches 0 (and the real app's own progressBar.setValue(0)
     * fallback) whenever Monitor is off.
     */
    private void refreshSlotTiming() {
        double period = SlotTiming.periodSecondsForMode(currentMode);
        boolean active = engine.isRunning() || txEngine.isTransmitting();
        int isec = active ? (int) (System.currentTimeMillis() / 1000 % (long) period) : 0;
        statusSlotTiming.setText(isec + "/" + (int) period);
        statusSlotTiming.setBackgroundColor(txEngine.isTransmitting() ? 0xFFFF0000 : 0xFF00AA00);
    }

    /** Real app's labUTC: a running UTC clock next to the dial frequency readout, not a port invention. */
    private void startUtcClock() {
        SimpleDateFormat utcFormat = new SimpleDateFormat("HH:mm:ss", Locale.US);
        utcFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        Runnable ticker = new Runnable() {
            @Override
            public void run() {
                bandUtcClockText.setText(utcFormat.format(new Date()));
                refreshWatchdogLabel();
                refreshSlotTiming();
                utcClockHandler.postDelayed(this, 1000L);
            }
        };
        utcClockHandler.post(ticker);
    }

    /**
     * View > Waterfall: feeds {@link WaterfallData} (the process-wide store
     * {@link WaterfallActivity} actually displays -- a separate full-screen
     * tool for picking a clear frequency, not the main display, same as the
     * real app's own WideGraph window) and relays its tap-to-pick-a-
     * frequency callback back into this screen's Rx frequency, same job the
     * waterfall always did, just now from its own screen.
     */
    private void setUpWaterfallFeed() {
        WaterfallData.get().configure(3000.0);
        WaterfallData.get().setNAvg(StationSettings.waterfallNAvg(this));
        updateWaterfallFreqLabel();

        WaterfallData.get().setFrequencySelectedListener(freqHz -> {
            if (txEngine.isTransmitting() && !StationSettings.txQsyAllowed(this)) {
                Toast.makeText(this, "Tx frequency changes are blocked while transmitting", Toast.LENGTH_SHORT).show();
                return;
            }
            currentRxFrequencyHz = freqHz;
            updateWaterfallFreqLabel();
            engine.setSingleDecode(StationSettings.singleDecode(this), currentRxFrequencyHz);
        });

        engine.setWaterfallListener(db -> WaterfallData.get().pushRow(db));
        engine.setSingleDecode(StationSettings.singleDecode(this), currentRxFrequencyHz);
    }

    private void updateWaterfallFreqLabel() {
        WaterfallData.get().setRxFreqHz(currentRxFrequencyHz);
        WaterfallData.get().setTxFreqHz(currentRxFrequencyHz);
        if (rxFreqEditText != null) {
            suppressRxTxFreqCallback = true;
            rxFreqEditText.setText(String.valueOf(currentRxFrequencyHz));
            txFreqEditText.setText(String.valueOf(currentRxFrequencyHz));
            suppressRxTxFreqCallback = false;
        }
    }

    /**
     * Real app's L_Right_Controls_Middle: RxFreqSpinBox/pbT2R/pbR2T/TxFreqSpinBox/pb_FreeFreq,
     * sitting directly under the Tx1-6 grid -- see rxtx_freq_row.xml's own comment for why
     * Rx/Tx are a single mirrored value here rather than the real app's independently split
     * audio offsets.
     */
    private void setUpRxTxFreqRow() {
        rxFreqEditText = findViewById(R.id.rxFreqEditText);
        txFreqEditText = findViewById(R.id.txFreqEditText);
        Button btnT2R = findViewById(R.id.btnT2R);
        Button btnR2T = findViewById(R.id.btnR2T);
        Button btnFreeFreq = findViewById(R.id.btnFreeFreq);
        Button btnWdReset = findViewById(R.id.btnWdReset);

        updateWaterfallFreqLabel(); // seeds both fields with the current frequency

        rxFreqEditText.addTextChangedListener(new SimpleTextWatcher(text -> {
            if (suppressRxTxFreqCallback) {
                return;
            }
            try {
                currentRxFrequencyHz = Integer.parseInt(text.trim());
            } catch (NumberFormatException e) {
                return;
            }
            updateWaterfallFreqLabel();
            engine.setSingleDecode(StationSettings.singleDecode(this), currentRxFrequencyHz);
        }));

        btnT2R.setOnClickListener(v -> rxFreqEditText.setText(txFreqEditText.getText().toString()));
        btnR2T.setOnClickListener(v -> txFreqEditText.setText(rxFreqEditText.getText().toString()));

        btnFreeFreq.setOnClickListener(v ->
                Toast.makeText(this, "Auto clear-frequency picking isn't implemented yet", Toast.LENGTH_SHORT).show());

        // Real app's pb_WDReset: resets m_watchdogAnchorUtc to now, restarting the idle-minutes
        // countdown from the configured limit -- independent of whether Enable Tx is checked.
        btnWdReset.setOnClickListener(v -> {
            watchdogAnchorMillis = System.currentTimeMillis();
            refreshWatchdogLabel();
            Toast.makeText(this, "Tx watchdog reset", Toast.LENGTH_SHORT).show();
        });
    }

    /**
     * View > Mini lives here as an always-reachable bottom checkbox, mirroring cbMini in the real
     * mainwindow.ui.
     */
    private void setUpMenusAndMiniCheckboxes() {
        CheckBox cbMini = findViewById(R.id.cbMini);

        // Mini isn't persisted in the real app either -- it always starts unchecked.
        cbMini.setOnCheckedChangeListener((button, checked) -> applyMiniMode(checked));

        // Real app's own cbMenus (F11, default checked): hides/shows the menu bar itself.
        CheckBox cbMenus = findViewById(R.id.cbMenus);
        View menuBarScroll = findViewById(R.id.menuBarScroll);
        cbMenus.setChecked(true);
        cbMenus.setOnCheckedChangeListener((button, checked) ->
                menuBarScroll.setVisibility(checked ? View.VISIBLE : View.GONE));

        // Real app: cb_filtering (master on/off for the New/WorkedB4/CQ/DX/My-Call highlight
        // colors renderDecodeList applies) lives in rxtx_freq_row.xml, not inside the Filtering
        // tab -- see that file's own note (confirmed live against the real app on the Quadra).
        CheckBox cbFiltering = findViewById(R.id.cbFiltering);
        cbFiltering.setChecked(StationSettings.filteringEnabled(this));
        cbFiltering.setOnCheckedChangeListener((button, checked) -> {
            StationSettings.setFilteringEnabled(this, checked);
            renderBandActivity();
        });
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
        applyDecodedTextFont();
        applyAppFont(getWindow().getDecorView());
        refreshWorkedIndex(); // picks up a wsjtx_log.adi pushed onto the phone while this app was backgrounded
        renderBandActivity();
        applySwlMode(StationSettings.swlMode(this)); // picks up a Switch To/Clone Into/Reset from Configurations
        engine.setSingleDecode(StationSettings.singleDecode(this), currentRxFrequencyHz); // picks up a Settings/General change
        // Picks up a rig just connected in Settings > Radio while this screen was backgrounded --
        // otherwise the app can sit on one band while the rig, having never been told, sits on
        // whatever it physically was on before (the bug this retune call exists to close).
        retuneRigForBand(currentBand);
        updateStatusModeText(); // picks up a Special operating activity change made in Settings > Advanced
        refreshSpecialModeSpinnerSelection();
    }

    /** Real app's ui->labDXped: shows the active contest's name next to the mode once Settings > Advanced's Special operating activity is set to a Cabrillo contest type, or "Fox"/"Hound" for those two. */
    private void updateStatusModeText() {
        SpecialOperatingActivity specialOp = SpecialOperatingActivity.fromOrdinal(StationSettings.specialOp(this));
        statusMode.setText(specialOp == SpecialOperatingActivity.NONE ? currentMode
                : currentMode + " (" + specialOp.label + ")");
    }

    private void refreshWorkedIndex() {
        // Always re-fetch (not just lazily once): Settings/Colors' "Download Latest CTY.dat" drops
        // CtyDatabase's own singleton after a successful download so the next get() re-parses the
        // fresh file -- onResume (which calls this) is exactly when a just-downloaded file needs
        // to actually take effect in an already-running session.
        ctyDatabase = CtyDatabase.get(this);
        if (lotwUsers == null) {
            lotwUsers = LotwUsers.get(this);
        }
        workedCalls.clear();
        workedGrids.clear();
        workedCountries.clear();
        workedIndex.clear();
        List<AdifLog.Qso> qsos = AdifLog.readAll(this);
        for (AdifLog.Qso qso : qsos) {
            workedCalls.add(qso.call);
            if (!qso.grid.isEmpty()) {
                workedGrids.add(qso.grid);
            }
            CtyDatabase.Record record = ctyDatabase.lookup(qso.call);
            if (!record.entityName.isEmpty()) {
                workedCountries.add(record.entityName);
            }
            workedIndex.add(qso.call, qso.grid, record, qso.band, qso.mode);
        }
        if (statusQsoCount != null) {
            statusQsoCount.setText(sessionNewQsoCount + " New / " + qsos.size() + " Total");
        }
        if (dxCallEditText != null && dxGridEditText != null) {
            updateCallInfo(dxCallEditText.getText().toString(), dxGridEditText.getText().toString());
        }
    }

    // Real app's logqso.cpp prop_modes list, id/name pairs, first entry blank (no prop mode logged).
    private static final String[][] PROP_MODES = {
            {"", ""}, {"AS", "Aircraft scatter"}, {"AUE", "Aurora-E"}, {"AUR", "Aurora"},
            {"BS", "Back scatter"}, {"ECH", "Echolink"}, {"EME", "Earth-moon-earth"},
            {"ES", "Sporadic E"}, {"F2", "F2 Reflection"}, {"FAI", "Field aligned irregularities"},
            {"INTERNET", "Internet-assisted"}, {"ION", "Ionoscatter"}, {"IRL", "IRLP"},
            {"MS", "Meteor scatter"}, {"RPT", "Non-satellite repeater or transponder"},
            {"RS", "Rain scatter"}, {"SAT", "Satellite"}, {"TEP", "Trans-equatorial"},
            {"TR", "Tropospheric ducting"},
    };

    /**
     * Main screen's Log QSO button: real logqso.ui field set (see LogQSO::initLogQSO/accept).
     * Start/End default to "now" rather than the decode sequence's actual QSO start/end, since
     * this port has no QSO-automation state tracking those moments to prefill from -- editable
     * via the same date+time pickers either way, same as the real app's QDateTimeEdit widgets.
     */
    private void showLogQsoDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_log_qso, null);
        EditText callInput = view.findViewById(R.id.logQsoCall);
        EditText gridInput = view.findViewById(R.id.logQsoGrid);
        EditText rstSentInput = view.findViewById(R.id.logQsoRstSent);
        EditText rstRcvdInput = view.findViewById(R.id.logQsoRstRcvd);
        EditText modeInput = view.findViewById(R.id.logQsoMode);
        EditText bandInput = view.findViewById(R.id.logQsoBand);
        EditText nameInput = view.findViewById(R.id.logQsoName);
        EditText txPowerInput = view.findViewById(R.id.logQsoTxPower);
        CheckBox retainTxPower = view.findViewById(R.id.logQsoRetainTxPower);
        EditText commentsInput = view.findViewById(R.id.logQsoComments);
        CheckBox retainComments = view.findViewById(R.id.logQsoRetainComments);
        EditText operatorInput = view.findViewById(R.id.logQsoOperator);
        EditText exchSentInput = view.findViewById(R.id.logQsoExchSent);
        EditText exchRcvdInput = view.findViewById(R.id.logQsoExchRcvd);
        Spinner propModeSpinner = view.findViewById(R.id.logQsoPropMode);
        CheckBox retainPropMode = view.findViewById(R.id.logQsoRetainPropMode);
        Button startButton = view.findViewById(R.id.logQsoStartDateTime);
        Button endButton = view.findViewById(R.id.logQsoEndDateTime);

        callInput.setText(dxCallEditText.getText().toString().trim().toUpperCase(Locale.US));
        gridInput.setText(dxGridEditText.getText().toString().trim().toUpperCase(Locale.US));
        modeInput.setText(currentMode);
        bandInput.setText(currentBand == null ? "" : currentBand.adifBand());
        nameInput.setText("");
        operatorInput.setText(StationSettings.opCall(this));

        // Real app (mainwindow.cpp's on_logQSOButton_clicked): NA_VHF/WW_DIGI/ARRL_DIGI/Q65_PILEUP
        // all auto-fill the sent exchange with our own 4-character grid before the dialog opens --
        // the other contest types' auto-fill comes from parsing the decoded message's own exchange
        // text, which this port's decode engine has no contest-exchange awareness to do.
        SpecialOperatingActivity specialOp = SpecialOperatingActivity.fromOrdinal(StationSettings.specialOp(this));
        if (exchSentInput.getText().length() == 0
                && (specialOp == SpecialOperatingActivity.NA_VHF || specialOp == SpecialOperatingActivity.WW_DIGI
                || specialOp == SpecialOperatingActivity.ARRL_DIGI || specialOp == SpecialOperatingActivity.Q65_PILEUP)) {
            String myGrid = StationSettings.myGrid(this);
            exchSentInput.setText(myGrid.length() >= 4 ? myGrid.substring(0, 4) : myGrid);
        }

        retainTxPower.setChecked(StationSettings.logQsoRetainTxPower(this));
        txPowerInput.setText(retainTxPower.isChecked() ? StationSettings.logQsoTxPower(this) : "");

        retainComments.setChecked(StationSettings.logQsoRetainComments(this));
        // Real app's on_logQSOButton_clicked: auto-fills RST Sent/Rcvd from the live exchange
        // (m_rptSent/m_rptRcvd) tracked by maybeTrackExchangeReport -- still editable here, same as
        // the real dialog, in case the operator needs to correct it.
        rstSentInput.setText(currentRptSent);
        rstRcvdInput.setText(currentRptRcvd);
        if (StationSettings.reportInComments(this)) {
            String t = currentMode;
            if (!currentRptSent.isEmpty()) t += "  Sent: " + currentRptSent;
            if (!currentRptRcvd.isEmpty()) t += "  Rcvd: " + currentRptRcvd;
            commentsInput.setText(t);
        } else {
            commentsInput.setText(retainComments.isChecked() ? StationSettings.logQsoComments(this) : "");
        }

        ArrayAdapter<String> propAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item);
        propAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        for (String[] mode : PROP_MODES) {
            propAdapter.add(mode[1]);
        }
        propModeSpinner.setAdapter(propAdapter);
        retainPropMode.setChecked(StationSettings.logQsoRetainPropMode(this));
        if (retainPropMode.isChecked()) {
            String retained = StationSettings.logQsoPropMode(this);
            for (int i = 0; i < PROP_MODES.length; i++) {
                if (PROP_MODES[i][0].equals(retained)) {
                    propModeSpinner.setSelection(i);
                    break;
                }
            }
        } else {
            propModeSpinner.setSelection(0);
        }

        java.util.Calendar startCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        java.util.Calendar endCal = (java.util.Calendar) startCal.clone();
        java.text.SimpleDateFormat displayFormat = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US);
        displayFormat.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        startButton.setText(displayFormat.format(startCal.getTime()));
        endButton.setText(displayFormat.format(endCal.getTime()));
        startButton.setOnClickListener(v -> pickDateTime(startCal, () -> startButton.setText(displayFormat.format(startCal.getTime()))));
        endButton.setOnClickListener(v -> pickDateTime(endCal, () -> endButton.setText(displayFormat.format(endCal.getTime()))));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Log QSO (" + currentMode + ")")
                .setView(view)
                .setPositiveButton("OK", null)
                .setNegativeButton("Cancel", null)
                .create();
        // Real app (logqso.cpp's accept()): a failed validation calls show() to re-display the
        // still-open dialog rather than closing it -- AlertDialog's own default positive-button
        // behavior always dismisses regardless of what the handler does, so the button's click
        // listener is overridden here (after show()) to only dismiss on an actual success path.
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    String call = sanitizeForLog(callInput.getText().toString().trim().toUpperCase(Locale.US));
                    if (call.isEmpty()) {
                        Toast.makeText(this, "Call is required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String grid = sanitizeForLog(gridInput.getText().toString().trim().toUpperCase(Locale.US));
                    String mode = sanitizeForLog(modeInput.getText().toString().trim());
                    String band = sanitizeForLog(bandInput.getText().toString().trim());
                    String rstSent = sanitizeForLog(rstSentInput.getText().toString().trim());
                    String rstRcvd = sanitizeForLog(rstRcvdInput.getText().toString().trim());
                    String name = sanitizeForLog(nameInput.getText().toString().trim());
                    String txPower = sanitizeForLog(txPowerInput.getText().toString().trim());
                    String comments = sanitizeForLog(commentsInput.getText().toString().trim());
                    String operatorCall = sanitizeForLog(operatorInput.getText().toString().trim());
                    String exchSent = sanitizeForLog(exchSentInput.getText().toString().trim());
                    String exchRcvd = sanitizeForLog(exchRcvdInput.getText().toString().trim());
                    int propIndex = propModeSpinner.getSelectedItemPosition();
                    String propMode = propIndex >= 0 ? PROP_MODES[propIndex][0] : "";

                    // Real app (mainwindow.cpp's on_logQSOButton_clicked): NA_VHF/WW_DIGI use the
                    // received exchange itself as the logged grid, overriding whatever grid was decoded.
                    if ((specialOp == SpecialOperatingActivity.NA_VHF || specialOp == SpecialOperatingActivity.WW_DIGI)
                            && !exchRcvd.isEmpty()) {
                        grid = exchRcvd;
                    }
                    // Real app: RTTY (FT Roundup) derives the logged signal report from the first
                    // word of the exchange whenever the current report doesn't already match it.
                    if (specialOp == SpecialOperatingActivity.RTTY && !exchSent.isEmpty() && !exchRcvd.isEmpty()) {
                        String sentFirstWord = exchSent.split("\\s+")[0];
                        String rcvdFirstWord = exchRcvd.split("\\s+")[0];
                        if (rstSent.isEmpty() || !exchSent.contains(rstSent + " ")) {
                            rstSent = sentFirstWord;
                        }
                        if (rstRcvd.isEmpty() || !exchRcvd.contains(rstRcvd + " ")) {
                            rstRcvd = rcvdFirstWord;
                        }
                    }

                    // Real app (logqso.cpp's accept()): every contest type except NONE/FOX/HOUND
                    // requires a non-empty exchange and gets logged to the separate Cabrillo contest
                    // log; failing either check aborts the whole QSO (nothing is logged to ADIF
                    // either), matching the real dialog exactly.
                    if (specialOp.isCabrilloContest()) {
                        if (exchSent.isEmpty() || exchRcvd.isEmpty()) {
                            Toast.makeText(this, "Check exchange sent and received", Toast.LENGTH_LONG).show();
                            return;
                        }
                        boolean added;
                        try {
                            added = CabrilloLog.addQso(this, currentBand == null ? 0L : currentBand.dialHzFor(currentMode),
                                    mode, endCal.getTimeInMillis() / 1000L, call, exchSent, exchRcvd, band);
                        } catch (RuntimeException e) {
                            Toast.makeText(this, "Failed to record QSO: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!added) {
                            Toast.makeText(this, "Check all fields", Toast.LENGTH_LONG).show();
                            return;
                        }
                    }

                    StationSettings.setLogQsoRetainTxPower(this, retainTxPower.isChecked());
                    StationSettings.setLogQsoTxPower(this, txPower);
                    StationSettings.setLogQsoRetainComments(this, retainComments.isChecked());
                    StationSettings.setLogQsoComments(this, comments);
                    StationSettings.setLogQsoRetainPropMode(this, retainPropMode.isChecked());
                    StationSettings.setLogQsoPropMode(this, propMode);

                    AdifLog.append(this, call, grid, mode, band, rstSent, rstRcvd,
                            StationSettings.myCall(this), StationSettings.myGrid(this),
                            startCal.getTime(), endCal.getTime(), name, txPower, comments,
                            operatorCall, propMode, exchSent, exchRcvd);
                    sessionNewQsoCount++;
                    refreshWorkedIndex();
                    renderBandActivity();
                    Toast.makeText(this, "Logged " + call, Toast.LENGTH_SHORT).show();
                    // A logged QSO is a finished exchange -- clear the tracked report so Tx3/Tx4
                    // don't keep showing this call's old values if the operator starts a new one.
                    currentRptSent = "";
                    currentRptRcvd = "";
                    refreshTxMacroText();
                    dialog.dismiss();
        }));
        dialog.show();
    }

    /** Real app's LogQSO::accept(): strips control characters so a decoded/pasted newline can't inject a spurious ADIF record. */
    private static String sanitizeForLog(String s) {
        return s.replaceAll("[\\x00-\\x1F\\x7F]", "");
    }

    /** Chained DatePickerDialog -> TimePickerDialog, UTC, standing in for the real app's single QDateTimeEdit widget. */
    private void pickDateTime(java.util.Calendar calendar, Runnable onChanged) {
        new DatePickerDialog(this, (view, year, month, day) -> {
            calendar.set(java.util.Calendar.YEAR, year);
            calendar.set(java.util.Calendar.MONTH, month);
            calendar.set(java.util.Calendar.DAY_OF_MONTH, day);
            new TimePickerDialog(this, (timeView, hour, minute) -> {
                calendar.set(java.util.Calendar.HOUR_OF_DAY, hour);
                calendar.set(java.util.Calendar.MINUTE, minute);
                calendar.set(java.util.Calendar.SECOND, 0);
                onChanged.run();
            }, calendar.get(java.util.Calendar.HOUR_OF_DAY), calendar.get(java.util.Calendar.MINUTE), true).show();
        }, calendar.get(java.util.Calendar.YEAR), calendar.get(java.util.Calendar.MONTH), calendar.get(java.util.Calendar.DAY_OF_MONTH)).show();
    }

    /** Real app's decoded_text_font_push_button result ("WSJT-X Decoded Text Font Chooser"'s
     * family/style/size/Effects), applied to Band Activity/Rx Frequency. Strikeout/Underline are
     * genuinely honored by Qt's own text layout for any widget using that QFont, so they're
     * applied here as real TextView paint flags, not left as decorative checkboxes. */
    private void applyDecodedTextFont() {
        float sizeSp = StationSettings.decodedTextSizeSp(this);
        int style = (StationSettings.decodedTextBold(this) ? Typeface.BOLD : Typeface.NORMAL)
                | (StationSettings.decodedTextItalic(this) ? Typeface.ITALIC : Typeface.NORMAL);
        Typeface typeface = Typeface.create(StationSettings.decodedTextFontFamily(this), style);
        int paintFlags = bandActivityText.getPaintFlags()
                & ~(Paint.STRIKE_THRU_TEXT_FLAG | Paint.UNDERLINE_TEXT_FLAG);
        if (StationSettings.decodedTextStrikeout(this)) {
            paintFlags |= Paint.STRIKE_THRU_TEXT_FLAG;
        }
        if (StationSettings.decodedTextUnderline(this)) {
            paintFlags |= Paint.UNDERLINE_TEXT_FLAG;
        }
        bandActivityText.setTextSize(sizeSp);
        bandActivityText.setTypeface(typeface, style);
        bandActivityText.setPaintFlags(paintFlags);
        rxFrequencyText.setTextSize(sizeSp);
        rxFrequencyText.setTypeface(typeface, style);
        rxFrequencyText.setPaintFlags(paintFlags);
    }

    /** Real app's set_application_font(): Qt applies the chosen QFont to literally every widget.
     * Band Activity/Rx Frequency are skipped: they have their own Decoded Text Font and must not
     * be overridden by this. See {@link StationSettings#applyAppFont} for the shared walk. */
    private void applyAppFont(View root) {
        StationSettings.applyAppFont(this, root, bandActivityText, rxFrequencyText);
    }

    private void startMonitoring() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                    this, new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST_RECORD_AUDIO);
            return;
        }
        // Real app (mainwindow.cpp's on_monitorButton_clicked): "put rig back
        // where it was when last in control" -- this port has no rig dial
        // frequency selection to restore (only an audio-offset passband
        // position), so "last used frequency" here means that offset.
        if (StationSettings.monitorLastUsed(this)) {
            int lastFreq = StationSettings.lastMonitoredFrequencyHz(this);
            if (lastFreq >= 0) {
                currentRxFrequencyHz = lastFreq;
                updateWaterfallFreqLabel();
            }
        }
        engine.setPreferredAudioDevice(findPreferredAudioDevice());
        engine.setSingleDecode(StationSettings.singleDecode(this), currentRxFrequencyHz);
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

    /** Resolves the output device id saved from SettingsActivity to a live AudioDeviceInfo, if still connected. */
    private AudioDeviceInfo findPreferredAudioOutputDevice() {
        int preferredId = StationSettings.preferredAudioOutputDeviceId(this);
        if (preferredId == StationSettings.NO_DEVICE_ID) {
            return null;
        }
        AudioManager audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        for (AudioDeviceInfo device : audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (device.getId() == preferredId) {
                return device;
            }
        }
        return null; // saved device no longer connected -- fall back to system default
    }

    private void refreshTxMacroText() {
        String call = StationSettings.myCall(this);
        String grid = StationSettings.myGrid(this);
        String dxCall = StationSettings.dxCall(this);
        String callText = call.isEmpty() ? "MYCALL" : call;
        String gridText = grid.isEmpty() ? "GRID" : grid;
        String dxCallText = dxCall.isEmpty() ? "CALL" : dxCall;
        // "+18" is only a placeholder for whenever no real report has been measured yet (same
        // role "MYCALL"/"GRID"/"CALL" play above) -- see maybeTrackExchangeReport for the real value.
        String rptText = currentRptSent.isEmpty() ? "+18" : currentRptSent;
        String rrptText = "R" + rptText;
        boolean sendRr73 = StationSettings.sendRr73(this);
        for (int i = 0; i < txMacroEditTexts.size(); i++) {
            String template = (i == 4 && sendRr73) ? TX_TEMPLATES[i].replace("RRR", "RR73") : TX_TEMPLATES[i];
            String text = template
                    .replaceAll("\\bMYCALL\\b", callText)
                    .replaceAll("\\bGRID\\b", gridText)
                    .replaceAll("\\bCALL\\b", dxCallText)
                    .replaceAll("\\bRRPT\\b", rrptText)
                    .replaceAll("\\bRPT\\b", rptText);
            txMacroEditTexts.get(i).setText(text);
        }
    }

    /** Double-tapping the Tx5 radio button: real app's m_send_RR73 toggle (double-click txrb4/txb4),
     * translated to this port's single combined "RRR"/"RR73" slot. */
    private void toggleSendRr73() {
        StationSettings.setSendRr73(this, !StationSettings.sendRr73(this));
        refreshTxMacroText();
    }

    private void stopMonitoring() {
        engine.stop();
        StationSettings.setLastMonitoredFrequencyHz(this, currentRxFrequencyHz);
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
        if (isIgnored(decode.message) || decode.snrDb < StationSettings.minSignalDb(this)) {
            return;
        }
        runOnUiThread(() -> {
            bandActivityDecodes.add(decode);
            maybeTrackExchangeReport(decode);
            maybeHoundReply(decode);
            maybePounce(decode);
            maybeForceCallFirst(decode);
            maybeAutoCall(decode);
            maybeAlert(decode, extractCallsign(decode.message, StationSettings.myCall(this)), extractGrid(decode.message));
            renderBandActivity();
            decodeCount++;
            statusNDecodes.setText(String.valueOf(decodeCount));
            statusDate.setText(new java.text.SimpleDateFormat("yyyy-MMM-dd", Locale.US)
                    .format(new java.util.Date()));
        });
    }

    /**
     * Real app's m_rptSent/m_rptRcvd: continuously tracks the live signal-report exchange with
     * whichever station is in DX Call, independent of Auto Call/Tx state -- runs on every decode,
     * same as the real app's own always-on exchange tracking. {@code currentRptSent} is *our*
     * measurement of the DX station (recomputed from {@code decode.snrDb} any time we decode them,
     * whether their message is a CQ, a reply to someone else, or addressed to us -- the real
     * app's own rptSent likewise updates from the best available signal, not just replies to us).
     * {@code currentRptRcvd} is *their* measurement of us, which only a message actually addressed
     * to us can supply, parsed from its own report token. Both feed Tx3/Tx4's macro text
     * ({@link #refreshTxMacroText}) and Log QSO's RST Sent/Rcvd fields.
     */
    private void maybeTrackExchangeReport(SlotDecode decode) {
        String dxCall = dxCallEditText.getText().toString().trim();
        if (dxCall.isEmpty()) {
            return;
        }
        String myCall = StationSettings.myCall(this);
        String sender = extractCallsign(decode.message, myCall);
        if (sender == null || !sender.equalsIgnoreCase(dxCall)) {
            return;
        }
        currentRptSent = formatReport(decode.snrDb);
        if (isForUs(decode.message, myCall)) {
            String report = extractReport(decode.message);
            if (report != null) {
                currentRptRcvd = report.startsWith("R") ? report.substring(1) : report;
            }
        }
        refreshTxMacroText();
    }

    /** Real app's signal-report format: signed, 2-digit, e.g. "+05"/"-13"/"+24". */
    private static String formatReport(double snrDb) {
        return String.format(Locale.US, "%+03d", Math.round(snrDb));
    }

    /** A standard report token, with or without the "R" (roger) prefix -- "RR73"/"73" don't match this (3 letters/digits, not a sign). */
    private static String extractReport(String message) {
        for (String token : message.split("\\s+")) {
            if (REPORT_TOKEN.matcher(token).matches()) {
                return token;
            }
        }
        return null;
    }

    /**
     * Fox/Hound mode's core Hound-side mechanic (real app's hound_reply(), invoked from the real
     * decode-processing switch at mainwindow.cpp's ~line 6013-6058): once we've called a Fox (Tx2)
     * and it personally replies to us with a report, that reply lands on the Fox's own dedicated
     * split sub-frequency, not whatever frequency we called on -- so before replying we retune to
     * that exact frequency (this port's Rx and Tx frequency being one and the same value already
     * makes this simple, unlike the real app's separate TxFreqSpinBox), then answer with "R" plus
     * our own measured report, which in this port's generic Tx-slot vocabulary is Tx4 (Fox/Hound's
     * own Tx3 slot always carries R+report content, never plain +report, since the Fox always
     * speaks first with a report -- confirmed by the real app's own m_nSentFoxRrpt field comment,
     * "Serial number for next R+rpt Hound will send to Fox"). A later RR73 from the Fox ends the
     * exchange the same way stopping Tx and prompting Log QSO does for an ordinary QSO.
     * SuperFox's multi-stream ";"-delimited message format (several Hounds' replies packed into
     * one Fox transmission) is a materially different parse, left out of this port's scope --
     * SuperFox stays disabled in Settings for the same reason.
     */
    private void maybeHoundReply(SlotDecode decode) {
        if (SpecialOperatingActivity.fromOrdinal(StationSettings.specialOp(this)) != SpecialOperatingActivity.HOUND) {
            return;
        }
        String myCall = StationSettings.myCall(this);
        String dxCall = dxCallEditText.getText().toString().trim();
        if (myCall.isEmpty() || dxCall.isEmpty() || !isForUs(decode.message, myCall)) {
            return;
        }
        String sender = extractCallsign(decode.message, myCall);
        if (sender == null || !sender.equalsIgnoreCase(dxCall)) {
            return;
        }
        String trimmed = decode.message.trim().toUpperCase(Locale.US);
        if (trimmed.endsWith(" RR73") || trimmed.endsWith(" 73")) {
            if (txEngine.isTransmitting()) {
                txEngine.abort();
            }
            showLogQsoDialog();
            return;
        }
        if (txEngine.isTransmitting() || extractReport(decode.message) == null) {
            return;
        }
        // Retune to the Fox's own reply sub-frequency before replying.
        currentRxFrequencyHz = (int) Math.round(decode.freqHz);
        updateWaterfallFreqLabel();
        engine.setSingleDecode(StationSettings.singleDecode(this), currentRxFrequencyHz);
        selectTxSlot(3); // Tx4: R+report
        if (!btnEnableTx.isChecked()) {
            btnEnableTx.setChecked(true);
        }
        Toast.makeText(this, "Hound: replying to " + dxCall + " on " + currentRxFrequencyHz + " Hz", Toast.LENGTH_SHORT).show();
        sendTx(3, txMacroEditTexts.get(3).getText().toString());
    }

    /**
     * Bottom row's Pounce checkbox (real app's cb_autoCallNext): unlike Auto Call (any
     * qualifying new caller), this targets only the station already typed into DX Call, firing
     * the instant that exact call is heard sending a CQ or a 73/RR73 -- and, matching the real
     * app, auto-arms Tx if it wasn't already and un-checks itself after firing once (a one-shot
     * "get me this station" request, not a sticky preference like Auto Call).
     */
    private void maybePounce(SlotDecode decode) {
        if (!StationSettings.pounce(this) || txEngine.isTransmitting()) {
            return;
        }
        String myCall = StationSettings.myCall(this);
        if (myCall.isEmpty()) {
            return;
        }
        String dxCall = dxCallEditText.getText().toString().trim();
        if (dxCall.isEmpty() || !isCqMessage(decode.message, true)) {
            return;
        }
        String caller = extractCallsign(decode.message, myCall);
        if (caller == null || !caller.equalsIgnoreCase(dxCall)) {
            return;
        }
        String grid = extractGrid(decode.message);
        if (grid != null) {
            dxGridEditText.setText(grid);
        }
        selectTxSlot(1); // Tx2: reply to their call
        if (!btnEnableTx.isChecked()) {
            btnEnableTx.setChecked(true);
        }
        btnPounce.setChecked(false); // real app's own ui->cb_autoCallNext->setChecked(false): one-shot
        Toast.makeText(this, "Pounce: calling " + caller, Toast.LENGTH_SHORT).show();
    }

    /**
     * Settings/General's "Calling CQ forces Call 1st": in the real app this
     * drives a full priority-queue auto-sequencer (respondComboBox/
     * cbAutoSeq) this port doesn't have; the faithful subset implemented
     * here is its actual point -- answer the first qualifying caller rather
     * than making the operator pick -- applied only while Tx1 (CQ) is the
     * selected slot and Tx is armed.
     */
    private void maybeForceCallFirst(SlotDecode decode) {
        if (!StationSettings.forceCall1st(this) || !btnEnableTx.isChecked()) {
            return;
        }
        if (txRadioButtons.isEmpty() || !txRadioButtons.get(0).isChecked()) {
            return;
        }
        String myCall = StationSettings.myCall(this);
        if (myCall.isEmpty() || !isForUs(decode.message, myCall)) {
            return;
        }
        String caller = extractCallsign(decode.message, myCall);
        if (caller == null) {
            return;
        }
        String grid = extractGrid(decode.message);
        dxGridEditText.setText(grid == null ? "" : grid);
        dxCallEditText.setText(caller);
        selectTxSlot(1); // Tx2: reply to their call
        Toast.makeText(this, "Calling CQ forces Call 1st: answering " + caller, Toast.LENGTH_SHORT).show();
    }

    /**
     * Main screen's "Auto Call" checkbox: the real app's cbAutoCall drives a
     * full auto-sequencer with PSK-spotted priority and pileup filtering --
     * well beyond this port. The scoped-down real subset implemented here:
     * the first decoded CQ from anyone else (not addressed to us) while
     * idle on Tx1 auto-fills DX Call and auto-sends one reply (Tx2); it
     * does not auto-advance through the rest of the exchange, same "answer
     * automatically, then hand back to the operator" framing as
     * {@link #maybeForceCallFirst}. Mutually exclusive with Auto CQ.
     */
    private void maybeAutoCall(SlotDecode decode) {
        if (!StationSettings.autoCall(this) || !btnEnableTx.isChecked() || txEngine.isTransmitting()) {
            return;
        }
        if (txRadioButtons.isEmpty() || !txRadioButtons.get(0).isChecked()) {
            return;
        }
        String myCall = StationSettings.myCall(this);
        if (myCall.isEmpty() || isForUs(decode.message, myCall)
                || !isCqMessage(decode.message, StationSettings.treat73AsCq(this))) {
            return;
        }
        String caller = extractCallsign(decode.message, myCall);
        if (caller == null) {
            return;
        }
        String grid = extractGrid(decode.message);
        // The real, practical point of the Filtering tab: don't auto-reply to a CQ that's already
        // worked/excluded by the user's own New/New-on-band/Continents criteria.
        if (isFiltered(caller, grid, currentBand == null ? "" : currentBand.adifBand())) {
            return;
        }
        // Prefixes tab's "Ignore CQ DX from": a separate real filter on the caller's own
        // continent/prefix, independent of the Filtering tab's worked-before criteria above.
        if (isCqTargetFiltered(caller)) {
            return;
        }
        dxGridEditText.setText(grid == null ? "" : grid);
        dxCallEditText.setText(caller);
        selectTxSlot(1); // Tx2: reply to their CQ
        Toast.makeText(this, "Auto Call: calling " + caller, Toast.LENGTH_SHORT).show();
        sendTx(1, txMacroEditTexts.get(1).getText().toString());
    }

    /**
     * Main screen's "Auto CQ" checkbox: the real app's cbAutoCQ drives the
     * same full auto-sequencer as Auto Call. The scoped-down real subset
     * implemented here: automatically repeats sending Tx1 (CQ) every period
     * while this is checked, Tx is armed, and Tx1 is still the selected
     * slot -- a real, continuous CQ loop, not a stub. Answering a caller
     * (via {@link #maybeForceCallFirst}, already auto-enabled whenever Tx1
     * is selected) naturally breaks the loop by switching away from Tx1;
     * restarting it afterwards is left to the operator, same scoped-down
     * framing as Auto Call. Mutually exclusive with Auto Call.
     */
    private void maybeAutoCq() {
        if (!StationSettings.autoCq(this) || !btnEnableTx.isChecked() || txEngine.isTransmitting()) {
            return;
        }
        if (txRadioButtons.isEmpty() || !txRadioButtons.get(0).isChecked()) {
            return;
        }
        sendTx(0, txMacroEditTexts.get(0).getText().toString());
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
        renderDecodeList(bandActivityText, bandActivityDecodes, btnCqOnly.isChecked());
    }

    private void renderDecodeList(TextView target, List<SlotDecode> decodes) {
        renderDecodeList(target, decodes, false);
    }

    /**
     * {@code cqOnly}: the bottom row's CQ Only toggle -- real app (displaytext.cpp's
     * displayDecodedText): {@code if (bCQonly && !CQcall && !for_us) return;}, i.e. hide every
     * line that's neither a CQ-type call nor addressed to us, applied only to Band Activity (the
     * real app only ever passes its own cbCQonly state into the Band Activity browser, never the
     * Rx Frequency one) -- so only {@link #renderBandActivity} passes {@code true} here.
     */
    private void renderDecodeList(TextView target, List<SlotDecode> decodes, boolean cqOnly) {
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
        boolean highlightDx = StationSettings.highlightDx(this);
        String dxCall = StationSettings.dxCall(this);
        boolean highlight73 = StationSettings.highlight73(this);
        boolean filteringEnabled = StationSettings.filteringEnabled(this);
        String myCall = StationSettings.myCall(this);
        String myGrid = StationSettings.myGrid(this);
        boolean showDistance = StationSettings.showDistance(this);
        boolean showBearing = StationSettings.showBearing(this);
        boolean miles = StationSettings.miles(this);
        boolean showDxcc = StationSettings.showDxcc(this);
        boolean principalPrefix = StationSettings.principalPrefix(this);
        boolean includeWaeEntities = StationSettings.includeWaeEntities(this);
        String currentAdifBand = currentBand == null ? "" : currentBand.adifBand();
        boolean highlightContinent = StationSettings.highlightContinent(this);
        boolean highlightContinentOnBand = StationSettings.highlightContinentOnBand(this);
        boolean highlightCqZone = StationSettings.highlightCqZone(this);
        boolean highlightCqZoneOnBand = StationSettings.highlightCqZoneOnBand(this);
        boolean highlightItuZone = StationSettings.highlightItuZone(this);
        boolean highlightItuZoneOnBand = StationSettings.highlightItuZoneOnBand(this);
        boolean highlightDxcc = StationSettings.highlightDxcc(this);
        boolean highlightDxccOnBand = StationSettings.highlightDxccOnBand(this);
        boolean highlightNewGridOnBand = StationSettings.highlightNewGridOnBand(this);
        boolean highlightNewCallOnBand = StationSettings.highlightNewCallOnBand(this);
        boolean highlightLotw = StationSettings.highlightLotw(this);
        int lotwAgeDays = StationSettings.lotwAgeConstraintDays(this);
        String modeToCheck = StationSettings.highlightByMode(this) ? currentMode : "";
        boolean onlyGridFieldsSought = StationSettings.onlyGridFieldsSought(this);
        boolean removeExtraChars = StationSettings.removeExtraChars(this);

        SpannableStringBuilder sb = new SpannableStringBuilder();
        String lastHhmmss = null;
        for (SlotDecode d : ordered) {
            if (cqOnly && !isCqMessage(d.message, highlight73) && !isForUs(d.message, myCall)) {
                continue;
            }
            if (blankLineBetweenPeriods && lastHhmmss != null && !lastHhmmss.equals(d.hhmmss)) {
                sb.append('\n');
            }
            int lineStart = sb.length();
            // Real app (displaytext.cpp): removeExtra() strips kReRemoveExtra ("a1".."a9",
            // optionally preceded by "? ") from the displayed message only -- callsign/grid
            // extraction below still runs against the original d.message.
            sb.append(removeExtraChars ? d.formatLine(stripExtraChars(d.message)) : d.formatLine());
            String call = extractCallsign(d.message, myCall);
            String grid = extractGrid(d.message);
            // Real app (mainwindow.cpp): distance/bearing to the decoded station is
            // its own column, independent of the Filtering-gated highlight colors
            // below -- computed from our own grid and whatever grid the decode
            // itself reports, so it's only ever shown for grid-bearing messages.
            if (showDistance || showBearing) {
                if (grid != null && !myGrid.isEmpty()) {
                    String distance = GridLocator.format(myGrid, grid, showDistance, showBearing, miles);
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
                    String label = principalPrefix ? entity.primaryPrefix : collapseWaeName(entity.entityName, includeWaeEntities);
                    boolean countryB4 = workedCountries.contains(entity.entityName);
                    sb.append("  ").append(label);
                    if (countryB4) {
                        sb.append(" (B4)");
                    }
                }
            }
            // Real app (displaytext.cpp): a filtered line still shows, tagged "[F]" rather than
            // hidden -- callsignFiltered() itself also gates the auto-sequencer (see
            // maybeAutoCall), which is the feature's actual practical point.
            if (isFiltered(call, grid, currentAdifBand)) {
                sb.append(" [F]");
            }
            int lineEnd = sb.length();
            sb.append('\n');
            lastHhmmss = d.hhmmss;

            Integer color = null;
            Integer foregroundColor = null;
            // Real app (widgets/mainwindow.cpp): the New/Grid/WorkedB4 callsign
            // classification that feeds these colors is itself computed inside
            // callsignFiltered(), which short-circuits before ever reaching that
            // classification when the Filtering checkbox (cb_filtering) is
            // unchecked -- so without Filtering on, nothing is colored at all.
            if (filteringEnabled) {
                boolean matchedCategory = false;
                if (call != null) {
                    // Real app (displaytext.cpp's appendWorkedB4): one priority-ordered pass over
                    // every enabled "New X"/LoTW/Worked B4 category, highest priority first --
                    // matches DecodeHighlightingModel::defaults_'s own declared order exactly.
                    CtyDatabase.Record record = ctyDatabase.lookup(call);
                    WorkedIndex.Match match = workedIndex.match(call, grid == null ? "" : grid, record,
                            currentAdifBand, modeToCheck, onlyGridFieldsSought);
                    boolean isLotwUser = highlightLotw && lotwUsers.isRecentUser(call, lotwAgeDays);
                    HighlightCategories.Category matched = null;
                    if (highlightContinent && !match.continentB4) {
                        matched = HighlightCategories.CONTINENT;
                    } else if (highlightContinentOnBand && !match.continentB4onBand) {
                        matched = HighlightCategories.CONTINENT_BAND;
                    } else if (highlightCqZone && !match.cqZoneB4) {
                        matched = HighlightCategories.CQ_ZONE;
                    } else if (highlightCqZoneOnBand && !match.cqZoneB4onBand) {
                        matched = HighlightCategories.CQ_ZONE_BAND;
                    } else if (highlightItuZone && !match.ituZoneB4) {
                        matched = HighlightCategories.ITU_ZONE;
                    } else if (highlightItuZoneOnBand && !match.ituZoneB4onBand) {
                        matched = HighlightCategories.ITU_ZONE_BAND;
                    } else if (highlightDxcc && !match.countryB4) {
                        matched = HighlightCategories.DXCC;
                    } else if (highlightDxccOnBand && !match.countryB4onBand) {
                        matched = HighlightCategories.DXCC_BAND;
                    } else if (highlightNewGrid && !match.gridB4) {
                        matched = HighlightCategories.NEW_GRID;
                    } else if (highlightNewGridOnBand && !match.gridB4onBand) {
                        matched = HighlightCategories.NEW_GRID_BAND;
                    } else if (highlightNewCall && !match.callB4) {
                        matched = HighlightCategories.NEW_CALL;
                    } else if (highlightNewCallOnBand && !match.callB4onBand) {
                        matched = HighlightCategories.NEW_CALL_BAND;
                    } else if (isLotwUser) {
                        matched = HighlightCategories.LOTW;
                    } else if (highlightWorkedB4) {
                        matched = HighlightCategories.WORKED_B4;
                    }
                    if (matched != null) {
                        matchedCategory = true;
                        color = categoryBg(matched);
                        foregroundColor = categoryFg(matched);
                    }
                }
                // CQ-type coloring is the fallback, My Call unconditionally overrides
                // everything else afterward -- someone addressing you directly
                // outranks every other category.
                if (!matchedCategory && highlightCq && isCqMessage(d.message, highlight73)) {
                    color = categoryBg(HighlightCategories.CQ);
                    foregroundColor = categoryFg(HighlightCategories.CQ);
                }
                if (highlightDx && call != null && !dxCall.isEmpty() && call.equalsIgnoreCase(dxCall)) {
                    color = categoryBg(HighlightCategories.DX);
                    foregroundColor = categoryFg(HighlightCategories.DX);
                }
                if (highlightMyCall && !myCall.isEmpty() && isForUs(d.message, myCall)) {
                    color = categoryBg(HighlightCategories.MY_CALL);
                    foregroundColor = categoryFg(HighlightCategories.MY_CALL);
                }
            }
            if (foregroundColor != null) {
                sb.setSpan(new ForegroundColorSpan(foregroundColor), lineStart, lineEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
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

    private static final java.util.regex.Pattern REMOVE_EXTRA_CHARS =
            java.util.regex.Pattern.compile("\\? a[1-9]|a[1-9]");

    /** Verbatim real-app pattern (displaytext.cpp's kReRemoveExtra): strips AP-decode "a1".."a9" tokens. */
    private static String stripExtraChars(String message) {
        return REMOVE_EXTRA_CHARS.matcher(message).replaceAll("").trim();
    }

    /**
     * Main screen's Filtering tab -- real app's {@code callsignFiltered()}, scoped to this port's
     * New/New-on-band and Continents criteria (CQ Target/Prefix/min-dB filtering, and the
     * "current/last QSO partner" and "Auto Call Next" bypasses, are all out of scope here; LOTW
     * Only is persisted but never applied -- this port has no real LOTW user list, and literally
     * applying it against an empty list would filter out every single decode, which is worse than
     * not applying it at all). Gated on the master Filtering checkbox exactly like the real app
     * ({@code if (!ui->cb_filtering->isChecked()) return false;}) -- continent filtering included,
     * not just New/New-on-band.
     */
    private boolean isFiltered(String call, String grid, String band) {
        if (call == null || !StationSettings.filteringEnabled(this)) {
            return false;
        }
        CtyDatabase.Record record = ctyDatabase.lookup(call);
        if (!record.continent.isEmpty()) {
            boolean continentAllowed;
            switch (record.continent) {
                case "EU": continentAllowed = StationSettings.filterContinentEu(this); break;
                case "AF": continentAllowed = StationSettings.filterContinentAf(this); break;
                case "AS": continentAllowed = StationSettings.filterContinentAs(this); break;
                case "OC": continentAllowed = StationSettings.filterContinentOc(this); break;
                case "NA": continentAllowed = StationSettings.filterContinentNa(this); break;
                case "SA": continentAllowed = StationSettings.filterContinentSa(this); break;
                case "AN": continentAllowed = StationSettings.filterContinentAn(this); break;
                default: continentAllowed = true;
            }
            if (!continentAllowed) {
                return true;
            }
        }
        String modeToCheck = StationSettings.highlightByMode(this) ? currentMode : "";
        WorkedIndex.Match match = workedIndex.match(call, grid == null ? "" : grid, record, band, modeToCheck,
                StationSettings.onlyGridFieldsSought(this));
        if (StationSettings.filterNewCall(this) && match.callB4) return true;
        if (StationSettings.filterNewCallOnBand(this) && match.callB4onBand) return true;
        if (StationSettings.filterNewCountry(this) && match.countryB4) return true;
        if (StationSettings.filterNewCountryOnBand(this) && match.countryB4onBand) return true;
        if (StationSettings.filterNewGrid(this) && match.gridB4) return true;
        if (StationSettings.filterNewGridOnBand(this) && match.gridB4onBand) return true;
        if (StationSettings.filterNewContinent(this) && match.continentB4) return true;
        if (StationSettings.filterNewContinentOnBand(this) && match.continentB4onBand) return true;
        if (StationSettings.filterNewCqZone(this) && match.cqZoneB4) return true;
        if (StationSettings.filterNewCqZoneOnBand(this) && match.cqZoneB4onBand) return true;
        if (StationSettings.filterNewItuZone(this) && match.ituZoneB4) return true;
        if (StationSettings.filterNewItuZoneOnBand(this) && match.ituZoneB4onBand) return true;
        return false;
    }

    /**
     * Settings/Colors' "Include extra WAE entities" (default off): real app (displaytext.cpp's
     * appendWorkedB4) folds these specific WAE-only sub-entities into their parent DXCC's name
     * when the checkbox is unchecked, so e.g. "Sicily" reads as "Italy" unless the user wants the
     * finer-grained WAE breakdown.
     */
    private static String collapseWaeName(String countryName, boolean includeWaeEntities) {
        if (includeWaeEntities) {
            return countryName;
        }
        // Real app (displaytext.cpp's appendWorkedB4) matches these after its own "Island(s)"->"Is."
        // abbreviation pass; this port never abbreviates country names, so it matches cty.dat's raw
        // entity names directly instead (confirmed against this port's own bundled cty.dat).
        return countryName
                .replace("Bear Island", "Svalbard")
                .replace("Shetland Islands", "Scotland")
                .replace("African Italy", "Italy")
                .replace("Sicily", "Italy")
                .replace("Vienna Intl Ctr", "Austria")
                .replace("European Turkey", "Turkey");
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

    // ------------------------------------------------------------------
    // Real mainwindow.ui's menu bar (File/Configurations/View/Mode/Decode/
    // Save/Tools/Help) -- see menu_bar.xml and MenuBarController. Item set,
    // order, and default-checked state confirmed against widgets/mainwindow.ui
    // (ai5ii build). Most of Decode/Save/Tools' ~60 knobs persist a real
    // checked state (StationSettings.menuFlag/menuChoice) but don't yet
    // change decode/Tx engine behavior -- same "shape present, some wired,
    // some not" pattern already used throughout this app's checkboxes, not a
    // dropped feature; Fox/Hound, Cabrillo, and Echo items stay disabled
    // until those backends exist (separate phases).
    // ------------------------------------------------------------------

    private void setUpMenuBar() {
        bindMenuBarButton(R.id.menuBarFile, this::buildFileMenu);
        bindMenuBarButton(R.id.menuBarConfigurations, this::buildConfigurationsMenu);
        bindMenuBarButton(R.id.menuBarView, this::buildViewMenu);
        bindMenuBarButton(R.id.menuBarMode, this::buildModeMenu);
        bindMenuBarButton(R.id.menuBarDecode, this::buildDecodeMenu);
        bindMenuBarButton(R.id.menuBarSave, this::buildSaveMenu);
        bindMenuBarButton(R.id.menuBarTools, this::buildToolsMenu);
        bindMenuBarButton(R.id.menuBarHelp, this::buildHelpMenu);
    }

    private void bindMenuBarButton(int viewId, Supplier<List<MenuBarController.Entry>> supplier) {
        View label = findViewById(viewId);
        label.setOnClickListener(v -> MenuBarController.show(this, label, supplier.get()));
    }

    /** Generic persisted checkbox for a menu item with no engine effect yet -- see {@link StationSettings#menuFlag}. */
    private MenuBarController.Entry flagEntry(String title, String key, boolean defaultValue) {
        boolean checked = StationSettings.menuFlag(this, key, defaultValue);
        return checkable(title, checked, () -> StationSettings.setMenuFlag(this, key, !checked));
    }

    /** A mutually-exclusive radio group (e.g. Decode > Fast/Normal/Deep), persisted as one string -- see {@link StationSettings#menuChoice}. */
    private List<MenuBarController.Entry> radioGroup(String key, String defaultValue, String[][] labelsAndValues) {
        String current = StationSettings.menuChoice(this, key, defaultValue);
        List<MenuBarController.Entry> items = new ArrayList<>();
        for (String[] pair : labelsAndValues) {
            String label = pair[0];
            String value = pair[1];
            items.add(radio(label, value.equals(current), () -> StationSettings.setMenuChoice(this, key, value)));
        }
        return items;
    }

    private List<MenuBarController.Entry> buildFileMenu() {
        return Arrays.asList(
                disabled("Open"),
                disabled("Open next in directory"),
                disabled("Decode remaining files in directory"),
                separator(),
                disabled("Delete all *.wav & *.c2 files in SaveDir"),
                disabled("Erase ALL.TXT"),
                action("Erase wsjtx_log.adi", this::confirmEraseLog),
                disabled("Erase WSPR hashtable"),
                action("Reset Cabrillo log...", this::confirmResetCabrilloLog),
                action("Export Cabrillo log...", () -> startActivity(new Intent(this, CabrilloExportActivity.class))),
                action("Open log directory", () ->
                        Toast.makeText(this, AdifLog.currentLocationLabel(this), Toast.LENGTH_LONG).show()),
                separator(),
                action("Settings...", () -> startActivity(new Intent(this, SettingsActivity.class))),
                separator(),
                action("Exit", this::finishAffinity)
        );
    }

    private void confirmEraseLog() {
        new AlertDialog.Builder(this)
                .setTitle("Erase wsjtx_log.adi")
                .setMessage("This clears every logged QSO from " + AdifLog.currentLocationLabel(this) + ". This cannot be undone.")
                .setPositiveButton("Erase", (dialog, which) -> {
                    try {
                        AdifLog.eraseLog(this);
                        refreshWorkedIndex();
                        Toast.makeText(this, "Log erased", Toast.LENGTH_SHORT).show();
                    } catch (IOException e) {
                        Toast.makeText(this, "Erase failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Real app's on_reset_cabrillo_log_action_triggered: erases the contest log only -- QSOs stay in the ADIF log, just aren't available for Cabrillo export any more. */
    private void confirmResetCabrilloLog() {
        new AlertDialog.Builder(this)
                .setTitle("Confirm Reset")
                .setMessage("Are you sure you want to erase your contest log? Doing this will remove all QSO records for "
                        + "the current contest. They will be kept in the ADIF log file but will not be available for "
                        + "export in your Cabrillo log.")
                .setPositiveButton("Yes", (dialog, which) -> {
                    CabrilloLog.reset(this);
                    Toast.makeText(this, "Contest log reset", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("No", null)
                .show();
    }

    /** Real menuConfig ("Configurations"): a runtime-built list of saved profiles, not static .ui items. */
    private List<MenuBarController.Entry> buildConfigurationsMenu() {
        List<MenuBarController.Entry> entries = new ArrayList<>();
        String current = MultiSettings.currentName(this);
        for (String name : MultiSettings.allNames(this)) {
            entries.add(radio(name, name.equals(current), () -> {
                MultiSettings.selectConfiguration(this, name);
                recreate();
            }));
        }
        entries.add(separator());
        entries.add(action("Manage configurations...", () -> startActivity(new Intent(this, ConfigurationsActivity.class))));
        return entries;
    }

    private List<MenuBarController.Entry> buildViewMenu() {
        return Arrays.asList(
                action("Waterfall", () -> startActivity(new Intent(this, WaterfallActivity.class))),
                action("Astronomical data", () -> AstroActivity.launch(this,
                        currentBand == null ? 144_000_000L : currentBand.dialHzFor(currentMode) + currentRxFrequencyHz,
                        currentBand == null ? 144_000_000L : currentBand.dialHzFor(currentMode) + currentRxFrequencyHz,
                        dxGridEditText.getText().toString().trim())),
                disabled("Message averaging"),
                disabled("QSY Message Creator"),
                disabled("QSY Monitor"),
                checkable("Enable QSY Popups", false, false, () -> {
                }),
                disabled("Echo Graph"),
                disabled("Fast Graph"),
                action("Contest log", () -> CabrilloLogActivity.launch(this)),
                disabled("Fox log"),
                action("Color highlighting scheme", () -> {
                    Intent intent = new Intent(this, SettingsActivity.class);
                    intent.putExtra(SettingsActivity.EXTRA_OPEN_TAB, SettingsActivity.TAB_COLORS);
                    startActivity(intent);
                }),
                checkable("SWL Mode", StationSettings.swlMode(this), () -> {
                    boolean enabled = !StationSettings.swlMode(this);
                    StationSettings.setSwlMode(this, enabled);
                    applySwlMode(enabled);
                }),
                separator(),
                checkable("Dock Windows", false, false, () -> {
                }),
                // Default off on this port (unlike the real app's own default): live-tested with
                // it on and found it crowds out Band Activity's decode pane, the screen's actual
                // point, on a phone-sized window -- the real app's own wide desktop window never
                // has that problem. Still a real, fully working toggle either way.
                checkable("Call info", StationSettings.menuFlag(this, "view_call_info", false), () -> {
                    boolean enabled = !StationSettings.menuFlag(this, "view_call_info", false);
                    StationSettings.setMenuFlag(this, "view_call_info", enabled);
                    callInfoPanel.setVisibility(enabled ? View.VISIBLE : View.GONE);
                }),
                checkable("Dark mode", StationSettings.darkMode(this), () -> {
                    boolean enabled = !StationSettings.darkMode(this);
                    StationSettings.setDarkMode(this, enabled);
                    if (btnMonitor.isChecked()) {
                        btnMonitor.setChecked(false); // stops monitoring cleanly before this Activity is torn down below
                    }
                    AppCompatDelegate.setDefaultNightMode(
                            enabled ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
                    recreate();
                }),
                separator(),
                disabled("Raw View"),
                disabled("PSK Reporter"),
                flagEntry("Sees me", "view_sees_me", false),
                flagEntry("New stations only", "view_new_stations_only", false)
        );
    }

    // Decode > Mode menu: this port's :core already has FT2/JT65/MSK144/Q65/WSPR/FST4/FST4W
    // decoders, but SlotCaptureEngine's capture/dispatch pipeline currently only drives FT8/FT4
    // -- extending it to the rest is real, substantial follow-on work (each mode has its own slot
    // period and decode entry point), not done here. JT4/JT9/Echo/FreqCal have no :core decoder at
    // all. Selecting any of those says so via a Toast rather than silently doing nothing.
    private static final Set<String> ENGINE_BACKED_MODES = new HashSet<>(Arrays.asList("FT8", "FT4"));

    private List<MenuBarController.Entry> buildModeMenu() {
        return Arrays.asList(
                modeEntry("FST4"), modeEntry("FT4"), modeEntry("FT2"), modeEntry("FT8"),
                modeEntry("JT4"), modeEntry("JT9"), modeEntry("JT65"), modeEntry("Q65"),
                separator(),
                modeEntry("MSK144"),
                separator(),
                modeEntry("FST4W"), modeEntry("WSPR"),
                separator(),
                modeEntry("Echo"),
                separator(),
                modeEntry("FreqCal")
        );
    }

    private MenuBarController.Entry modeEntry(String mode) {
        return radio(mode, mode.equals(currentMode), () -> {
            // Real app's WSPR_config(): switches controls_stack_widget's page for every mode
            // change, engine-backed or not -- the control panel swap itself is real UI behavior,
            // independent of whether this port's capture pipeline can actually decode the mode.
            currentMode = mode;
            updateStatusModeText();
            updateControlsPageForMode();
            if (!ENGINE_BACKED_MODES.contains(mode)) {
                Toast.makeText(this, "Mode engine for " + mode + " isn't wired into the capture/decode pipeline yet in this port", Toast.LENGTH_LONG).show();
                return;
            }
            engine.setMode(currentMode);
            if (btnMonitor.isChecked()) {
                statusBarText.setText("Rx -- monitoring " + currentMode);
            }
        });
    }

    /**
     * Real app's controls_stack_widget: swaps the tabWidget for WSPR_controls_widget when the
     * mode is WSPR or FST4W, and back again for every other mode.
     */
    private void updateControlsPageForMode() {
        boolean wspr = "WSPR".equals(currentMode) || "FST4W".equals(currentMode);
        qsoTabsContainer.setVisibility(wspr ? View.GONE : View.VISIBLE);
        wsprControlsPage.setVisibility(wspr ? View.VISIBLE : View.GONE);
        wsprRoundRobinRow.setVisibility("FST4W".equals(currentMode) ? View.VISIBLE : View.GONE);
        pbBestSP.setVisibility("FT4".equals(currentMode) || "FT2".equals(currentMode) ? View.VISIBLE : View.GONE);
    }

    private List<MenuBarController.Entry> buildDecodeMenu() {
        List<MenuBarController.Entry> entries = new ArrayList<>();
        entries.addAll(radioGroup("decode_depth", "deep", new String[][]{
                {"Fast", "fast"}, {"Normal", "normal"}, {"Deep", "deep"}
        }));
        entries.add(separator());
        entries.add(flagEntry("Use multi-threaded FT8 decoder", "use_mt_ft8", true));
        entries.add(submenu("Parameters", buildParametersMenu()));
        entries.add(separator());
        boolean averaging = StationSettings.menuFlag(this, "include_averaging", false);
        entries.add(checkable("Enable averaging", averaging, () -> {
            StationSettings.setMenuFlag(this, "include_averaging", !averaging);
            btnClrAvg.setVisibility(!averaging ? View.VISIBLE : View.GONE);
        }));
        entries.add(flagEntry("Enable deep search", "include_correlation", false));
        entries.add(flagEntry("Enable AP", "enable_ap_ft8", false));
        entries.add(flagEntry("Enable AP", "enable_ap_jt65", false));
        entries.add(flagEntry("Enable AP for DX Call", "enable_ap_dxcall", false));
        entries.add(flagEntry("Hide AP information", "hide_ap_info", false));
        entries.add(flagEntry("Auto Clear Avg after decode", "auto_clear_avg", false));
        entries.add(flagEntry("Disable clicks on waterfall", "disable_clicks_on_waterfall", false));
        entries.add(flagEntry("Reduce false decodes", "reduce_false_decodes", false));
        entries.add(separator());
        entries.add(flagEntry("Wideband DX Call search", "ft8_wideband_dxcall_search", false));
        entries.add(flagEntry("Hide FT8 dupe messages", "hide_ft8_dupe_messages", true));
        entries.add(flagEntry("Skip a8 decodes", "no_mtd_a8_decodes", false));
        entries.add(separator());
        entries.add(flagEntry("Full Duplex Mode", "full_duplex_mode", false));
        return entries;
    }

    private List<MenuBarController.Entry> buildParametersMenu() {
        List<MenuBarController.Entry> entries = new ArrayList<>();
        entries.add(submenu("Decoder sensitivity", radioGroup("ft8_sensitivity", "subpass", new String[][]{
                {"Minimum", "min"}, {"Use low thresholds", "low"}, {"Use subpass", "subpass"}
        })));
        entries.add(submenu("Decoder start", radioGroup("ft8_decoder_start", "normal", new String[][]{
                {"2-Stage", "two_stage"}, {"3-Stage", "three_stage"}, {"Early", "early"}, {"Normal", "normal"}, {"Late", "late"}
        })));
        List<String[]> threadPairs = new ArrayList<>();
        threadPairs.add(new String[]{"Auto", "auto"});
        for (int i = 1; i <= 12; i++) {
            threadPairs.add(new String[]{String.valueOf(i), String.valueOf(i)});
        }
        entries.add(submenu("Number of FT8 threads", radioGroup("ft8_threads", "auto", threadPairs.toArray(new String[0][]))));
        entries.add(submenu("QSO RX freq sensitivity", radioGroup("qso_rx_freq_sensitivity", "medium", new String[][]{
                {"Low", "low"}, {"Medium", "medium"}, {"High", "high"}
        })));
        entries.add(submenu("Decoding cycles", radioGroup("decoding_cycles", "3", new String[][]{
                {"1", "1"}, {"2", "2"}, {"3", "3"}
        })));
        return entries;
    }

    private List<MenuBarController.Entry> buildSaveMenu() {
        List<MenuBarController.Entry> entries = new ArrayList<>();
        entries.addAll(radioGroup("save_mode", "none", new String[][]{
                {"None", "none"}, {"Save decoded", "decoded"}, {"Save all", "all"}
        }));
        entries.add(separator());
        entries.addAll(radioGroup("all_txt_split", "dont_split", new String[][]{
                {"Don't split ALL.TXT", "dont_split"}, {"Split ALL.TXT yearly", "yearly"}, {"Split ALL.TXT monthly", "monthly"}
        }));
        entries.add(flagEntry("Disable writing of ALL.TXT", "disable_all_txt", false));
        return entries;
    }

    private List<MenuBarController.Entry> buildToolsMenu() {
        return Arrays.asList(
                disabled("Erase reference spectrum"),
                disabled("Measure reference spectrum"),
                separator(),
                disabled("Measure phase response"),
                disabled("Equalization tools ..."),
                separator(),
                checkable("Execute frequency calibration cycle", false, false, () -> {
                }),
                disabled("Solve for calibration parameters"),
                separator(),
                flagEntry("WSJT-Z Debug", "wsjtz_debug", false)
        );
    }

    private List<MenuBarController.Entry> buildHelpMenu() {
        return Arrays.asList(
                action("Release Notes", () -> openUrl("https://wsjt.sourceforge.io/Release_Notes.txt")),
                action("Online User Guide", () -> openUrl("https://wsjt.sourceforge.io/wsjtx-doc/wsjtx-main.html")),
                action("Local User Guide", () -> openUrl("https://wsjt.sourceforge.io/wsjtx-doc/wsjtx-main.html")),
                action("FT8 DXpedition Mode User Guide", () -> openUrl("https://wsjt.sourceforge.io/FT8_DXpedition_Mode.pdf")),
                action("Quick-Start Guide to FST4 and FST4W", () -> openUrl("https://wsjt.sourceforge.io/FST4_Quick_Start.pdf")),
                disabled("Download Samples..."),
                separator(),
                action("Keyboard shortcuts", () -> Toast.makeText(this, "See the Online User Guide for keyboard shortcuts", Toast.LENGTH_LONG).show()),
                action("Special mouse commands", () -> Toast.makeText(this, "See the Online User Guide for special mouse commands", Toast.LENGTH_LONG).show()),
                action("List of Type 1 prefixes and suffixes", () -> Toast.makeText(this, "See the Online User Guide for the prefix/suffix list", Toast.LENGTH_LONG).show()),
                separator(),
                action("Copyright notice", this::showCopyrightNotice),
                separator(),
                action("About WSJT-X", this::showAboutWsjtx),
                action("About WSJT-Z", this::showAboutWsjtz)
        );
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't open " + url, Toast.LENGTH_LONG).show();
        }
    }

    /** Verbatim from mainwindow.cpp's on_actionCopyright_Notice_triggered -- required GPL attribution text, not paraphrased. */
    private void showCopyrightNotice() {
        new AlertDialog.Builder(this)
                .setTitle("Copyright Notice")
                .setMessage("If you make fair use of any part of WSJT-X under terms of the GNU General Public License, "
                        + "you must display the following copyright notice prominently in your derivative work:\n\n"
                        + "\"The algorithms, source code, look-and-feel of WSJT-X and related programs, and protocol "
                        + "specifications for the modes FSK441, FST4, FT8, JT4, JT6M, JT9, JT65, JTMS, QRA64, Q65, MSK144 "
                        + "are Copyright (C) 2001-2024 by one or more of the following authors: Joseph Taylor, K1JT; "
                        + "Bill Somerville, G4WJS; Steven Franke, K9AN; Nico Palermo, IV3NWV; Greg Beam, KI7MT; Michael "
                        + "Black, W9MDB; Edson Pereira, PY2SDR; Philip Karn, KA9Q; Uwe Risse, DG2YCB; Brian Moran, N9ADG; "
                        + "and other members of the WSJT Development Group.\"")
                .setPositiveButton("OK", null)
                .show();
    }

    private void showAboutWsjtx() {
        new AlertDialog.Builder(this)
                .setTitle("About WSJT-X")
                .setMessage("This Android app is a port built on WSJT-X/WSJT-Z's algorithms and protocol specifications "
                        + "(see Help > Copyright notice). It is not the official WSJT-X desktop application.")
                .setPositiveButton("OK", null)
                .show();
    }

    /** Real text from mainwindow.cpp's ZMessage() (the ai5ii/SQ9FVE "About WSJT-Z" dialog), version line adapted for this port. */
    private void showAboutWsjtz() {
        new AlertDialog.Builder(this)
                .setTitle("About WSJT-Z")
                .setMessage("WSJT-Z Android\n\n"
                        + "An Android port of SQ9FVE's WSJT-Z (itself based on K1JT's WSJT-X), built on this project's "
                        + "own Java decode engine rather than the original Fortran/C++.\n\n"
                        + "Resources:\n"
                        + "\u2022 https://groups.io/g/WSJT-Z/topics\n"
                        + "\u2022 https://github.com/sq9fve/wsjt-z\n\n"
                        + "Special thanks to all our beta testers for their contributions and feedback.")
                .setPositiveButton("OK", null)
                .show();
    }

    /**
     * Tapping a Band Activity line tracks that frequency into Rx Frequency -- real WSJT-X
     * behavior (there, a double-click). Long-press is this port's touch equivalent of the real
     * app's "Band Activity click to clipboard" (cb_copyOnClickBA) -- a plain click/tap is already
     * taken by tap-to-track above, so this port uses long-press instead.
     */
    private void setUpBandActivityTapToTrack() {
        GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                CharSequence tapped = tappedLine(e);
                if (tapped == null) {
                    return false;
                }
                trackFrequencyOf(tapped.toString());
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (!StationSettings.copyOnClickBandActivity(MainActivity.this)) {
                    return;
                }
                CharSequence tapped = tappedLine(e);
                if (tapped == null) {
                    return;
                }
                android.content.ClipboardManager clipboard =
                        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Band Activity", tapped.toString().trim()));
                Toast.makeText(MainActivity.this, "Copied to clipboard", Toast.LENGTH_SHORT).show();
            }

            private CharSequence tappedLine(MotionEvent e) {
                Layout layout = bandActivityText.getLayout();
                if (layout == null) {
                    return null;
                }
                int line = layout.getLineForVertical((int) e.getY());
                int start = layout.getLineStart(line);
                int end = layout.getLineEnd(line);
                return bandActivityText.getText().subSequence(start, end);
            }
        });
        bandActivityText.setOnTouchListener((v, event) -> detector.onTouchEvent(event));
    }

    /**
     * Tapping a Band Activity line both tracks its frequency (above) and
     * acts as this port's touch equivalent of the real app's
     * double-click-on-a-call: sets DX Call, and -- Settings/General's
     * "Double-click on call sets Tx enable" -- arms Tx too. Also moves Tx
     * (this port has no separate Rx/Tx frequency, see the RF Pwr slider's
     * own neighboring comment for the equivalent note) to the tapped
     * station's own frequency, same as the real app's double-click --
     * unless "Hold Tx Freq" is checked, which keeps it fixed.
     */
    private void trackFrequencyOf(String tappedLine) {
        Matcher m = DECODE_LINE.matcher(tappedLine);
        if (!m.matches()) {
            return;
        }
        int freq = Integer.parseInt(m.group(4).trim());
        String message = m.group(5);
        String call = extractCallsign(message, StationSettings.myCall(this));
        if (call != null) {
            String grid = extractGrid(message);
            // Set Grid first: dxCallEditText's own TextWatcher reads dxGridEditText's current
            // text to refresh Call Info/status-bar azimuth, so this must already be current.
            dxGridEditText.setText(grid == null ? "" : grid);
            dxCallEditText.setText(call); // triggers persistence + macro refresh via its own TextWatcher
            if (StationSettings.quickCall(this) && !btnEnableTx.isChecked()) {
                btnEnableTx.setChecked(true);
            }
        }

        if (!StationSettings.holdTxFreq(this)) {
            currentRxFrequencyHz = freq;
            updateWaterfallFreqLabel();
            engine.setSingleDecode(StationSettings.singleDecode(this), currentRxFrequencyHz);
        }

        List<SlotDecode> matching = new ArrayList<>();
        for (SlotDecode d : bandActivityDecodes) {
            if (Math.round(d.freqHz) == freq) {
                matching.add(d);
            }
        }
        renderDecodeList(rxFrequencyText, matching);
    }

    /**
     * Real app's cb_specialMode (F/H: None/Fox/Hound): a 3-way shortcut onto the *same*
     * special-operating-activity state as Settings > Advanced's full 9-option radio group
     * (on_cb_specialMode_currentIndexChanged calls the real app's own setSpecial_None/Fox/Hound
     * directly on m_config, not a separate flag) -- selecting one here overwrites whatever
     * contest type was chosen there, matching the real app exactly. Previously this port tracked
     * its own independent "special_mode_fox"/"special_mode_hound" flags, unsynced with
     * StationSettings.specialOp -- a real bug (the two selectors could silently disagree), fixed
     * here by sharing the one real ordinal both ways.
     */
    private void setUpSpecialModeSpinner() {
        specialModeSpinner = findViewById(R.id.specialModeSpinner);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                Arrays.asList("F/H: None", "F/H: Fox", "F/H: Hound"));
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        specialModeSpinner.setAdapter(adapter);
        refreshSpecialModeSpinnerSelection();
        specialModeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (suppressSpecialModeCallback) {
                    return;
                }
                SpecialOperatingActivity chosen = position == 1 ? SpecialOperatingActivity.FOX
                        : position == 2 ? SpecialOperatingActivity.HOUND : SpecialOperatingActivity.NONE;
                StationSettings.setSpecialOp(MainActivity.this, chosen.ordinal());
                updateStatusModeText();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    /** Re-reads the shared specialOp state -- called on first setup and again from {@link #onResume} so a contest type picked in Settings > Advanced (or Fox/Hound picked there) is reflected here too. */
    private void refreshSpecialModeSpinnerSelection() {
        if (specialModeSpinner == null) {
            return;
        }
        SpecialOperatingActivity current = SpecialOperatingActivity.fromOrdinal(StationSettings.specialOp(this));
        suppressSpecialModeCallback = true;
        specialModeSpinner.setSelection(current == SpecialOperatingActivity.HOUND ? 2
                : current == SpecialOperatingActivity.FOX ? 1 : 0);
        suppressSpecialModeCallback = false;
    }

    /** Real app's w_callInfo QGroupBox -- see call_info_panel.xml. */
    private void setUpCallInfoPanel() {
        callInfoPanel = findViewById(R.id.callInfoPanel);
        ciDxCall = findViewById(R.id.ciDxCall);
        ciDxcc = findViewById(R.id.ciDxcc);
        ciContinent = findViewById(R.id.ciContinent);
        ciCqZone = findViewById(R.id.ciCqZone);
        ciGrid = findViewById(R.id.ciGrid);
        ciDistance = findViewById(R.id.ciDistance);
        ciItuZone = findViewById(R.id.ciItuZone);
        ciBearing = findViewById(R.id.ciBearing);
        callInfoPanel.setVisibility(StationSettings.menuFlag(this, "view_call_info", false) ? View.VISIBLE : View.GONE);

        Button lookup = findViewById(R.id.ciLookup);
        lookup.setOnClickListener(v -> {
            String call = ciDxCall.getText().toString().trim();
            if (!call.isEmpty()) {
                openUrl("https://www.qrz.com/db/" + call);
            }
        });

        Button clear = findViewById(R.id.ciClear);
        clear.setOnClickListener(v -> {
            ciDxCall.setText("");
            ((EditText) findViewById(R.id.ciName)).setText("");
            ((EditText) findViewById(R.id.ciEmail)).setText("");
            ((EditText) findViewById(R.id.ciState)).setText("");
            ((EditText) findViewById(R.id.ciAddr1)).setText("");
            ((EditText) findViewById(R.id.ciZip)).setText("");
            ((EditText) findViewById(R.id.ciAddr2)).setText("");
            updateCallInfo("", "");
        });
    }

    /** Refreshes Call Info's DXCC/Cont/CQ Zone/ITU Zone/Grid/Distance/Bearing and the status bar's azimuth -- called whenever DX Call or DX Grid changes. */
    private void updateCallInfo(String call, String grid) {
        if (ciDxCall == null) {
            return; // not yet bound (called once from bindViews before setUpCallInfoPanel runs on a fresh rotation re-bind)
        }
        ciDxCall.setText(call);
        CtyDatabase.Record record = (ctyDatabase != null && call != null && !call.isEmpty())
                ? ctyDatabase.lookup(call) : null;
        ciDxcc.setText("DXCC: " + (record != null ? record.entityName : ""));
        ciContinent.setText("Cont.: " + (record != null ? record.continent : ""));
        ciCqZone.setText("CQ Zone: " + (record != null ? record.cqZone : ""));
        ciItuZone.setText("ITU Zone: " + (record != null ? record.ituZone : ""));
        ciGrid.setText("Grid: " + (grid == null ? "" : grid));

        String myGrid = StationSettings.myGrid(this);
        boolean miles = StationSettings.miles(this);
        Double km = GridLocator.distanceKm(myGrid, grid);
        Double bearing = GridLocator.bearingDegrees(myGrid, grid);
        ciDistance.setText("Distance: " + (km == null ? "" : Math.round(miles ? km / 1.609344 : km) + (miles ? "mi" : "km")));
        ciBearing.setText("Bearing: " + (bearing == null ? "" : Math.round(bearing) + "\u00B0"));

        if (statusAz != null) {
            statusAz.setText(bearing == null ? "" : "Az " + Math.round(bearing) + "\u00B0");
        }
    }

    private void setUpQsoTabs() {
        qsoTabs = findViewById(R.id.qsoTabs);
        qsoTabsContainer = findViewById(R.id.qsoTabsContainer);
        wsprControlsPage = findViewById(R.id.wsprControlsPage);
        wsprRoundRobinRow = findViewById(R.id.wsprRoundRobinRow);
        // Real app's tabWidget, in its real order: Standard/Fox-Hound (real tabs "1"/"2"),
        // Advanced (real tab "3"), Filtering, Prefixes, States, Ignore, Alerts, Others.
        View[] pages = {
                findViewById(R.id.qsoStandardPage),
                findViewById(R.id.qsoOtherPage),
                findViewById(R.id.qsoAdvancedPage),
                findViewById(R.id.qsoFilteringPage),
                findViewById(R.id.qsoPrefixesPage),
                findViewById(R.id.qsoStatesPage),
                findViewById(R.id.qsoIgnorePage),
                findViewById(R.id.qsoAlertsPage),
                findViewById(R.id.qsoOthersPage),
        };

        qsoTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                int position = tab.getPosition();
                for (int i = 0; i < pages.length; i++) {
                    pages[i].setVisibility(i == position ? View.VISIBLE : View.GONE);
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });
    }

    /**
     * Real app's WSPR_controls_widget (page_2 of controls_stack_widget, shown for WSPR/FST4W
     * instead of the normal tabWidget). Persisted via {@link StationSettings#wsprInt}/
     * {@link StationSettings#wsprFlag}/{@link StationSettings#wsprChoice} but not yet applied --
     * see {@link #ENGINE_BACKED_MODES}, neither mode has real decode/Tx engine backing here yet.
     */
    private void setUpWsprControlsTab() {
        EditText txFreq = findViewById(R.id.wsprTxFreq);
        txFreq.setText(String.valueOf(StationSettings.wsprInt(this, "tx_freq", 1500)));
        txFreq.addTextChangedListener(new SimpleTextWatcher(text -> {
            try {
                StationSettings.setWsprInt(this, "tx_freq", Integer.parseInt(text));
            } catch (NumberFormatException ignored) {
            }
        }));

        EditText rxFreq = findViewById(R.id.wsprRxFreq);
        rxFreq.setText(String.valueOf(StationSettings.wsprInt(this, "rx_freq", 1500)));
        rxFreq.addTextChangedListener(new SimpleTextWatcher(text -> {
            try {
                StationSettings.setWsprInt(this, "rx_freq", Integer.parseInt(text));
            } catch (NumberFormatException ignored) {
            }
        }));

        EditText fTol = findViewById(R.id.wsprFTol);
        fTol.setText(String.valueOf(StationSettings.wsprInt(this, "f_tol", 100)));
        fTol.addTextChangedListener(new SimpleTextWatcher(text -> {
            try {
                StationSettings.setWsprInt(this, "f_tol", Integer.parseInt(text));
            } catch (NumberFormatException ignored) {
            }
        }));

        bindModeSpinner(R.id.wsprRoundRobin, new String[]{"1", "2", "3", "4", "5", "6"},
                StationSettings.wsprChoice(this, "round_robin", "1"),
                value -> StationSettings.setWsprChoice(this, "round_robin", value));

        EditText txPercent = findViewById(R.id.wsprTxPercent);
        txPercent.setText(String.valueOf(StationSettings.wsprInt(this, "tx_percent", 20)));
        txPercent.addTextChangedListener(new SimpleTextWatcher(text -> {
            try {
                StationSettings.setWsprInt(this, "tx_percent", Integer.parseInt(text));
            } catch (NumberFormatException ignored) {
            }
        }));

        EditText tr = findViewById(R.id.wsprTR);
        tr.setText(String.valueOf(StationSettings.wsprInt(this, "tr", 120)));
        tr.addTextChangedListener(new SimpleTextWatcher(text -> {
            try {
                StationSettings.setWsprInt(this, "tr", Integer.parseInt(text));
            } catch (NumberFormatException ignored) {
            }
        }));

        CheckBox bandHopping = findViewById(R.id.cbBandHoppingGroupBox);
        bandHopping.setChecked(StationSettings.wsprFlag(this, "band_hopping", false));
        bandHopping.setOnCheckedChangeListener((b, checked) -> StationSettings.setWsprFlag(this, "band_hopping", checked));

        Button scheduleButton = findViewById(R.id.bandHoppingScheduleButton);
        scheduleButton.setOnClickListener(v ->
                Toast.makeText(this, "Band Hopping scheduler isn't implemented in this port", Toast.LENGTH_SHORT).show());

        CheckBox uploadSpots = findViewById(R.id.cbUploadWsprSpots);
        uploadSpots.setChecked(StationSettings.wsprFlag(this, "upload_spots", false));
        uploadSpots.setOnCheckedChangeListener((b, checked) -> StationSettings.setWsprFlag(this, "upload_spots", checked));

        CheckBox preferType1 = findViewById(R.id.cbWsprPreferType1);
        preferType1.setChecked(StationSettings.wsprFlag(this, "prefer_type_1", true));
        preferType1.setOnCheckedChangeListener((b, checked) -> StationSettings.setWsprFlag(this, "prefer_type_1", checked));

        CheckBox noOwnCall = findViewById(R.id.cbNoOwnCall);
        noOwnCall.setChecked(StationSettings.wsprFlag(this, "no_own_call", false));
        noOwnCall.setOnCheckedChangeListener((b, checked) -> StationSettings.setWsprFlag(this, "no_own_call", checked));

        CheckBox txNext = findViewById(R.id.pbTxNext);
        txNext.setChecked(StationSettings.wsprFlag(this, "tx_next", false));
        txNext.setOnCheckedChangeListener((b, checked) -> StationSettings.setWsprFlag(this, "tx_next", checked));

        bindModeSpinner(R.id.wsprTxPower, new String[]{"0", "3", "7", "10", "13", "17", "20", "23", "27", "30", "33", "37", "40", "43", "47", "50", "53", "57", "60"},
                StationSettings.wsprChoice(this, "tx_power_dbm", "37"),
                value -> StationSettings.setWsprChoice(this, "tx_power_dbm", value));
    }

    /** Main screen's Filtering tab -- New/New-on-band, Continents, LOTW Only checkboxes; see {@link #isFiltered}. */
    private void setUpFilteringTab() {
        bindFilterCheckbox(R.id.cbNewCall, StationSettings.filterNewCall(this), StationSettings::setFilterNewCall);
        bindFilterCheckbox(R.id.cbNewCallBand, StationSettings.filterNewCallOnBand(this), StationSettings::setFilterNewCallOnBand);
        bindFilterCheckbox(R.id.cbNewCountry, StationSettings.filterNewCountry(this), StationSettings::setFilterNewCountry);
        bindFilterCheckbox(R.id.cbNewCountryBand, StationSettings.filterNewCountryOnBand(this), StationSettings::setFilterNewCountryOnBand);
        bindFilterCheckbox(R.id.cbNewGrid, StationSettings.filterNewGrid(this), StationSettings::setFilterNewGrid);
        bindFilterCheckbox(R.id.cbNewGridBand, StationSettings.filterNewGridOnBand(this), StationSettings::setFilterNewGridOnBand);
        bindFilterCheckbox(R.id.cbNewContinent, StationSettings.filterNewContinent(this), StationSettings::setFilterNewContinent);
        bindFilterCheckbox(R.id.cbNewContinentBand, StationSettings.filterNewContinentOnBand(this), StationSettings::setFilterNewContinentOnBand);
        bindFilterCheckbox(R.id.cbNewCqZone, StationSettings.filterNewCqZone(this), StationSettings::setFilterNewCqZone);
        bindFilterCheckbox(R.id.cbNewCqZoneBand, StationSettings.filterNewCqZoneOnBand(this), StationSettings::setFilterNewCqZoneOnBand);
        bindFilterCheckbox(R.id.cbNewItuZone, StationSettings.filterNewItuZone(this), StationSettings::setFilterNewItuZone);
        bindFilterCheckbox(R.id.cbNewItuZoneBand, StationSettings.filterNewItuZoneOnBand(this), StationSettings::setFilterNewItuZoneOnBand);
        bindFilterCheckbox(R.id.cbContEu, StationSettings.filterContinentEu(this), StationSettings::setFilterContinentEu);
        bindFilterCheckbox(R.id.cbContAf, StationSettings.filterContinentAf(this), StationSettings::setFilterContinentAf);
        bindFilterCheckbox(R.id.cbContAs, StationSettings.filterContinentAs(this), StationSettings::setFilterContinentAs);
        bindFilterCheckbox(R.id.cbContOc, StationSettings.filterContinentOc(this), StationSettings::setFilterContinentOc);
        bindFilterCheckbox(R.id.cbContNa, StationSettings.filterContinentNa(this), StationSettings::setFilterContinentNa);
        bindFilterCheckbox(R.id.cbContSa, StationSettings.filterContinentSa(this), StationSettings::setFilterContinentSa);
        bindFilterCheckbox(R.id.cbContAn, StationSettings.filterContinentAn(this), StationSettings::setFilterContinentAn);
        bindFilterCheckbox(R.id.cbLotwOnly, StationSettings.filterLotwOnly(this), StationSettings::setFilterLotwOnly);
    }

    /** Real tab "3": mostly honest placeholders (no decoder-engine knobs for these yet). Call 1st is real, sharing the same StationSettings key as Settings' own "Calling CQ forces Call 1st" checkbox, so either one changes the real behavior in {@link #maybeForceCallFirst}. */
    private void setUpAdvancedTab() {
        CheckBox cbFirst = findViewById(R.id.cbFirst);
        cbFirst.setChecked(StationSettings.forceCall1st(this));
        cbFirst.setOnCheckedChangeListener((button, checked) -> StationSettings.setForceCall1st(this, checked));
    }

    private Spinner bindModeSpinner(int viewId, String[] options, String current, java.util.function.Consumer<String> onSelect) {
        Spinner spinner = findViewById(viewId);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        int index = Arrays.asList(options).indexOf(current);
        spinner.setSelection(index < 0 ? 0 : index);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                onSelect.accept(options[position]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        return spinner;
    }

    /** Real tab "Prefixes": cb_prefixFilter/pte_prefixFilter persist but aren't applied (no per-band prefix table); cb_ignoreCQTarget/le_ignoreCQXX are real, see {@link #isCqTargetFiltered}. */
    private void setUpPrefixesTab() {
        bindModeSpinner(R.id.prefixFilterModeSpinner, new String[]{"Off", "Include", "Exclude"},
                StationSettings.prefixFilterMode(this), mode -> StationSettings.setPrefixFilterMode(this, mode));
        EditText prefixText = findViewById(R.id.prefixFilterText);
        prefixText.setText(StationSettings.prefixFilterText(this));
        prefixText.addTextChangedListener(new SimpleTextWatcher(s -> StationSettings.setPrefixFilterText(this, s)));

        bindModeSpinner(R.id.cqTargetModeSpinner, new String[]{"Off", "Include", "Exclude", "Show only", "Prefer"},
                StationSettings.cqTargetMode(this), mode -> StationSettings.setCqTargetMode(this, mode));
        EditText cqTargetText = findViewById(R.id.cqTargetList);
        cqTargetText.setText(StationSettings.cqTargetList(this));
        cqTargetText.addTextChangedListener(new SimpleTextWatcher(s -> StationSettings.setCqTargetList(this, s)));
    }

    /** Real tab "States": persists but isn't applied -- this port has no per-QSO US-state data source to check against. */
    private void setUpStatesTab() {
        bindModeSpinner(R.id.stateFilterModeSpinner, new String[]{"Off", "Include", "Exclude"},
                StationSettings.stateFilterMode(this), mode -> StationSettings.setStateFilterMode(this, mode));
        EditText stateText = findViewById(R.id.stateFilterText);
        stateText.setText(StationSettings.stateFilterText(this));
        stateText.addTextChangedListener(new SimpleTextWatcher(s -> StationSettings.setStateFilterText(this, s)));
    }

    /** Real tab "Ignore": the real app's own location for this already-working feature (see {@link #isIgnored}); Settings has its own copy of the same controls, both read/write the same StationSettings keys so they always agree. */
    private void setUpIgnoreTab() {
        CheckBox cbIgnoreAfterWD = findViewById(R.id.cbIgnoreAfterWD);
        cbIgnoreAfterWD.setChecked(StationSettings.ignoreAfterWatchdog(this));
        cbIgnoreAfterWD.setOnCheckedChangeListener((button, checked) -> StationSettings.setIgnoreAfterWatchdog(this, checked));

        EditText ignoreListText = findViewById(R.id.ignoreListText);
        ignoreListText.setText(String.join("\n", StationSettings.ignoreList(this)));
        ignoreListText.addTextChangedListener(new SimpleTextWatcher(s ->
                StationSettings.setIgnoreList(this, Arrays.asList(s.split("\n")))));

        EditText resetMinutes = findViewById(R.id.ignoreListResetMinutes);
        resetMinutes.setText(String.valueOf(StationSettings.ignoreListResetMinutes(this)));
        resetMinutes.addTextChangedListener(new SimpleTextWatcher(s -> {
            try {
                StationSettings.setIgnoreListResetMinutes(this, Integer.parseInt(s.trim()));
            } catch (NumberFormatException ignored) {
            }
        }));
    }

    /** Real tab "Alerts": New/New-on-band checkboxes reuse the same {@link WorkedIndex.Match} data {@link #isFiltered} computes, but flag a match in the log below instead of hiding it -- see {@link #maybeAlert}. Custom Alerts and the log itself are real too; the log is in-memory only (not persisted), matching it being a live session view in the real app, not a saved file. */
    private void setUpAlertsTab() {
        bindFilterCheckbox(R.id.cbAlertNewCall, StationSettings.alertFlag(this, "new_call", false),
                (ctx, v) -> StationSettings.setAlertFlag(ctx, "new_call", v));
        bindFilterCheckbox(R.id.cbAlertNewCallBand, StationSettings.alertFlag(this, "new_call_band", false),
                (ctx, v) -> StationSettings.setAlertFlag(ctx, "new_call_band", v));
        bindFilterCheckbox(R.id.cbAlertNewCountry, StationSettings.alertFlag(this, "new_country", false),
                (ctx, v) -> StationSettings.setAlertFlag(ctx, "new_country", v));
        bindFilterCheckbox(R.id.cbAlertNewCountryBand, StationSettings.alertFlag(this, "new_country_band", false),
                (ctx, v) -> StationSettings.setAlertFlag(ctx, "new_country_band", v));
        bindFilterCheckbox(R.id.cbAlertNewGrid, StationSettings.alertFlag(this, "new_grid", false),
                (ctx, v) -> StationSettings.setAlertFlag(ctx, "new_grid", v));
        bindFilterCheckbox(R.id.cbAlertNewGridBand, StationSettings.alertFlag(this, "new_grid_band", false),
                (ctx, v) -> StationSettings.setAlertFlag(ctx, "new_grid_band", v));

        EditText customAlerts = findViewById(R.id.customAlertsText);
        customAlerts.setText(String.join(",", StationSettings.customAlerts(this)));
        customAlerts.addTextChangedListener(new SimpleTextWatcher(s -> {
            List<String> calls = new ArrayList<>();
            for (String token : s.split(",")) {
                if (!token.trim().isEmpty()) {
                    calls.add(token.trim().toUpperCase(Locale.US));
                }
            }
            StationSettings.setCustomAlerts(this, calls);
        }));
        alertsLogText = findViewById(R.id.alertsLogText);
    }

    /** Real tab "Others": Min Signal and Treat 73's as CQ are real (see {@link #onDecode}/{@link #maybeAutoCall}); Band hopping, Mode switching, AutoCQ alternate even/odd, and auto-call Priority persist but aren't applied -- all four need real scheduling/ranking logic this port's single-candidate "first qualifying CQ wins" auto-call model doesn't have. */
    private void setUpOthersTab() {
        EditText minSignal = findViewById(R.id.minSignalDbText);
        minSignal.setText(String.valueOf(StationSettings.minSignalDb(this)));
        minSignal.addTextChangedListener(new SimpleTextWatcher(s -> {
            try {
                StationSettings.setMinSignalDb(this, Integer.parseInt(s.trim()));
            } catch (NumberFormatException ignored) {
            }
        }));

        CheckBox cbIncl73 = findViewById(R.id.cbCQonlyIncl73);
        cbIncl73.setChecked(StationSettings.treat73AsCq(this));
        cbIncl73.setOnCheckedChangeListener((button, checked) -> StationSettings.setTreat73AsCq(this, checked));

        bindModeSpinner(R.id.autoCallPrioritySpinner, new String[]{"Last decoded", "Signal strength", "Distance"},
                StationSettings.menuChoice(this, "auto_call_priority", "Last decoded"),
                choice -> StationSettings.setMenuChoice(this, "auto_call_priority", choice));
    }

    /**
     * Prefixes tab's "Ignore CQ DX from" (cb_ignoreCQTarget/le_ignoreCQXX): a real filter on
     * which CQs {@link #maybeAutoCall} will answer, by the caller's continent or call prefix.
     * "Show only"/"Prefer" behave the same as "Include" here -- a real but simplified subset,
     * since this port's "first qualifying CQ wins" auto-call model has no ranked candidate list
     * to prefer among, unlike the real app's own priority-queue sequencer.
     */
    private boolean isCqTargetFiltered(String caller) {
        String mode = StationSettings.cqTargetMode(this);
        if ("Off".equals(mode)) {
            return false;
        }
        String list = StationSettings.cqTargetList(this);
        if (list.trim().isEmpty()) {
            return false;
        }
        CtyDatabase.Record record = ctyDatabase.lookup(caller);
        boolean matches = false;
        for (String token : list.split(",")) {
            String t = token.trim().toUpperCase(Locale.US);
            if (t.isEmpty()) {
                continue;
            }
            if (t.equals(record.continent) || caller.toUpperCase(Locale.US).startsWith(t)) {
                matches = true;
                break;
            }
        }
        return "Exclude".equals(mode) ? matches : !matches;
    }

    /**
     * Alerts tab: flags (logs) a decode matching the user's chosen New/New-on-band criteria or
     * Custom Alerts list, without hiding it -- the real, practical difference from Filtering,
     * which hides a match instead. Both can be on at once.
     */
    private void maybeAlert(SlotDecode decode, String caller, String grid) {
        if (caller == null || alertsLogText == null) {
            return;
        }
        List<String> reasons = new ArrayList<>();
        String upperCaller = caller.toUpperCase(Locale.US);
        for (String custom : StationSettings.customAlerts(this)) {
            if (upperCaller.startsWith(custom.toUpperCase(Locale.US))) {
                reasons.add("custom alert " + custom);
                break;
            }
        }
        CtyDatabase.Record record = ctyDatabase.lookup(caller);
        String band = currentBand == null ? "" : currentBand.adifBand();
        String modeToCheck = StationSettings.highlightByMode(this) ? currentMode : "";
        WorkedIndex.Match match = workedIndex.match(caller, grid == null ? "" : grid, record, band, modeToCheck,
                StationSettings.onlyGridFieldsSought(this));
        if (StationSettings.alertFlag(this, "new_call", false) && !match.callB4) reasons.add("new call");
        if (StationSettings.alertFlag(this, "new_call_band", false) && !match.callB4onBand) reasons.add("new call on band");
        if (StationSettings.alertFlag(this, "new_country", false) && !match.countryB4) reasons.add("new DXCC");
        if (StationSettings.alertFlag(this, "new_country_band", false) && !match.countryB4onBand) reasons.add("new DXCC on band");
        if (StationSettings.alertFlag(this, "new_grid", false) && !match.gridB4) reasons.add("new grid");
        if (StationSettings.alertFlag(this, "new_grid_band", false) && !match.gridB4onBand) reasons.add("new grid on band");
        if (reasons.isEmpty()) {
            return;
        }
        alertsLogText.append(decode.hhmmss + " " + caller + ": " + String.join(", ", reasons) + "\n");
    }

    private interface FilterSetter {
        void set(MainActivity context, boolean value);
    }

    private void bindFilterCheckbox(int viewId, boolean initial, FilterSetter setter) {
        CheckBox checkBox = findViewById(viewId);
        checkBox.setChecked(initial);
        checkBox.setOnCheckedChangeListener((button, checked) -> {
            setter.set(this, checked);
            renderBandActivity();
        });
    }

    /** Tx1-6 macro rows (real app: txrb1-6 radio buttons + tx1-6 text + txb1/2/4/5 send buttons) -- Send now really transmits, via {@link TxEngine}. */
    private void buildTxMacroRows() {
        // bindViews() can run again (rotation); qsoStandardPage is a fresh,
        // empty container each time, but these lists are instance fields, so
        // they need clearing too or old views from the previous layout pile
        // up stale entries alongside the new ones.
        txMacroEditTexts.clear();
        txRadioButtons.clear();
        LinearLayout container = findViewById(R.id.qsoStandardPage);
        // Not nested in a single RadioGroup: each row is its own
        // LinearLayout (a RadioButton can only have one parent, and a
        // RadioGroup IS that parent, which would conflict with laying
        // each one out alongside its EditText/Button). Exclusivity across
        // rows is managed by hand below instead.

        for (int i = 0; i < TX_TEMPLATES.length; i++) {
            int txNumber = i + 1;
            int txIndex = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 4, 0, 4);

            RadioButton radioButton = new RadioButton(this);
            radioButton.setId(View.generateViewId());
            if (txNumber == 1) {
                radioButton.setChecked(true);
            }
            txRadioButtons.add(radioButton);
            radioButton.setOnClickListener(v -> selectTxSlot(txIndex));
            if (txNumber == 5) {
                // Real app: double-clicking txrb4 toggles RRR/RR73 (on_txrb4_doubleClicked).
                // Layered on top of, not instead of, the slot-select click above -- same
                // non-destructive pattern as Band Activity's tap-to-track gesture detector.
                GestureDetector rr73Detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        toggleSendRr73();
                        return true;
                    }
                });
                radioButton.setOnTouchListener((v, event) -> {
                    rr73Detector.onTouchEvent(event);
                    return false;
                });
            }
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
            sendButton.setOnClickListener(v -> sendTx(txIndex, editText.getText().toString()));
            row.addView(sendButton);

            container.addView(row);
        }
        refreshTxMacroText();
    }

    /** Selects one Tx slot's radio button, unchecking the rest -- used both by the row's own click listener and by programmatic selection (force-call-1st, alternate F1-F6). */
    private void selectTxSlot(int index) {
        for (int i = 0; i < txRadioButtons.size(); i++) {
            txRadioButtons.get(i).setChecked(i == index);
        }
    }

    /** Real Tx: encodes, synthesizes, and transmits {@code messageText} via {@link TxEngine}. Requires Enable Tx armed first -- matches the real app's own Tx-disabled-by-default safety posture. */
    private void sendTx(int txIndex, String messageText) {
        if (!btnEnableTx.isChecked()) {
            Toast.makeText(this, "Enable Tx first", Toast.LENGTH_SHORT).show();
            return;
        }
        if (txEngine.isTransmitting()) {
            Toast.makeText(this, "Already transmitting", Toast.LENGTH_SHORT).show();
            return;
        }
        String message = messageText.trim();
        if (message.contains("MYCALL") || message.contains("GRID") || message.contains("CALL")) {
            Toast.makeText(this, "Set My Call/My Grid (Settings) and a DX Call first", Toast.LENGTH_LONG).show();
            return;
        }

        txEngine.setPreferredOutputDevice(findPreferredAudioOutputDevice());
        txEngine.setOutputChannel(StationSettings.audioOutputChannel(this));
        txEngine.send(currentMode, message, currentRxFrequencyHz, StationSettings.txWatchdogMinutes(this),
                StationSettings.txFirst(this),
                new TxEngine.Listener() {
                    @Override
                    public void onTxScheduled(String msg, long startAtEpochMillis) {
                        statusBarText.setText("Tx armed: " + msg);
                        statusLastTx.setText(msg);
                        WaterfallData.get().setTransmitting(true);
                        if (StationSettings.txMessagesToRxWindow(MainActivity.this)) {
                            String line = "Tx: " + msg + "\n";
                            // Real app (displaytext.cpp's displayTransmittedText): its own
                            // "Transmitted message" highlight category, separate from every
                            // decode-side one above -- this is the only line in Rx Frequency
                            // that was never actually decoded, just sent.
                            if (StationSettings.highlightTransmitted(MainActivity.this)) {
                                SpannableString spannable = new SpannableString(line);
                                Integer bg = categoryBg(HighlightCategories.TRANSMITTED);
                                Integer fg = categoryFg(HighlightCategories.TRANSMITTED);
                                if (bg != null) {
                                    spannable.setSpan(new BackgroundColorSpan(bg), 0, line.length() - 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                                }
                                if (fg != null) {
                                    spannable.setSpan(new ForegroundColorSpan(fg), 0, line.length() - 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                                }
                                rxFrequencyText.append(spannable);
                            } else {
                                rxFrequencyText.append(line);
                            }
                        }
                    }

                    @Override
                    public void onTxFinished(String msg, boolean watchdogTriggered) {
                        statusBarText.setText(btnMonitor.isChecked() ? "Rx -- monitoring " + currentMode : "Idle");
                        WaterfallData.get().setTransmitting(false);
                        if (watchdogTriggered) {
                            Toast.makeText(MainActivity.this,
                                    "Tx watchdog force-stopped a stuck transmission", Toast.LENGTH_LONG).show();
                            // Ignore tab's "Auto ignore": real app's cb_IgnoreAfterWD.
                            if (StationSettings.ignoreAfterWatchdog(MainActivity.this)) {
                                String stuckCall = dxCallEditText.getText().toString().trim();
                                if (!stuckCall.isEmpty()) {
                                    List<String> updated = new ArrayList<>(StationSettings.ignoreList(MainActivity.this));
                                    if (!updated.contains(stuckCall)) {
                                        updated.add(stuckCall);
                                        StationSettings.setIgnoreList(MainActivity.this, updated);
                                    }
                                }
                            }
                        }
                        if (isSentAsFreeTextOrSeventyThree(msg) && StationSettings.disableTxOn73(MainActivity.this)) {
                            btnEnableTx.setChecked(false);
                        }
                        maybeAutoCq();
                    }

                    @Override
                    public void onTxError(String reason) {
                        statusBarText.setText(btnMonitor.isChecked() ? "Rx -- monitoring " + currentMode : "Idle");
                        WaterfallData.get().setTransmitting(false);
                        Toast.makeText(MainActivity.this, "Tx error: " + reason, Toast.LENGTH_LONG).show();
                    }
                });
    }

    /** Real app (mainwindow.cpp): disable_TX_on_73 fires on "73" or any other free-text message, which in this port's fixed Tx1-6 standard set just means Tx6 ("... 73"). */
    private static boolean isSentAsFreeTextOrSeventyThree(String message) {
        String upper = message.trim().toUpperCase(Locale.US);
        return upper.equals("73") || upper.endsWith(" 73");
    }

    /** Settings/General's "Alternate F1-F6 bindings": F1-F6 send Tx1-6 instead of acting as app shortcuts (this port has none bound to F-keys either way, so the "else" case is simply no-op here). */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (StationSettings.alternateF1F6(this)) {
            int txIndex = txIndexForFKey(keyCode);
            if (txIndex >= 0 && txIndex < txMacroEditTexts.size()) {
                selectTxSlot(txIndex);
                btnEnableTx.setChecked(true);
                sendTx(txIndex, txMacroEditTexts.get(txIndex).getText().toString());
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    private static int txIndexForFKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_F1: return 0;
            case KeyEvent.KEYCODE_F2: return 1;
            case KeyEvent.KEYCODE_F3: return 2;
            case KeyEvent.KEYCODE_F4: return 3;
            case KeyEvent.KEYCODE_F5: return 4;
            case KeyEvent.KEYCODE_F6: return 5;
            default: return -1;
        }
    }
}
