package com.wsjtz.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.hardware.usb.UsbDevice;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.tabs.TabLayout;
import com.wsjtz.android.rig.FreqAndMode;
import com.wsjtz.android.rig.RigConnectionHolder;
import com.wsjtz.android.rig.RigManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Config screen mirroring the real Settings dialog's full tab shape
 * (General, Radio, Audio, Tx Macros, Reporting, Frequencies, Colors,
 * Advanced, WSJT-Z) -- same "load the real shape, wire a slice"
 * approach used throughout this port. Only the controls that map to
 * something this app can actually do yet are real (My Call/My Grid,
 * audio input device, Band Activity display formatting, Tx free-text
 * macros, an ignore list); everything that depends on a system not
 * built in this port yet (rig/CAT control, PSK Reporter/UDP/ADIF
 * logging, a frequency-calibration/working-frequencies database,
 * decode-highlight colors, QRZ.com lookup) is shown disabled, same as
 * the main window's own menu stubs. Every real control persists
 * immediately via StationSettings -- there is no separate batched Save.
 */
public final class SettingsActivity extends AppCompatActivity {
    /** Passed from MainActivity's View > "Color highlighting scheme..." to land directly on the Colors tab. */
    static final String EXTRA_OPEN_TAB = "open_tab";
    static final int TAB_COLORS = 6;

    private final Map<Integer, AudioDeviceInfo> deviceByButtonId = new HashMap<>();
    private RadioGroup audioDeviceGroup;
    private final Map<Integer, AudioDeviceInfo> outputDeviceByButtonId = new HashMap<>();
    private RadioGroup audioOutputDeviceGroup;
    private ActivityResultLauncher<String[]> importLogLauncher;
    private ActivityResultLauncher<String[]> linkLogLauncher;
    private final Map<Integer, UsbDevice> usbDeviceByButtonId = new HashMap<>();
    private RigManager rigManager;
    private RadioGroup rigDeviceGroup;
    private TextView rigConnectionStatus;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(StationSettings.withAppFontScale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        StationSettings.applyDarkMode(this);
        super.onCreate(savedInstanceState);
        importLogLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), this::onLogFilePicked);
        linkLogLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), this::onLogFileLinked);
        setContentView(R.layout.activity_settings);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        // Real app's configuration_dialog_button_box: Cancel discards every change made in this
        // dialog session -- every control here writes straight to SharedPreferences as it's
        // edited (there's no separate "working copy" the way Qt's own dialog keeps one), so Cancel
        // is implemented by snapshotting the whole preference set on open and restoring it here.
        Map<String, ?> settingsSnapshotOnOpen = new HashMap<>(StationSettings.prefs(this).getAll());

        TabLayout tabs = findViewById(R.id.settingsTabs);
        FrameLayout content = findViewById(R.id.settingsTabContent);
        findViewById(R.id.okButton).setOnClickListener(v -> finish());
        findViewById(R.id.cancelButton).setOnClickListener(v -> {
            SharedPreferences.Editor editor = StationSettings.prefs(this).edit().clear();
            for (Map.Entry<String, ?> entry : settingsSnapshotOnOpen.entrySet()) {
                Object value = entry.getValue();
                if (value instanceof Boolean) {
                    editor.putBoolean(entry.getKey(), (Boolean) value);
                } else if (value instanceof Integer) {
                    editor.putInt(entry.getKey(), (Integer) value);
                } else if (value instanceof Long) {
                    editor.putLong(entry.getKey(), (Long) value);
                } else if (value instanceof Float) {
                    editor.putFloat(entry.getKey(), (Float) value);
                } else if (value instanceof String) {
                    editor.putString(entry.getKey(), (String) value);
                } else if (value instanceof Set) {
                    @SuppressWarnings("unchecked")
                    Set<String> stringSet = (Set<String>) value;
                    editor.putStringSet(entry.getKey(), stringSet);
                }
            }
            editor.apply();
            finish();
        });

        String[] tabTitles = {
            "General", "Radio", "Audio", "Tx Macros", "Reporting",
            "Frequencies", "Colors", "Advanced", "WSJT-Z"
        };
        Runnable[] pageBuilders = {
            () -> buildGeneralPage(newPage(content)),
            () -> buildRadioPage(newPage(content)),
            () -> buildAudioPage(newPage(content)),
            () -> buildTxMacrosPage(newPage(content)),
            () -> buildReportingPage(newPage(content)),
            () -> buildFrequenciesPage(newPage(content)),
            () -> buildColorsPage(newPage(content)),
            () -> buildAdvancedPage(newPage(content)),
            () -> buildWsjtzPage(newPage(content)),
        };

        List<View> pageRoots = new ArrayList<>();
        for (int i = 0; i < tabTitles.length; i++) {
            tabs.addTab(tabs.newTab().setText(tabTitles[i]));
            int before = content.getChildCount();
            pageBuilders[i].run();
            View pageRoot = content.getChildAt(before);
            pageRoot.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            pageRoots.add(pageRoot);
        }

        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                for (int i = 0; i < pageRoots.size(); i++) {
                    pageRoots.get(i).setVisibility(i == tab.getPosition() ? View.VISIBLE : View.GONE);
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });

        int openTab = getIntent().getIntExtra(EXTRA_OPEN_TAB, 0);
        if (openTab > 0 && openTab < tabTitles.length) {
            TabLayout.Tab tab = tabs.getTabAt(openTab);
            if (tab != null) {
                tab.select();
            }
        }

        // Real app's set_application_font() reaches this dialog's own widgets too (QFontDialog's
        // result is a QApplication-wide default font). Applied last, after every tab's controls exist.
        StationSettings.applyAppFont(this, getWindow().getDecorView());
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** Inflates a fresh scrollable page into the tab content container and returns its content LinearLayout. */
    private LinearLayout newPage(FrameLayout container) {
        View root = LayoutInflater.from(this).inflate(R.layout.tab_settings_page, container, false);
        container.addView(root);
        return root.findViewById(R.id.tabPageContent);
    }

    // ---- General ----------------------------------------------------

    /**
     * Real app's Configuration.ui General tab: three QGroupBoxes (station_group_box/
     * display_group_box/behaviour_group_box), each a bordered box (not a floating heading) whose
     * rows are QFormLayout label-left/field-right pairs and QGridLayout two-column checkbox
     * clusters -- not the one-control-per-line vertical stack this page used before. Rebuilt
     * row-for-row, column-for-column against Configuration.ui itself after it was flagged as not
     * matching the real app's layout.
     */
    private void buildGeneralPage(LinearLayout page) {
        LinearLayout station = beginGroupBox(page, "Station Details");

        // station_group_box's horizontalLayout_14: My Call / My Grid / AutoGrid / IARU Region all
        // share one row in the real app -- confirmed in Configuration.ui, not a port invention.
        EditText callEdit = new EditText(this);
        callEdit.setText(StationSettings.myCall(this));
        callEdit.setMinWidth(220);
        callEdit.addTextChangedListener(new SimpleTextWatcher(text -> StationSettings.setMyCall(this, text)));

        EditText gridEdit = new EditText(this);
        gridEdit.setText(StationSettings.myGrid(this));
        gridEdit.setMinWidth(160);
        gridEdit.addTextChangedListener(new SimpleTextWatcher(text -> StationSettings.setMyGrid(this, text)));

        CheckBox autoGrid = new CheckBox(this);
        autoGrid.setText("AutoGrid");
        autoGrid.setChecked(StationSettings.autoGrid(this));
        autoGrid.setOnCheckedChangeListener((b, checked) -> StationSettings.setAutoGrid(this, checked));

        Spinner regionSpinner = new Spinner(this);
        ArrayAdapter<String> regionAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                Arrays.asList("All", "1", "2", "3"));
        regionAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        regionSpinner.setAdapter(regionAdapter);
        regionSpinner.setSelection(StationSettings.iaruRegion(this), false);
        regionSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                StationSettings.setIaruRegion(SettingsActivity.this, position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        autoGrid.setPadding(0, 0, 32, 0);

        LinearLayout stationRow = new LinearLayout(this);
        stationRow.setOrientation(LinearLayout.HORIZONTAL);
        stationRow.addView(formPair("My Call:", callEdit));
        stationRow.addView(formPair("My Grid:", gridEdit));
        stationRow.addView(autoGrid);
        stationRow.addView(formPair("IARU Region:", regionSpinner));
        HorizontalScrollView stationScroll = new HorizontalScrollView(this);
        stationScroll.addView(stationRow);
        station.addView(stationScroll);

        Spinner type2Spinner = new Spinner(this);
        ArrayAdapter<String> type2Adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                Arrays.asList("Full call in Tx1", "Full call in Tx3", "Full call in Tx5 only"));
        type2Adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        type2Spinner.setAdapter(type2Adapter);
        type2Spinner.setSelection(StationSettings.type2MsgGen(this), false);
        type2Spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                StationSettings.setType2MsgGen(SettingsActivity.this, position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        addFormRow(station, "Message generation for type 2 compound callsign holders:", type2Spinner);

        // display_group_box: a 2-column QGridLayout of checkboxes, with the Font buttons occupying
        // column 1's top rows (rowspan 4) -- see Configuration.ui row/column indices.
        LinearLayout display = beginGroupBox(page, "Display");
        GridLayout displayGrid = beginCheckboxGrid(display, 2);
        addGridCheckbox(displayGrid, 0, 0, 1, "Start new period decodes at top",
                StationSettings.startNewPeriodAtTop(this), checked -> StationSettings.setStartNewPeriodAtTop(this, checked));
        LinearLayout fontButtons = new LinearLayout(this);
        fontButtons.setOrientation(LinearLayout.VERTICAL);
        // Real app's font_push_button/decoded_text_font_push_button: each opens a QFontDialog.
        addButtonRow(fontButtons, "Font...", this::showAppFontDialog);
        addButtonRow(fontButtons, "Decoded Text Font...", this::showDecodedTextFontDialog);
        GridLayout.LayoutParams fontParams = new GridLayout.LayoutParams(
                GridLayout.spec(0, 4), GridLayout.spec(1, 1, 1f));
        fontButtons.setLayoutParams(fontParams);
        displayGrid.addView(fontButtons);
        addGridCheckbox(displayGrid, 1, 0, 1, "Blank line between decoding periods",
                StationSettings.blankLineBetweenPeriods(this), checked -> StationSettings.setBlankLineBetweenPeriods(this, checked));
        addGridCheckbox(displayGrid, 2, 0, 1, "Display distance in miles",
                StationSettings.miles(this), checked -> StationSettings.setMiles(this, checked));
        addGridCheckbox(displayGrid, 3, 0, 1, "Tx messages to Rx frequency window",
                StationSettings.txMessagesToRxWindow(this), checked -> StationSettings.setTxMessagesToRxWindow(this, checked));
        addGridCheckbox(displayGrid, 4, 0, 1, "Show DXCC, grid, and worked-before status",
                StationSettings.showDxcc(this), checked -> StationSettings.setShowDxcc(this, checked));
        addGridCheckbox(displayGrid, 4, 1, 1, "Show principal prefix instead of country name",
                StationSettings.principalPrefix(this), checked -> StationSettings.setPrincipalPrefix(this, checked));
        addGridCheckbox(displayGrid, 5, 0, 1, "Highlight DX Call in message",
                StationSettings.highlightDxCallInMessage(this), checked -> StationSettings.setHighlightDxCallInMessage(this, checked));
        addGridCheckbox(displayGrid, 5, 1, 1, "Highlight DX Grid in message",
                StationSettings.highlightDxGridInMessage(this), checked -> StationSettings.setHighlightDxGridInMessage(this, checked));

        // behaviour_group_box: also a 2-column QGridLayout.
        LinearLayout behavior = beginGroupBox(page, "Behavior");
        GridLayout behaviorGrid = beginCheckboxGrid(behavior, 2);
        addGridCheckbox(behaviorGrid, 0, 0, 1, "Monitor off at startup",
                StationSettings.monitorOffAtStartup(this), checked -> StationSettings.setMonitorOffAtStartup(this, checked));
        addGridCheckbox(behaviorGrid, 0, 1, 1, "Enable VHF and submode features",
                StationSettings.enableVhfFeatures(this), checked -> StationSettings.setEnableVhfFeatures(this, checked));
        addGridCheckbox(behaviorGrid, 1, 0, 1, "Monitor returns to last used frequency",
                StationSettings.monitorLastUsed(this), checked -> StationSettings.setMonitorLastUsed(this, checked));
        addGridCheckbox(behaviorGrid, 1, 1, 1, "Allow Tx frequency changes while transmitting",
                StationSettings.txQsyAllowed(this), checked -> StationSettings.setTxQsyAllowed(this, checked));
        addGridCheckbox(behaviorGrid, 2, 0, 1, "Double-click on call sets Tx enable",
                StationSettings.quickCall(this), checked -> StationSettings.setQuickCall(this, checked));
        addGridCheckbox(behaviorGrid, 2, 1, 1, "Single decode",
                StationSettings.singleDecode(this), checked -> StationSettings.setSingleDecode(this, checked));
        addGridCheckbox(behaviorGrid, 3, 0, 1, "Disable Tx after sending 73",
                StationSettings.disableTxOn73(this), checked -> StationSettings.setDisableTxOn73(this, checked));
        addGridCheckbox(behaviorGrid, 3, 1, 1, "Decode after EME delay",
                StationSettings.decodeAfterEmeDelay(this), checked -> StationSettings.setDecodeAfterEmeDelay(this, checked));
        addGridCheckbox(behaviorGrid, 4, 0, 1, "Calling CQ forces Call 1st",
                StationSettings.forceCall1st(this), checked -> StationSettings.setForceCall1st(this, checked));
        addGridCheckbox(behaviorGrid, 5, 0, 1, "Alternate F1-F6 bindings",
                StationSettings.alternateF1F6(this), checked -> StationSettings.setAlternateF1F6(this, checked));
        EditText watchdogEdit = new EditText(this);
        watchdogEdit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        watchdogEdit.setText(String.valueOf(StationSettings.txWatchdogMinutes(this)));
        watchdogEdit.addTextChangedListener(new SimpleTextWatcher(text -> {
            try {
                StationSettings.setTxWatchdogMinutes(this, Integer.parseInt(text.trim()));
            } catch (NumberFormatException ignored) {
                // Leave stored value as-is until a valid number is entered.
            }
        }));
        LinearLayout watchdogPair = formPair("Tx watchdog (min, 0 = off):", watchdogEdit);
        GridLayout.LayoutParams watchdogParams = new GridLayout.LayoutParams(
                GridLayout.spec(5, 1), GridLayout.spec(1, 1, 1f));
        watchdogPair.setLayoutParams(watchdogParams);
        behaviorGrid.addView(watchdogPair);

        LinearLayout cwIdRow = new LinearLayout(this);
        cwIdRow.setOrientation(LinearLayout.HORIZONTAL);
        cwIdRow.setGravity(Gravity.CENTER_VERTICAL);
        CheckBox cwIdCheckbox = new CheckBox(this);
        cwIdCheckbox.setText("CW ID after 73");
        cwIdCheckbox.setChecked(StationSettings.cwIdAfter73(this));
        cwIdCheckbox.setOnCheckedChangeListener((b, checked) -> StationSettings.setCwIdAfter73(this, checked));
        cwIdCheckbox.setPadding(0, 0, 32, 0);
        cwIdRow.addView(cwIdCheckbox);
        EditText cwIdIntervalEdit = new EditText(this);
        cwIdIntervalEdit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        cwIdIntervalEdit.setText(String.valueOf(StationSettings.cwIdIntervalMinutes(this)));
        cwIdIntervalEdit.addTextChangedListener(new SimpleTextWatcher(text -> {
            try {
                StationSettings.setCwIdIntervalMinutes(this, Integer.parseInt(text.trim()));
            } catch (NumberFormatException ignored) {
                // Leave stored value as-is until a valid number is entered.
            }
        }));
        // Real app's horizontalLayout_9: checkbox, a stretching spacer, then the interval label +
        // spinbox -- the spacer pushes the interval control toward column 1's x-position (matching
        // Tx watchdog directly above it), not packed tight against the checkbox.
        View cwIdSpacer = new View(this);
        cwIdRow.addView(cwIdSpacer, new LinearLayout.LayoutParams(0, 0, 1f));
        cwIdRow.addView(formPair("Periodic CW ID Interval (min, 0 = off):", cwIdIntervalEdit));
        GridLayout.LayoutParams cwIdParams = new GridLayout.LayoutParams(
                GridLayout.spec(6, 1), GridLayout.spec(0, 2, 1f));
        cwIdRow.setLayoutParams(cwIdParams);
        behaviorGrid.addView(cwIdRow);
    }

    // ---- Radio --------------------------------------------------------

    private void buildRadioPage(LinearLayout page) {
        rigManager = RigConnectionHolder.get(this);

        addHeader(page, "Rig");
        addNote(page, "Rig: one selection list, same as the real app's Rig combo box -- the two "
                + "hand-rolled CAT dialects (Yaesu FT-817-style binary, Kenwood TS-480-style ASCII) "
                + "plus every rig real Hamlib 4.7.2 was built with (not a hand-picked few), including "
                + "the mcHF/RS-978's own dedicated \"M0NKA mcHF QRP\" backend (confirmed from Hamlib's "
                + "own source to speak real FT-847 CAT framing, not FT-817 -- likely why the hand-rolled "
                + "FT-817 option never keyed it).");

        TextView rigLabelView = new TextView(this);
        rigLabelView.setText("Rig:");
        rigLabelView.setPadding(0, 10, 0, 0);
        page.addView(rigLabelView);

        Spinner rigSpinner = new Spinner(this);
        page.addView(rigSpinner);

        List<String> rigLabels = new ArrayList<>();
        rigLabels.add("None");
        rigLabels.add("Yaesu FT-817 CAT (mcHF, FT-857D)");
        rigLabels.add("Kenwood TS-480 CAT (QMX, (tr)uSDX)");

        List<RigManager.HamlibRigInfo> hamlibRigs = RigManager.listHamlibRigs();
        Map<Integer, Integer> positionToHamlibModelId = new HashMap<>();
        for (RigManager.HamlibRigInfo info : hamlibRigs) {
            positionToHamlibModelId.put(rigLabels.size(), info.modelId);
            rigLabels.add(info.label + " (" + info.modelId + ")");
        }

        ArrayAdapter<String> rigAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, rigLabels);
        rigAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        rigSpinner.setAdapter(rigAdapter);

        int storedProtocol = StationSettings.rigProtocol(this);
        int storedHamlibModelId = StationSettings.hamlibModelId(this);
        int initialPosition;
        if (storedProtocol == StationSettings.RIG_PROTOCOL_YAESU_FT817) {
            initialPosition = 1;
        } else if (storedProtocol == StationSettings.RIG_PROTOCOL_KENWOOD) {
            initialPosition = 2;
        } else if (storedProtocol == StationSettings.RIG_PROTOCOL_HAMLIB && storedHamlibModelId >= 0) {
            initialPosition = 0;
            for (Map.Entry<Integer, Integer> entry : positionToHamlibModelId.entrySet()) {
                if (entry.getValue() == storedHamlibModelId) {
                    initialPosition = entry.getKey();
                    break;
                }
            }
        } else {
            initialPosition = 0;
        }
        rigSpinner.setSelection(initialPosition, false);

        rigSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Integer hamlibModelId = positionToHamlibModelId.get(position);
                int protocol;
                if (hamlibModelId != null) {
                    protocol = StationSettings.RIG_PROTOCOL_HAMLIB;
                    StationSettings.setHamlibModelId(SettingsActivity.this, hamlibModelId);
                } else if (position == 1) {
                    protocol = StationSettings.RIG_PROTOCOL_YAESU_FT817;
                } else if (position == 2) {
                    protocol = StationSettings.RIG_PROTOCOL_KENWOOD;
                } else {
                    protocol = StationSettings.RIG_PROTOCOL_NONE;
                }
                StationSettings.setRigProtocol(SettingsActivity.this, protocol);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        addIntEditText(page, "Poll Interval (s, not yet wired to the main screen -- see note below)",
                StationSettings.rigPollIntervalSeconds(this),
                seconds -> StationSettings.setRigPollIntervalSeconds(this, seconds));
        addNote(page, "The connection itself is shared with the main screen (RigConnectionHolder) "
                + "and survives leaving this tab -- connect here once, then Band/Tune/Tx on the main "
                + "screen all use it. Only the periodic poll above isn't wired up yet (no automatic "
                + "frequency/mode readback on an interval); CAT commands the app sends on their own "
                + "(retune, PTT, power) still go out immediately either way.");

        addHeader(page, "CAT Control");
        addIntEditText(page, "Baud Rate (mcHF ignores this; QMX/(tr)uSDX/FT-857D use it)",
                StationSettings.rigBaudRate(this),
                baud -> StationSettings.setRigBaudRate(this, baud));

        addSubHeader(page, "Serial Port");
        rigConnectionStatus = new TextView(this);
        rigConnectionStatus.setText(rigManager.isConnected() ? "Connected" : "Not connected");
        rigConnectionStatus.setPadding(0, 4, 0, 4);
        page.addView(rigConnectionStatus);

        rigDeviceGroup = new RadioGroup(this);
        rigDeviceGroup.setOrientation(LinearLayout.VERTICAL);
        page.addView(rigDeviceGroup);

        Button refreshButton = new Button(this);
        refreshButton.setText("Refresh USB Devices");
        refreshButton.setOnClickListener(v -> refreshUsbDeviceList());
        page.addView(refreshButton);

        LinearLayout connectRow = new LinearLayout(this);
        connectRow.setOrientation(LinearLayout.HORIZONTAL);
        Button connectButton = new Button(this);
        connectButton.setText("Connect");
        connectButton.setOnClickListener(v -> connectToSelectedUsbDevice());
        Button disconnectButton = new Button(this);
        disconnectButton.setText("Disconnect");
        disconnectButton.setOnClickListener(v -> {
            rigManager.disconnect();
            rigConnectionStatus.setText("Not connected");
        });
        connectRow.addView(connectButton);
        connectRow.addView(disconnectButton);
        page.addView(connectRow);

        refreshUsbDeviceList();

        addNote(page, "Serial Port Parameters -- takes effect on the next Connect, not live on an "
                + "already-open connection.");
        addSpinnerRow(page, "Data Bits", Arrays.asList("Seven", "Eight"),
                StationSettings.rigDataBits(this) == 7 ? 0 : 1,
                index -> StationSettings.setRigDataBits(this, index == 0 ? 7 : 8));
        addSpinnerRow(page, "Stop Bits", Arrays.asList("One", "Two"),
                StationSettings.rigStopBits(this) == 2 ? 1 : 0,
                index -> StationSettings.setRigStopBits(this, index == 0 ? 1 : 2));
        addSpinnerRow(page, "Handshake", Arrays.asList("None", "XON/XOFF", "Hardware"),
                StationSettings.rigHandshake(this),
                index -> StationSettings.setRigHandshake(this, index));
        addNote(page, "Flow control between this device and the radio's CAT interface -- usually None; "
                + "not every USB-serial chipset supports every option, so this is a best-effort request.");

        addSubHeader(page, "Force Control Lines");
        addNote(page, "A permanent idle-state override for DTR/RTS, independent of PTT Method below -- "
                + "some interfaces need one held at a fixed level the whole session (e.g. as a bias/power "
                + "line for a level converter).");
        addSpinnerRow(page, "DTR", Arrays.asList("Default", "High", "Low"),
                StationSettings.rigForceDtr(this),
                index -> StationSettings.setRigForceDtr(this, index));
        addSpinnerRow(page, "RTS", Arrays.asList("Default", "High", "Low"),
                StationSettings.rigForceRts(this),
                index -> StationSettings.setRigForceRts(this, index));

        addHeader(page, "PTT Method");
        addNote(page, "How this app keys PTT, independent of which CAT dialect (if any) controls "
                + "frequency. VOX: no PTT action at all -- the radio's own VOX keys off the audio alone. "
                + "CAT: the connected rig's own CAT command (this port's original, only behavior, and "
                + "still the only method mcHF/FT-857D/QMX/(tr)uSDX's CAT dialects support directly, since "
                + "mcHF's own firmware specifically doesn't do RTS/DTR PTT). DTR/RTS: toggle that control "
                + "line on the same open serial port -- real for any interface that wires PTT this way "
                + "instead of a CAT command.");
        addSpinnerRow(page, "PTT Method", Arrays.asList("VOX", "CAT", "DTR", "RTS"),
                StationSettings.rigPttMethod(this),
                index -> StationSettings.setRigPttMethod(this, index));
        addDisabledRow(page, "Port: same as CAT (this port manages one open USB serial device at a "
                + "time -- a separate PTT-only serial port isn't supported)");

        addHeader(page, "Transmit Audio Source");
        addDisabledRow(page, "Rear/Data / Front/Mic -- not a real CAT command for any of the three "
                + "rig families this port supports (confirmed against Hamlib's own ft817.c/kenwood.c "
                + "backends -- no RIG_LEVEL/RIG_PARM for it either); on real hardware this is a "
                + "physical front-panel menu setting, not something software can set remotely.");

        addHeader(page, "Mode");
        addNote(page, "Forces the rig's own mode, independent of whatever it's already set to -- None "
                + "(default) never sends this command at all. Re-sent every time the dial frequency is "
                + "pushed to the rig (band change, reconnect, returning to this screen), same as the "
                + "retune itself. On the Kenwood dialect (QMX/(tr)uSDX), USB and Data-Pkt are the exact "
                + "same command -- that CAT family has no distinct Data/Pkt mode code of its own.");
        addSpinnerRow(page, "Mode", Arrays.asList("None", "USB", "Data-Pkt"),
                StationSettings.rigModeSetting(this),
                index -> StationSettings.setRigModeSetting(this, index));

        addHeader(page, "Split Operation");
        addNote(page, "The real app uses Rig/Fake It for EME Doppler correction or a manual XIT "
                + "offset -- this port has neither yet, so this setting currently has no observable "
                + "effect (Tx frequency always equals Rx frequency here). Wired up as a placeholder "
                + "ahead of that future work, at the user's own request.");
        addSpinnerRow(page, "Split Operation", Arrays.asList("None", "Rig", "Fake It"),
                StationSettings.rigSplitOperation(this),
                index -> StationSettings.setRigSplitOperation(this, index));

        Button testCatButton = new Button(this);
        testCatButton.setText("Test CAT");
        testCatButton.setOnClickListener(v -> testCat());
        page.addView(testCatButton);

        Button testPttButton = new Button(this);
        testPttButton.setText("Test PTT");
        testPttButton.setOnClickListener(v -> confirmAndTestPtt());
        page.addView(testPttButton);
        addNote(page, "Test PTT keys a real, unmodulated carrier for about 1 second -- deliberately "
                + "separate from a real FT8/FT4 Tx (main screen's Tx1-6 buttons), which modulates the "
                + "keyed carrier with the real synthesized audio instead. A watchdog forces PTT back "
                + "off on a timeout no matter what, for both.");

        addDisabledRow(page, "Hamlib Version: not applicable -- this port speaks the Yaesu FT-817 "
                + "and Kenwood TS-480 CAT dialects directly, not via Hamlib.");
    }

    private void refreshUsbDeviceList() {
        rigDeviceGroup.removeAllViews();
        usbDeviceByButtonId.clear();
        List<RigManager.DeviceInfo> devices = rigManager.listAvailableDevices();
        if (devices.isEmpty()) {
            addDisabledRow(rigDeviceGroup, "No USB serial devices found");
            return;
        }
        UsbDevice connected = rigManager.connectedDevice();
        for (RigManager.DeviceInfo info : devices) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(info.label);
            option.setChecked(connected != null && sameDevice(info.device, connected));
            usbDeviceByButtonId.put(option.getId(), info.device);
            rigDeviceGroup.addView(option);
        }
    }

    /** {@link UsbDevice} doesn't override equals() -- matches on vendor/product/device IDs instead, same
     * identity a real physical device keeps across this page's own list being rebuilt from scratch. */
    private static boolean sameDevice(UsbDevice a, UsbDevice b) {
        return a.getVendorId() == b.getVendorId()
                && a.getProductId() == b.getProductId()
                && a.getDeviceId() == b.getDeviceId();
    }

    private void connectToSelectedUsbDevice() {
        UsbDevice device = usbDeviceByButtonId.get(rigDeviceGroup.getCheckedRadioButtonId());
        if (device == null) {
            Toast.makeText(this, "Pick a USB device first", Toast.LENGTH_SHORT).show();
            return;
        }
        if (StationSettings.rigProtocol(this) == StationSettings.RIG_PROTOCOL_NONE) {
            Toast.makeText(this, "Pick a rig protocol first", Toast.LENGTH_SHORT).show();
            return;
        }
        RigManager.ProtocolType protocolType = StationSettings.rigProtocolType(this);
        if (protocolType == null) {
            Toast.makeText(this, "Pick a Hamlib rig from the Rig list first", Toast.LENGTH_SHORT).show();
            return;
        }
        rigConnectionStatus.setText("Connecting...");
        rigManager.connect(device, protocolType, StationSettings.serialConfig(this), StationSettings.hamlibModelId(this), new RigManager.ResultCallback<Void>() {
            @Override
            public void onResult(Void value) {
                rigConnectionStatus.setText("Connected");
                // MainActivity's auto-reconnect on next launch prefers this exact device.
                StationSettings.setLastUsbDevice(SettingsActivity.this, device.getVendorId(), device.getProductId());
            }

            @Override
            public void onError(String message) {
                rigConnectionStatus.setText("Not connected");
                Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void testCat() {
        if (!rigManager.isConnected()) {
            Toast.makeText(this, "Connect to a rig first", Toast.LENGTH_SHORT).show();
            return;
        }
        rigManager.readFrequencyAndModeAsync(new RigManager.ResultCallback<FreqAndMode>() {
            @Override
            public void onResult(FreqAndMode value) {
                Toast.makeText(SettingsActivity.this,
                        String.format(Locale.US, "%.3f MHz %s", value.freqHz / 1_000_000.0, value.mode),
                        Toast.LENGTH_LONG).show();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void confirmAndTestPtt() {
        if (!rigManager.isConnected()) {
            Toast.makeText(this, "Connect to a rig first", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Key PTT?")
                .setMessage("This keys a real, unmodulated carrier on the rig for about 1 second. "
                        + "Make sure an antenna or dummy load is connected and it's safe to transmit.")
                .setPositiveButton("Key PTT", (dialog, which) -> rigManager.testPtt(new RigManager.ResultCallback<Void>() {
                    @Override
                    public void onResult(Void value) {
                        Toast.makeText(SettingsActivity.this, "PTT test OK", Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(String message) {
                        Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Deliberately does NOT disconnect: rigManager is RigConnectionHolder's
        // shared instance now, so MainActivity's TxEngine needs it to stay
        // connected after this screen closes. Disconnecting is the explicit
        // "Disconnect" button's job.
    }

    // ---- Audio ----------------------------------------------------------

    private void buildAudioPage(LinearLayout page) {
        addHeader(page, "Soundcard");
        addSubHeader(page, "Input");
        audioDeviceGroup = new RadioGroup(this);
        audioDeviceGroup.setOrientation(LinearLayout.VERTICAL);
        page.addView(audioDeviceGroup);
        populateAudioDevices();
        Button refresh = new Button(this);
        refresh.setText("Refresh devices");
        refresh.setOnClickListener(v -> populateAudioDevices());
        page.addView(refresh);

        addSubHeader(page, "Output");
        addNote(page, "Where the real app plays Tx audio to key your radio's mic/line input -- "
                + "e.g. a USB audio interface. Picking the wrong device here is why CAT can key "
                + "PTT (a separate, serial path) while no actual tone reaches the radio.");
        audioOutputDeviceGroup = new RadioGroup(this);
        audioOutputDeviceGroup.setOrientation(LinearLayout.VERTICAL);
        page.addView(audioOutputDeviceGroup);
        populateAudioOutputDevices();
        Button refreshOutput = new Button(this);
        refreshOutput.setText("Refresh devices");
        refreshOutput.setOnClickListener(v -> populateAudioOutputDevices());
        page.addView(refreshOutput);
        addDisabledRow(page, "Input Channels: Mono (fixed -- the decode engine requires mono)");
        addNote(page, "Output Channels controls which physical channel(s) the synthesized Tx tone "
                + "actually comes out of -- real on interfaces/cables that only wire one channel "
                + "through to the radio's audio input. Mono relies on the OS to route a single-channel "
                + "stream; Left/Right/Both instead build a real discrete stereo frame. Getting this "
                + "wrong looks exactly like \"CAT keys the radio but no RF comes out\" even with the "
                + "right output device picked above.");
        addSpinnerRow(page, "Output Channels", Arrays.asList("Mono", "Left", "Right", "Both"),
                StationSettings.audioOutputChannel(this),
                index -> StationSettings.setAudioOutputChannel(this, index));

        addHeader(page, "Save Directory");
        addDisabledRow(page, "Location: not applicable (no WAV/log saving in this port yet)");

        addHeader(page, "AzEl Directory");
        addDisabledRow(page, "Location: not applicable (no satellite/az-el tracking in this port)");

        addHeader(page, "Remember power settings by band");
        addNote(page, "Real, Hamlib-only (see the main screen's RF Pwr slider, next to Band) -- the two "
                + "hand-rolled CAT dialects have no power-level command at all. Transmit remembers the "
                + "power last used on each band for normal operation; Tune remembers a separate "
                + "(typically lower) power for Tune, restored automatically before Tune keys and handed "
                + "back to the Transmit power once Tune stops.");
        addCheckbox(page, "Transmit", StationSettings.rememberPowerTransmit(this),
                checked -> StationSettings.setRememberPowerTransmit(this, checked));
        addCheckbox(page, "Tune", StationSettings.rememberPowerTune(this),
                checked -> StationSettings.setRememberPowerTune(this, checked));
    }

    private void populateAudioDevices() {
        audioDeviceGroup.removeAllViews();
        deviceByButtonId.clear();

        int preferredId = StationSettings.preferredAudioDeviceId(this);

        RadioButton defaultOption = new RadioButton(this);
        defaultOption.setId(View.generateViewId());
        defaultOption.setText("System default");
        defaultOption.setChecked(preferredId == StationSettings.NO_DEVICE_ID);
        audioDeviceGroup.addView(defaultOption);

        AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        for (AudioDeviceInfo device : audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(deviceLabel(device));
            option.setChecked(device.getId() == preferredId);
            audioDeviceGroup.addView(option);
            deviceByButtonId.put(option.getId(), device);
        }

        audioDeviceGroup.setOnCheckedChangeListener((group, checkedId) -> {
            AudioDeviceInfo device = deviceByButtonId.get(checkedId);
            int deviceId = (device != null) ? device.getId() : StationSettings.NO_DEVICE_ID;
            StationSettings.setPreferredAudioDeviceId(this, deviceId);
        });
    }

    private void populateAudioOutputDevices() {
        audioOutputDeviceGroup.removeAllViews();
        outputDeviceByButtonId.clear();

        int preferredId = StationSettings.preferredAudioOutputDeviceId(this);

        RadioButton defaultOption = new RadioButton(this);
        defaultOption.setId(View.generateViewId());
        defaultOption.setText("System default");
        defaultOption.setChecked(preferredId == StationSettings.NO_DEVICE_ID);
        audioOutputDeviceGroup.addView(defaultOption);

        AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        for (AudioDeviceInfo device : audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(deviceLabel(device));
            option.setChecked(device.getId() == preferredId);
            audioOutputDeviceGroup.addView(option);
            outputDeviceByButtonId.put(option.getId(), device);
        }

        audioOutputDeviceGroup.setOnCheckedChangeListener((group, checkedId) -> {
            AudioDeviceInfo device = outputDeviceByButtonId.get(checkedId);
            int deviceId = (device != null) ? device.getId() : StationSettings.NO_DEVICE_ID;
            StationSettings.setPreferredAudioOutputDeviceId(this, deviceId);
        });
    }

    private static String deviceLabel(AudioDeviceInfo device) {
        CharSequence productName = device.getProductName();
        String name = (productName == null || productName.length() == 0)
                ? "Unnamed device" : productName.toString();
        return name + " (" + deviceTypeLabel(device.getType()) + ")";
    }

    private static String deviceTypeLabel(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BUILTIN_MIC:
                return "built-in mic";
            case AudioDeviceInfo.TYPE_USB_DEVICE:
                return "USB";
            case AudioDeviceInfo.TYPE_USB_HEADSET:
                return "USB audio";
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                return "wired headset";
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                return "Bluetooth";
            default:
                return "device";
        }
    }

    // ---- Tx Macros ------------------------------------------------------

    private void buildTxMacrosPage(LinearLayout page) {
        addNote(page, "Free-text Tx macros (separate from the Tx1-6 standard templates on the main screen). Just storage for now -- there's no Tx audio synthesizer in this port yet to actually send them.");
        addEditableList(page, StationSettings.freeTextMacros(this),
                macros -> StationSettings.setFreeTextMacros(this, macros));
    }

    // ---- Reporting ------------------------------------------------------

    private void buildReportingPage(LinearLayout page) {
        addNote(page, "PSK Reporter and the UDP server need network spotting/a local network listener this port doesn't have. Logging itself is real -- the main screen's Log QSO button appends to the same ADIF file this app reads for Colors' New Call/New Grid/Worked B4 highlighting.");
        addHeader(page, "Logging");
        TextView logFileLabel = new TextView(this);
        logFileLabel.setText("Log file: " + AdifLog.currentLocationLabel(this));
        page.addView(logFileLabel);
        addNote(page, "By default this app keeps its own log (wsjtx_log_android.adi, visible in any file manager under Downloads) separate from a real WSJT-X/WSJT-Z install's wsjtx_log.adi, since Android would silently rename this app's copy the moment a second file by that exact name showed up in the same folder. If the desktop log now also lives in Downloads (e.g. synced over from another device), use Link below to point this app directly at that same file -- every QSO logged here then lands in the one shared file, not a separate copy. Import instead does a one-time copy-in, for when you don't want an ongoing shared link.");
        Button linkButton = new Button(this);
        linkButton.setText(AdifLog.linkedUri(this) != null ? "Change linked log file..." : "Link external log file...");
        linkButton.setOnClickListener(v -> linkLogLauncher.launch(new String[] {"*/*"}));
        page.addView(linkButton);
        if (AdifLog.linkedUri(this) != null) {
            Button unlinkButton = new Button(this);
            unlinkButton.setText("Unlink (use this app's own log again)");
            unlinkButton.setOnClickListener(v -> {
                AdifLog.clearLinkedFile(this);
                Toast.makeText(this, "Unlinked -- back to " + AdifLog.DISPLAY_LOCATION, Toast.LENGTH_LONG).show();
                recreate();
            });
            page.addView(unlinkButton);
        }
        Button importButton = new Button(this);
        importButton.setText("Import existing log...");
        importButton.setOnClickListener(v -> importLogLauncher.launch(new String[] {"*/*"}));
        page.addView(importButton);
        addDisabledCheckbox(page, "Prompt me to log QSO");
        addDisabledCheckbox(page, "Log automatically (contesting only)");
        addDisabledCheckbox(page, "Convert mode to RTTY");
        addCheckbox(page, "dB reports to comments", StationSettings.reportInComments(this),
                checked -> StationSettings.setReportInComments(this, checked));
        addDisabledCheckbox(page, "Clear DX call and grid after logging");
        addEditText(page, "Op Call", StationSettings.opCall(this),
                text -> StationSettings.setOpCall(this, text));

        addHeader(page, "Network Services");
        addDisabledCheckbox(page, "Enable PSK Reporter Spotting");
        addDisabledCheckbox(page, "Use TCP/IP connection");
        addDisabledCheckbox(page, "Enable PSK Reporter band activity feedback (restart required)");
        addDisabledRow(page, "Decoded text highlight style: Underline");

        addHeader(page, "UDP Server");
        addDisabledRow(page, "UDP Server: 127.0.0.1");
        addDisabledRow(page, "UDP Server port number: 2237");
        addDisabledRow(page, "Outgoing interfaces");
        addDisabledRow(page, "Multicast TTL: 1");
        addDisabledCheckbox(page, "Accept UDP requests");
        addDisabledCheckbox(page, "Notify on accepted UDP request");
        addDisabledCheckbox(page, "Accepted UDP request restores window");

        addHeader(page, "Secondary UDP Server (deprecated)");
        addDisabledCheckbox(page, "Enable logged contact ADIF broadcast");
        addDisabledRow(page, "Server name or IP address: 127.0.0.1");
        addDisabledRow(page, "Server port number: 2333");
    }

    /** Import existing log... result: a one-shot read grant on whatever file the user picked, regardless of where scoped storage would otherwise hide it from this app. */
    private void onLogFilePicked(Uri uri) {
        if (uri == null) {
            return;
        }
        try {
            AdifLog.importFrom(this, uri);
            Toast.makeText(this, "Imported into " + AdifLog.currentLocationLabel(this), Toast.LENGTH_LONG).show();
        } catch (IOException e) {
            Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** Link external log file... result: an ongoing read+write link, not a one-shot copy -- every future read/append/import goes straight to this file from now on. */
    private void onLogFileLinked(Uri uri) {
        if (uri == null) {
            return;
        }
        AdifLog.setLinkedFile(this, uri);
        Toast.makeText(this, AdifLog.currentLocationLabel(this) + " -- this app and the desktop log now share one file", Toast.LENGTH_LONG).show();
        recreate();
    }

    // ---- Frequencies ------------------------------------------------------

    private void buildFrequenciesPage(LinearLayout page) {
        addHeader(page, "Frequency Calibration");
        addNote(page, "Only meaningful with real CAT-controlled frequency readout, which this port doesn't have.");
        addDisabledRow(page, "Slope: 0.0000 ppm");
        addDisabledRow(page, "Intercept: 0.00 Hz");

        addHeader(page, "Working Frequencies");
        addNote(page, "A reference table of standard frequencies by IARU region/mode -- not yet implemented.");

        addHeader(page, "Station Information");
        addNote(page, "Per-band antenna/offset table -- not yet implemented.");
    }

    // ---- Colors ------------------------------------------------------

    private void buildColorsPage(LinearLayout page) {
        addHeader(page, "Decode Highlighting");
        addNote(page, "Every checkbox below is real now, all backed by the same ADIF log (see the Reporting tab for where that file lives) plus cty.dat for the DXCC/continent/zone lookups -- Rescan ADIF Log and Download Latest CTY.dat below refresh those two data sources on demand. My Call in message always wins over every other category, matching the real app's own displaytext.cpp; the rest apply in the same priority order as the real app's own default list (models/DecodeHighlightingModel.cpp), highest first.");
        addCheckbox(page, "My Call in message", StationSettings.highlightMyCall(this),
                checked -> StationSettings.setHighlightMyCall(this, checked));
        addColorPickerRow(page, HighlightCategories.MY_CALL);
        addCheckbox(page, "New Continent", StationSettings.highlightContinent(this),
                checked -> StationSettings.setHighlightContinent(this, checked));
        addColorPickerRow(page, HighlightCategories.CONTINENT);
        addCheckbox(page, "New Continent on Band", StationSettings.highlightContinentOnBand(this),
                checked -> StationSettings.setHighlightContinentOnBand(this, checked));
        addColorPickerRow(page, HighlightCategories.CONTINENT_BAND);
        addCheckbox(page, "New CQ Zone", StationSettings.highlightCqZone(this),
                checked -> StationSettings.setHighlightCqZone(this, checked));
        addColorPickerRow(page, HighlightCategories.CQ_ZONE);
        addCheckbox(page, "New CQ Zone on Band", StationSettings.highlightCqZoneOnBand(this),
                checked -> StationSettings.setHighlightCqZoneOnBand(this, checked));
        addColorPickerRow(page, HighlightCategories.CQ_ZONE_BAND);
        addCheckbox(page, "New ITU Zone", StationSettings.highlightItuZone(this),
                checked -> StationSettings.setHighlightItuZone(this, checked));
        addColorPickerRow(page, HighlightCategories.ITU_ZONE);
        addCheckbox(page, "New ITU Zone on Band", StationSettings.highlightItuZoneOnBand(this),
                checked -> StationSettings.setHighlightItuZoneOnBand(this, checked));
        addColorPickerRow(page, HighlightCategories.ITU_ZONE_BAND);
        addCheckbox(page, "New DXCC", StationSettings.highlightDxcc(this),
                checked -> StationSettings.setHighlightDxcc(this, checked));
        addColorPickerRow(page, HighlightCategories.DXCC);
        addCheckbox(page, "New DXCC on Band", StationSettings.highlightDxccOnBand(this),
                checked -> StationSettings.setHighlightDxccOnBand(this, checked));
        addColorPickerRow(page, HighlightCategories.DXCC_BAND);
        addCheckbox(page, "New Grid", StationSettings.highlightNewGrid(this),
                checked -> StationSettings.setHighlightNewGrid(this, checked));
        addColorPickerRow(page, HighlightCategories.NEW_GRID);
        addCheckbox(page, "New Grid on Band", StationSettings.highlightNewGridOnBand(this),
                checked -> StationSettings.setHighlightNewGridOnBand(this, checked));
        addColorPickerRow(page, HighlightCategories.NEW_GRID_BAND);
        addCheckbox(page, "New Call", StationSettings.highlightNewCall(this),
                checked -> StationSettings.setHighlightNewCall(this, checked));
        addColorPickerRow(page, HighlightCategories.NEW_CALL);
        addCheckbox(page, "New Call on Band", StationSettings.highlightNewCallOnBand(this),
                checked -> StationSettings.setHighlightNewCallOnBand(this, checked));
        addColorPickerRow(page, HighlightCategories.NEW_CALL_BAND);
        addCheckbox(page, "LoTW User", StationSettings.highlightLotw(this),
                checked -> StationSettings.setHighlightLotw(this, checked));
        addColorPickerRow(page, HighlightCategories.LOTW);
        addCheckbox(page, "CQ in message", StationSettings.highlightCq(this),
                checked -> StationSettings.setHighlightCq(this, checked));
        addColorPickerRow(page, HighlightCategories.CQ);
        addCheckbox(page, "Transmitted message", StationSettings.highlightTransmitted(this),
                checked -> StationSettings.setHighlightTransmitted(this, checked));
        addColorPickerRow(page, HighlightCategories.TRANSMITTED);
        addCheckbox(page, "Worked B4", StationSettings.highlightWorkedB4(this),
                checked -> StationSettings.setHighlightWorkedB4(this, checked));
        addColorPickerRow(page, HighlightCategories.WORKED_B4);
        addNote(page, "\"Highlight current DX\" lives on the General tab (cb_highlightDX) -- its color is customizable here for consistency with every other category.");
        addColorPickerRow(page, HighlightCategories.DX);
        Button resetHighlighting = new Button(this);
        resetHighlighting.setText("Reset Highlighting");
        resetHighlighting.setOnClickListener(v -> {
            StationSettings.resetHighlightingDefaults(this);
            Toast.makeText(this, "Highlighting reset to defaults", Toast.LENGTH_SHORT).show();
            recreate();
        });
        page.addView(resetHighlighting);
        addCheckbox(page, "Highlight by Mode", StationSettings.highlightByMode(this),
                checked -> StationSettings.setHighlightByMode(this, checked));
        addCheckbox(page, "Only grid Fields sought", StationSettings.onlyGridFieldsSought(this),
                checked -> StationSettings.setOnlyGridFieldsSought(this, checked));
        addCheckbox(page, "Include extra WAE entities", StationSettings.includeWaeEntities(this),
                checked -> StationSettings.setIncludeWaeEntities(this, checked));
        addCheckbox(page, "Highlight also messages with 73 or RR73", StationSettings.highlight73(this),
                checked -> StationSettings.setHighlight73(this, checked));

        Button rescanAdif = new Button(this);
        rescanAdif.setText("Rescan ADIF Log");
        rescanAdif.setOnClickListener(v -> {
            int count = AdifLog.readAll(this).size();
            Toast.makeText(this, "Rescanned ADIF log: " + count + " QSOs found. The main screen re-reads it every time you return to it.", Toast.LENGTH_LONG).show();
        });
        page.addView(rescanAdif);

        addHeader(page, "Logbook of the World User Validation");
        addSubHeader(page, "Users CSV file URL");
        addEditText(page, "Users CSV file URL", StationSettings.lotwCsvUrl(this),
                text -> StationSettings.setLotwCsvUrl(this, text));
        Button fetchLotwNow = new Button(this);
        fetchLotwNow.setText("Fetch Now");
        page.addView(fetchLotwNow);
        addIntEditText(page, "Age of last upload less than (days)", StationSettings.lotwAgeConstraintDays(this),
                days -> StationSettings.setLotwAgeConstraintDays(this, days));
        fetchLotwNow.setOnClickListener(v -> {
            fetchLotwNow.setEnabled(false);
            LotwUsers.fetchNow(this, StationSettings.lotwCsvUrl(this),
                    () -> {
                        fetchLotwNow.setEnabled(true);
                        Toast.makeText(this, "Fetched " + LotwUsers.get(this).userCount() + " LoTW users", Toast.LENGTH_LONG).show();
                    },
                    error -> {
                        fetchLotwNow.setEnabled(true);
                        Toast.makeText(this, "LoTW fetch failed: " + error, Toast.LENGTH_LONG).show();
                    });
        });

        addHeader(page, "CTY File Download");
        TextView ctyVersionLabel = new TextView(this);
        ctyVersionLabel.setText("CTY File Version: " + CtyDatabase.get(this).version());
        page.addView(ctyVersionLabel);
        Button downloadCty = new Button(this);
        downloadCty.setText("Download Latest CTY.dat");
        downloadCty.setOnClickListener(v -> {
            downloadCty.setEnabled(false);
            CtyDatabase.downloadLatest(this,
                    () -> {
                        downloadCty.setEnabled(true);
                        ctyVersionLabel.setText("CTY File Version: " + CtyDatabase.get(this).version());
                        Toast.makeText(this, "CTY.dat updated", Toast.LENGTH_SHORT).show();
                    },
                    error -> {
                        downloadCty.setEnabled(true);
                        Toast.makeText(this, "CTY.dat download failed: " + error, Toast.LENGTH_LONG).show();
                    });
        });
        page.addView(downloadCty);
    }

    // ---- Advanced ------------------------------------------------------

    private void buildAdvancedPage(LinearLayout page) {
        addHeader(page, "JT65 VHF/UHF/Microwave decoding parameters");
        addNote(page, "JT65 isn't wired into this Android app's live decode path (only FT8/FT4 are) -- the desktop CLI port has JT65, this app doesn't yet.");
        addDisabledRow(page, "Random erasure patterns: 6");
        addDisabledRow(page, "Aggressive decoding level: 0");
        addDisabledCheckbox(page, "Two-pass decoding");

        addHeader(page, "Miscellaneous");
        addDisabledRow(page, "Degrade S/N of .wav file: 0.0 dB");
        addDisabledRow(page, "Receiver bandwidth: 4000 Hz");
        addDisabledRow(page, "Tx delay: 0.0 s");
        addDisabledRow(page, "Tone spacing: x2 / x4");
        addDisabledRow(page, "Waterfall spectra: Low sidelobes / Most sensitive");

        addHeader(page, "Special operating activity");
        addNote(page, "NA VHF/EU VHF/ARRL Field Day/FT Roundup/WW Digi/ARRL Digi/Q65 Pileup are real: Log QSO now requires and records the exchange for these, logged to a separate Cabrillo contest log (View > Contest log). Fox/Hound are selectable here (matching the real radio group) but have no engine behind them yet -- that's Phase 7.");
        List<String> specialOpLabels = new ArrayList<>();
        for (SpecialOperatingActivity op : SpecialOperatingActivity.values()) {
            specialOpLabels.add(op.label);
        }
        addSpinnerRow(page, "Special operating activity", specialOpLabels, StationSettings.specialOp(this),
                index -> StationSettings.setSpecialOp(this, index));
        addEditText(page, "ARRL Field Day exchange", StationSettings.fieldDayExchange(this),
                text -> StationSettings.setFieldDayExchange(this, text));
        addEditText(page, "FT Roundup exchange", StationSettings.rttyExchange(this),
                text -> StationSettings.setRttyExchange(this, text));
        addCheckbox(page, "CQ with individual contest name", StationSettings.cqWithContestName(this),
                checked -> StationSettings.setCqWithContestName(this, checked));
        addEditText(page, "Contest name (max 4 chars)", StationSettings.contestName(this),
                text -> StationSettings.setContestName(this, text.length() > 4 ? text.substring(0, 4) : text));
        addNote(page, "\"CQ with individual contest name\"/contest name don't change any CQ message text yet -- this port's Tx message generator has no contest-exchange awareness at all (Phase 7/Fox-Hound territory).");
        for (String label : new String[] {"SuperFox mode", "Show OTP messages"}) {
            addDisabledCheckbox(page, label);
        }

        addHeader(page, "GUI tweaks for high-resolution monitors");
        addNote(page, "Not applicable on Android.");
        addDisabledCheckbox(page, "HighDPI scaling (restart required)");
        addDisabledCheckbox(page, "Increased height of the tab widget (restart required)");
    }

    // ---- WSJT-Z ------------------------------------------------------

    private void buildWsjtzPage(LinearLayout page) {
        addHeader(page, "QRZ.com");
        addNote(page, "Needs network calls and credential storage this port doesn't have yet.");
        addDisabledRow(page, "Username");
        addDisabledRow(page, "Password");

        addHeader(page, "RX Windows");
        // Real app's Configuration.ui: cb_showDistance/cb_showBearing/cb_highlightDX live in this
        // "RX Windows" sub-tab (under the WSJT-Z-equivalent groupbox), not General's Display group
        // -- they'd been misplaced on General before this fix, which is what "same row as my call"
        // and "format not matching" turned out to also cover once Configuration.ui was re-checked.
        addCheckbox(page, "Show distance when locator is available", StationSettings.showDistance(this),
                checked -> StationSettings.setShowDistance(this, checked));
        addCheckbox(page, "Show bearing when locator is available", StationSettings.showBearing(this),
                checked -> StationSettings.setShowBearing(this, checked));
        addCheckbox(page, "Highlight current DX", StationSettings.highlightDx(this),
                checked -> StationSettings.setHighlightDx(this, checked));
        addCheckbox(page, "Band Activity click to clipboard (long-press)", StationSettings.copyOnClickBandActivity(this),
                checked -> StationSettings.setCopyOnClickBandActivity(this, checked));
        addCheckbox(page, "Remove extra characters from decodes", StationSettings.removeExtraChars(this),
                checked -> StationSettings.setRemoveExtraChars(this, checked));
        addNote(page, "This port's \"Clear RX windows when band changed\" and \"Display colours/dxcc "
                + "for all messages\" are always on (stronger than the real app's own toggles, not a gap).");
        for (String label : new String[] {
            "Display dxcc in raw view", "Show state for US callsigns", "Freeze Band Activity on mouse hover"
        }) {
            addDisabledCheckbox(page, label);
        }
        addNote(page, "\"Display dxcc in raw view\" needs a raw/undecoded view this port doesn't have; \"Show state for US callsigns\" needs a callsign-prefix-to-state database; \"Freeze on mouse hover\" has no touchscreen equivalent (there's no hover state to freeze on).");
        addDisabledRow(page, "Separator color: #777777");
        addDisabledRow(page, "Country padding: 42");

        addHeader(page, "Custom WD Timer");
        addDisabledCheckbox(page, "Custom WD Timer");
        addDisabledRow(page, "FT8: 2.00");
        addDisabledRow(page, "FT4: 1.00");
        addDisabledRow(page, "FT2: 1.00");

        addHeader(page, "Ignore List");
        addNote(page, "Callsigns here are filtered out of Band Activity -- this one is real.");
        addEditableList(page, StationSettings.ignoreList(this),
                calls -> StationSettings.setIgnoreList(this, calls));
        addIntEditText(page, "List reset interval (min, 0 = never)", StationSettings.ignoreListResetMinutes(this),
                minutes -> StationSettings.setIgnoreListResetMinutes(this, minutes));

        addHeader(page, "Debug");
        addDisabledRow(page, "Screen only / File only / Both");

        addDisabledCheckbox(page, "Find free freq after auto band/mode change");
        addDisabledRow(page, "Wide (200-3000) / Narrow (500-2000)");
        addDisabledRow(page, "Custom alert command line");
    }

    // ---- Shared widget-building helpers ------------------------------------

    private void addHeader(LinearLayout page, String title) {
        TextView header = new TextView(this);
        header.setText(title);
        header.setTypeface(null, Typeface.BOLD);
        header.setTextSize(16);
        header.setPadding(0, 28, 0, 6);
        page.addView(header);
    }

    /**
     * Real app's QGroupBox (station_group_box/display_group_box/behaviour_group_box): a bordered
     * box with its title inside, not just a bold heading floating above a plain vertical stack --
     * the General tab's three sections (Configuration.ui) are each one of these, not addHeader's
     * flat label. Returns the inner content container; callers add rows/grids to that, not to page.
     */
    private LinearLayout beginGroupBox(LinearLayout page, String title) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.groupbox_outline);
        box.setPadding(16, 4, 16, 8);
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        boxParams.topMargin = 10;
        box.setLayoutParams(boxParams);

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTypeface(null, Typeface.BOLD);
        titleView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        titleView.setPadding(0, 0, 0, 4);
        box.addView(titleView);

        page.addView(box);
        return box;
    }

    /**
     * Real app's QFormLayout pairs (callsign_label+callsign_line_edit, label_12+region_combo_box,
     * ...): label immediately to the left of its control on one row, not stacked above it (that
     * was addEditText's own shape, still used by every other tab -- this is General-tab-specific,
     * matching Configuration.ui's station_group_box exactly). wrap_content on both sides, like Qt's
     * own form rows, so several can sit side by side in one horizontal row (see
     * buildGeneralPage's Station Details row: Call/Grid/AutoGrid/IARU Region are all one QHBoxLayout
     * of sibling QFormLayouts in the real app, not one control per line).
     */
    private LinearLayout formPair(String label, View control) {
        LinearLayout pair = new LinearLayout(this);
        pair.setOrientation(LinearLayout.HORIZONTAL);
        pair.setPadding(0, 0, 16, 0);
        pair.setGravity(Gravity.CENTER_VERTICAL);
        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        labelView.setPadding(0, 0, 4, 0);
        pair.addView(labelView);
        pair.addView(control);
        return pair;
    }

    /** A full-width form row (label left, control taking the remaining width) -- used for the
     * General tab's single-row form fields (Message generation, Tx watchdog) that span the whole
     * group box width instead of sharing a row with others. */
    private void addFormRow(LinearLayout group, String label, View control) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 4, 0, 2);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        labelView.setPadding(0, 0, 8, 0);
        row.addView(labelView);
        LinearLayout.LayoutParams controlParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        control.setLayoutParams(controlParams);
        row.addView(control);
        group.addView(row);
    }

    /** Real app's QGridLayout checkbox clusters (display_group_box/behaviour_group_box: two
     * columns of checkboxes side by side, not addCheckbox's one-per-line stack). Wrapped in a
     * HorizontalScrollView, same fix as Station Details' own row: a portrait phone's width can't
     * fit both columns, and without this the second column (including the Font/Decoded Text Font
     * buttons) was cut off past the screen edge with no way to reach it at all -- confirmed live. */
    private GridLayout beginCheckboxGrid(LinearLayout group, int columnCount) {
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(columnCount);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.addView(grid);
        group.addView(scroll);
        return grid;
    }

    private CheckBox addGridCheckbox(GridLayout grid, int row, int col, int colspan, String label,
            boolean initialValue, BoolConsumer onChange) {
        CheckBox checkBox = new CheckBox(this);
        checkBox.setText(label);
        checkBox.setChecked(initialValue);
        checkBox.setOnCheckedChangeListener((button, checked) -> onChange.accept(checked));
        GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                GridLayout.spec(row, 1), GridLayout.spec(col, colspan, 1f));
        params.setMargins(2, 0, 12, 0);
        checkBox.setLayoutParams(params);
        grid.addView(checkBox);
        return checkBox;
    }

    private void addSubHeader(LinearLayout page, String title) {
        TextView header = new TextView(this);
        header.setText(title);
        header.setTypeface(null, Typeface.BOLD);
        header.setPadding(0, 10, 0, 2);
        page.addView(header);
    }

    private void addNote(LinearLayout page, String text) {
        TextView note = new TextView(this);
        note.setText(text);
        note.setTextSize(12);
        note.setPadding(0, 0, 0, 8);
        page.addView(note);
    }

    private void addDisabledRow(LinearLayout page, String label) {
        TextView row = new TextView(this);
        row.setText(label);
        row.setEnabled(false);
        row.setPadding(0, 6, 0, 6);
        page.addView(row);
    }

    /** Real app's font_push_button/decoded_text_font_push_button: a plain button that opens a dialog. */
    private void addButtonRow(LinearLayout page, String label, Runnable onClick) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> onClick.run());
        page.addView(button);
    }

    /** Generic Android family names that actually render distinctly on stock Android (no bundled
     * font files), used in place of the real QFontDialog's live system font list. */
    private static final List<String> APP_FONT_FAMILIES = Arrays.asList(
            "sans-serif", "sans-serif-condensed", "sans-serif-medium", "sans-serif-light",
            "sans-serif-black", "sans-serif-thin", "serif", "serif-monospace", "monospace",
            "casual", "cursive");

    /** Real app's decoded_text_font_push_button passes {@code QFontDialog::MonospacedFonts},
     * restricting its family list to monospaced fonts only -- Android's own distinct named
     * monospace families are limited to these two. */
    private static final List<String> DECODED_TEXT_FONT_FAMILIES = Arrays.asList(
            "monospace", "serif-monospace");

    private static final class FontSpec {
        String family;
        boolean bold;
        boolean italic;
        boolean strikeout;
        boolean underline;
        int sizeSp;

        FontSpec(String family, boolean bold, boolean italic, boolean strikeout, boolean underline, int sizeSp) {
            this.family = family;
            this.bold = bold;
            this.italic = italic;
            this.strikeout = strikeout;
            this.underline = underline;
            this.sizeSp = sizeSp;
        }
    }

    /**
     * Real app's QFontDialog ("Select Font" for the application font, "WSJT-X Decoded Text Font
     * Chooser" for Band Activity/Rx Frequency, restricted to monospaced families): a Font family
     * list (filterable), a Font style list, a Size list, Strikeout/Underline Effects checkboxes,
     * and a live Sample preview -- not a bare size slider or a 3-item spinner. Shared by both
     * Font... and Decoded Text Font..., since the real app uses the same dialog widget for both.
     */
    private void showFontPickerDialog(String title, List<String> families, FontSpec initial,
            java.util.function.Consumer<FontSpec> onApply) {
        FontSpec draft = new FontSpec(initial.family, initial.bold, initial.italic,
                initial.strikeout, initial.underline, initial.sizeSp);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 16, 24, 0);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);

        // --- Font family (filterable list) ---
        LinearLayout familyCol = new LinearLayout(this);
        familyCol.setOrientation(LinearLayout.VERTICAL);
        familyCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f));
        addSubHeader(familyCol, "Font");
        EditText familyFilter = new EditText(this);
        familyCol.addView(familyFilter);
        ArrayAdapter<String> familyAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_single_choice, new ArrayList<>(families));
        ListView familyList = new ListView(this);
        familyList.setAdapter(familyAdapter);
        familyList.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        familyList.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        int initialFamilyIndex = families.indexOf(draft.family);
        familyList.setItemChecked(Math.max(0, initialFamilyIndex), true);
        familyCol.addView(familyList);
        topRow.addView(familyCol);

        // --- Font style ---
        LinearLayout styleCol = new LinearLayout(this);
        styleCol.setOrientation(LinearLayout.VERTICAL);
        styleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        addSubHeader(styleCol, "Font style");
        List<String> styles = Arrays.asList("Regular", "Bold", "Italic", "Bold Italic");
        ArrayAdapter<String> styleAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_single_choice, styles);
        ListView styleList = new ListView(this);
        styleList.setAdapter(styleAdapter);
        styleList.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        styleList.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        int initialStyleIndex = draft.bold && draft.italic ? 3 : draft.italic ? 2 : draft.bold ? 1 : 0;
        styleList.setItemChecked(initialStyleIndex, true);
        styleCol.addView(styleList);
        topRow.addView(styleCol);

        // --- Size (editable value + preset list, like the real dialog's own size combo) ---
        LinearLayout sizeCol = new LinearLayout(this);
        sizeCol.setOrientation(LinearLayout.VERTICAL);
        sizeCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        addSubHeader(sizeCol, "Size");
        EditText sizeInput = new EditText(this);
        sizeInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        sizeInput.setText(String.valueOf(draft.sizeSp));
        sizeCol.addView(sizeInput);
        List<String> sizes = Arrays.asList("6", "7", "8", "9", "10", "11", "12", "14", "16", "18", "20", "24");
        ArrayAdapter<String> sizeAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_single_choice, sizes);
        ListView sizeList = new ListView(this);
        sizeList.setAdapter(sizeAdapter);
        sizeList.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        sizeList.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        int initialSizeIndex = sizes.indexOf(String.valueOf(draft.sizeSp));
        if (initialSizeIndex >= 0) {
            sizeList.setItemChecked(initialSizeIndex, true);
        }
        sizeCol.addView(sizeList);
        topRow.addView(sizeCol);

        root.addView(topRow);

        // --- Effects (+ Writing System below it) on the left, Sample box on the right -- matching
        // the real dialog's own layout: these two sit side by side under the Font/Font style+Size
        // row, not stacked one after another full-width.
        LinearLayout middleRow = new LinearLayout(this);
        middleRow.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout effectsCol = new LinearLayout(this);
        effectsCol.setOrientation(LinearLayout.VERTICAL);
        effectsCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f));
        addSubHeader(effectsCol, "Effects");
        CheckBox strikeoutCheck = new CheckBox(this);
        strikeoutCheck.setText("Strikeout");
        strikeoutCheck.setChecked(draft.strikeout);
        effectsCol.addView(strikeoutCheck);
        CheckBox underlineCheck = new CheckBox(this);
        underlineCheck.setText("Underline");
        underlineCheck.setChecked(draft.underline);
        effectsCol.addView(underlineCheck);
        addSubHeader(effectsCol, "Writing System");
        Spinner writingSystemSpinner = new Spinner(this);
        ArrayAdapter<String> writingSystemAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, Arrays.asList("Any"));
        writingSystemAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        writingSystemSpinner.setAdapter(writingSystemAdapter);
        writingSystemSpinner.setEnabled(false);
        effectsCol.addView(writingSystemSpinner);
        middleRow.addView(effectsCol);

        LinearLayout sampleCol = new LinearLayout(this);
        sampleCol.setOrientation(LinearLayout.VERTICAL);
        sampleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f));
        addSubHeader(sampleCol, "Sample");
        FrameLayout sampleBox = new FrameLayout(this);
        sampleBox.setBackgroundResource(R.drawable.groupbox_outline);
        sampleBox.setPadding(24, 24, 24, 24);
        TextView sampleText = new TextView(this);
        sampleText.setText("AaBbYyZz");
        sampleBox.addView(sampleText);
        sampleCol.addView(sampleBox);
        middleRow.addView(sampleCol);

        root.addView(middleRow);

        Runnable refreshSample = () -> {
            int style = (draft.bold ? Typeface.BOLD : Typeface.NORMAL)
                    | (draft.italic ? Typeface.ITALIC : Typeface.NORMAL);
            sampleText.setTypeface(Typeface.create(draft.family, style), style);
            sampleText.setTextSize(draft.sizeSp);
            int flags = sampleText.getPaintFlags()
                    & ~(android.graphics.Paint.STRIKE_THRU_TEXT_FLAG | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
            if (draft.strikeout) {
                flags |= android.graphics.Paint.STRIKE_THRU_TEXT_FLAG;
            }
            if (draft.underline) {
                flags |= android.graphics.Paint.UNDERLINE_TEXT_FLAG;
            }
            sampleText.setPaintFlags(flags);
        };
        refreshSample.run();

        familyList.setOnItemClickListener((parent, view, position, id) -> {
            draft.family = familyAdapter.getItem(position);
            refreshSample.run();
        });
        styleList.setOnItemClickListener((parent, view, position, id) -> {
            draft.bold = position == 1 || position == 3;
            draft.italic = position == 2 || position == 3;
            refreshSample.run();
        });
        sizeList.setOnItemClickListener((parent, view, position, id) -> {
            try {
                draft.sizeSp = Integer.parseInt(sizeAdapter.getItem(position));
                sizeInput.setText(String.valueOf(draft.sizeSp));
                refreshSample.run();
            } catch (NumberFormatException ignored) {
                // Unreachable: every entry in `sizes` parses cleanly.
            }
        });
        sizeInput.addTextChangedListener(new SimpleTextWatcher(text -> {
            try {
                draft.sizeSp = Integer.parseInt(text.trim());
                refreshSample.run();
            } catch (NumberFormatException ignored) {
                // Leave the draft size as-is until the field holds a valid number again.
            }
        }));
        strikeoutCheck.setOnCheckedChangeListener((button, checked) -> {
            draft.strikeout = checked;
            refreshSample.run();
        });
        underlineCheck.setOnCheckedChangeListener((button, checked) -> {
            draft.underline = checked;
            refreshSample.run();
        });
        familyFilter.addTextChangedListener(new SimpleTextWatcher(text -> familyAdapter.getFilter().filter(text)));

        // The real dialog is considerably wider than a default AlertDialog, and taller than one
        // screen once Effects/Sample are included -- a narrow fixed-width AlertDialog wrapped the
        // three list columns' text and clipped everything below the Font/Font style/Size row.
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(scroll)
                .setPositiveButton("OK", (d, which) -> onApply.accept(draft))
                .setNegativeButton("Cancel", null)
                .create();
        dialog.show();
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            window.setLayout((int) (metrics.widthPixels * 0.92), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    /** Real app's font_push_button ("Select Font"): the application-wide font. Family/style/
     * Effects are applied by walking every Activity's view tree (see {@link StationSettings
     * #applyAppFont}); size is applied as an overall sp scale via {@link Configuration#fontScale}
     * (the one part Android can change before layout inflation, not after), so this dialog's size
     * is converted to/from that percentage using a 12sp reference point. */
    private void showAppFontDialog() {
        int initialSizeSp = Math.round(StationSettings.appFontScalePercent(this) * 12 / 100f);
        showFontPickerDialog("Select Font", APP_FONT_FAMILIES,
                new FontSpec(StationSettings.appFontFamily(this), StationSettings.appFontBold(this),
                        StationSettings.appFontItalic(this), StationSettings.appFontStrikeout(this),
                        StationSettings.appFontUnderline(this), initialSizeSp),
                result -> {
                    StationSettings.setAppFontFamily(this, result.family);
                    StationSettings.setAppFontBold(this, result.bold);
                    StationSettings.setAppFontItalic(this, result.italic);
                    StationSettings.setAppFontStrikeout(this, result.strikeout);
                    StationSettings.setAppFontUnderline(this, result.underline);
                    StationSettings.setAppFontScalePercent(this, Math.round(result.sizeSp * 100f / 12));
                    recreate();
                });
    }

    /** Real app's decoded_text_font_push_button ("WSJT-X Decoded Text Font Chooser"), applied to
     * Band Activity/Rx Frequency by {@link MainActivity#applyDecodedTextFont()}, no recreate needed. */
    private void showDecodedTextFontDialog() {
        showFontPickerDialog("WSJT-X Decoded Text Font Chooser", DECODED_TEXT_FONT_FAMILIES,
                new FontSpec(StationSettings.decodedTextFontFamily(this), StationSettings.decodedTextBold(this),
                        StationSettings.decodedTextItalic(this), StationSettings.decodedTextStrikeout(this),
                        StationSettings.decodedTextUnderline(this), StationSettings.decodedTextSizeSp(this)),
                result -> {
                    StationSettings.setDecodedTextFontFamily(this, result.family);
                    StationSettings.setDecodedTextBold(this, result.bold);
                    StationSettings.setDecodedTextItalic(this, result.italic);
                    StationSettings.setDecodedTextStrikeout(this, result.strikeout);
                    StationSettings.setDecodedTextUnderline(this, result.underline);
                    StationSettings.setDecodedTextSizeSp(this, result.sizeSp);
                });
    }

    private void addDisabledCheckbox(LinearLayout page, String label) {
        CheckBox checkBox = new CheckBox(this);
        checkBox.setText(label);
        checkBox.setEnabled(false);
        page.addView(checkBox);
    }

    private interface TextConsumer {
        void accept(String text);
    }

    private interface BoolConsumer {
        void accept(boolean value);
    }

    private interface IntConsumer {
        void accept(int value);
    }

    private interface ListConsumer {
        void accept(List<String> values);
    }

    /** Real app's QFormLayout rows (label always to the left of the field, e.g. my_callsign_line_edit's
     * "Callsign:" label): a hint alone disappears the moment the field is pre-filled, which every row
     * in this page is -- confirmed live, "My Call"/"My Grid" read as bare unlabeled boxes with no
     * caption at all once populated. A persistent TextView avoids that, same fix already applied to
     * the Log QSO dialog's Call field. */
    private void addEditText(LinearLayout page, String hint, String initialValue, TextConsumer onChange) {
        TextView labelView = new TextView(this);
        labelView.setText(hint);
        labelView.setPadding(0, 10, 0, 0);
        page.addView(labelView);

        EditText editText = new EditText(this);
        editText.setText(initialValue);
        editText.addTextChangedListener(new SimpleTextWatcher(text -> onChange.accept(text)));
        page.addView(editText);
    }

    private void addIntEditText(LinearLayout page, String label, int initialValue, IntConsumer onChange) {
        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setPadding(0, 10, 0, 0);
        page.addView(labelView);

        EditText editText = new EditText(this);
        editText.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        editText.setText(String.valueOf(initialValue));
        editText.addTextChangedListener(new SimpleTextWatcher(text -> {
            try {
                onChange.accept(Integer.parseInt(text.trim()));
            } catch (NumberFormatException ignored) {
                // Leave the stored value as-is until the user finishes typing a valid number.
            }
        }));
        page.addView(editText);
    }

    private void addCheckbox(LinearLayout page, String label, boolean initialValue, BoolConsumer onChange) {
        CheckBox checkBox = new CheckBox(this);
        checkBox.setText(label);
        checkBox.setChecked(initialValue);
        checkBox.setOnCheckedChangeListener((button, checked) -> onChange.accept(checked));
        page.addView(checkBox);
    }

    /**
     * Settings/Colors' per-row foreground/background color pickers -- real app shows this as an
     * inline "[f/g unset]"/"[b/g unset]" suffix on each DecodeHighlightingListView row (see
     * ~/colors.png); this port shows the same unset-vs-set state as a small status line plus two
     * buttons, since a touch UI has no equivalent of double-clicking a list row to edit its color.
     */
    private void addColorPickerRow(LinearLayout page, HighlightCategories.Category category) {
        String bgKey = "highlight_" + category.key + "_bg";
        String fgKey = "highlight_" + category.key + "_fg";

        TextView status = new TextView(this);
        status.setPadding(40, 0, 0, 0);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button bgButton = new Button(this);
        bgButton.setText("Set BG\u2026");
        Button fgButton = new Button(this);
        fgButton.setText("Set FG\u2026");

        Runnable refresh = () -> {
            int bg = StationSettings.color(this, bgKey, category.defaultBg);
            int fg = StationSettings.color(this, fgKey, category.defaultFg);
            status.setText(String.format(Locale.US, "    [bg: %s] [fg: %s]",
                    bg == 0 ? "unset" : String.format(Locale.US, "#%06X", bg & 0xFFFFFF),
                    fg == 0 ? "unset" : String.format(Locale.US, "#%06X", fg & 0xFFFFFF)));
        };
        bgButton.setOnClickListener(v -> pickColor("Background: " + category.label,
                StationSettings.color(this, bgKey, category.defaultBg),
                picked -> {
                    StationSettings.setColor(this, bgKey, picked);
                    refresh.run();
                }));
        fgButton.setOnClickListener(v -> pickColor("Foreground: " + category.label,
                StationSettings.color(this, fgKey, category.defaultFg),
                picked -> {
                    StationSettings.setColor(this, fgKey, picked);
                    refresh.run();
                }));
        refresh.run();

        page.addView(status);
        row.addView(bgButton);
        row.addView(fgButton);
        page.addView(row);
    }

    /** A simple preset-palette-plus-custom-hex picker -- no color-wheel widget in this minimal-deps port, but every real-app default color plus a "None" option is always one tap away. */
    private void pickColor(String title, int current, IntConsumer onPicked) {
        int[] palette = {
                0, // None -- explicit "no override" sentinel, same meaning as the real app's "unset"
                0xFFFFCDD2, 0xFFFF0063, 0xFFFF99C2, 0xFFFFBF00, 0xFFFFE499, 0xFFA6FF00, 0xFFDDFF99,
                0xFFFF00FF, 0xFFFFAAFF, 0xFFFFF9C4, 0xFFFFCC99, 0xFFC8E6C9, 0xFF99FFFF, 0xFF990000,
                0xFFB3E5FC, 0xFFFFFF00, 0xFFE0E0E0, 0xFFFFE0B2,
                0xFFF44336, 0xFFE91E63, 0xFF9C27B0, 0xFF673AB7, 0xFF3F51B5, 0xFF2196F3, 0xFF03A9F4,
                0xFF00BCD4, 0xFF009688, 0xFF4CAF50, 0xFF8BC34A, 0xFFCDDC39, 0xFFFF9800, 0xFFFF5722,
                0xFF795548, 0xFF9E9E9E, 0xFF607D8B, 0xFF000000, 0xFFFFFFFF,
        };
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);

        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(scroll)
                .setNegativeButton("Cancel", null).create();

        for (int c : palette) {
            Button swatch = new Button(this);
            boolean isNone = c == 0;
            swatch.setText(isNone ? "None (no override)" : String.format(Locale.US, "#%06X", c & 0xFFFFFF));
            int shown = isNone ? Color.LTGRAY : c;
            swatch.setBackgroundColor(shown);
            swatch.setTextColor(contrastingTextColor(shown));
            if (!isNone && c == current) {
                swatch.setText(swatch.getText() + " \u2713");
            }
            swatch.setOnClickListener(v -> {
                onPicked.accept(isNone ? 0 : (c | 0xFF000000));
                dialog.dismiss();
            });
            list.addView(swatch);
        }

        LinearLayout customRow = new LinearLayout(this);
        customRow.setOrientation(LinearLayout.HORIZONTAL);
        EditText hexInput = new EditText(this);
        hexInput.setHint("RRGGBB");
        hexInput.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button applyHex = new Button(this);
        applyHex.setText("Apply custom hex");
        applyHex.setOnClickListener(v -> {
            String text = hexInput.getText().toString().trim();
            try {
                int parsed = (int) Long.parseLong(text, 16);
                onPicked.accept(parsed | 0xFF000000);
                dialog.dismiss();
            } catch (NumberFormatException e) {
                Toast.makeText(this, "Enter a valid hex color like FF8800", Toast.LENGTH_SHORT).show();
            }
        });
        customRow.addView(hexInput);
        customRow.addView(applyHex);
        list.addView(customRow);

        dialog.show();
    }

    private static int contrastingTextColor(int backgroundColor) {
        double luminance = (0.299 * Color.red(backgroundColor) + 0.587 * Color.green(backgroundColor) + 0.114 * Color.blue(backgroundColor)) / 255.0;
        return luminance > 0.6 ? Color.BLACK : Color.WHITE;
    }

    /** A label + Spinner row, persisting the selected option's index -- same shape as {@link #addIntEditText}/
     * {@link #addCheckbox} but for a small fixed set of choices (Data Bits, Handshake, PTT Method, ...). */
    private void addSpinnerRow(LinearLayout page, String label, List<String> options, int initialIndex, IntConsumer onChange) {
        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setPadding(0, 10, 0, 0);
        page.addView(labelView);

        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(initialIndex, false);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                onChange.accept(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        page.addView(spinner);
    }

    /** Add/delete list editor, reused by both Tx Macros and the Ignore List. */
    private void addEditableList(LinearLayout page, List<String> initialItems, ListConsumer onChange) {
        List<String> items = new ArrayList<>(initialItems);
        LinearLayout rowsContainer = new LinearLayout(this);
        rowsContainer.setOrientation(LinearLayout.VERTICAL);

        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        EditText newItemInput = new EditText(this);
        LinearLayout.LayoutParams inputParams =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        addRow.addView(newItemInput, inputParams);
        Button addButton = new Button(this);
        addButton.setText("Add");
        addRow.addView(addButton);
        page.addView(addRow);
        page.addView(rowsContainer);

        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            rowsContainer.removeAllViews();
            for (String item : items) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                TextView itemText = new TextView(this);
                itemText.setText(item);
                LinearLayout.LayoutParams itemParams =
                        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                row.addView(itemText, itemParams);
                Button deleteButton = new Button(this);
                deleteButton.setText("Delete");
                deleteButton.setOnClickListener(v -> {
                    items.remove(item);
                    onChange.accept(items);
                    render[0].run();
                });
                row.addView(deleteButton);
                rowsContainer.addView(row);
            }
        };
        addButton.setOnClickListener(v -> {
            String text = newItemInput.getText().toString().trim();
            if (!text.isEmpty()) {
                items.add(text);
                onChange.accept(items);
                newItemInput.setText("");
                render[0].run();
            }
        });
        render[0].run();
    }

    private static final class SimpleTextWatcher implements TextWatcher {
        private final TextConsumer onChange;

        SimpleTextWatcher(TextConsumer onChange) {
            this.onChange = onChange;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
            onChange.accept(s.toString());
        }
    }
}
