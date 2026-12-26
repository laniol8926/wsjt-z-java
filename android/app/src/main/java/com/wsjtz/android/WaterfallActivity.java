package com.wsjtz.android;

import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

/**
 * Real app's Wide Graph: a tool for picking a clear frequency to answer on,
 * not the main display -- so unlike the embedded strip this replaces, it
 * overtakes the whole screen while open (closed with Back/Close, same as
 * closing that window), and {@link WaterfallData} (not this Activity) owns
 * the actual history so reopening it doesn't lose anything.
 *
 * <p>Mirrors widegraph.ui's control set, minus: Q65_Sync/Total Power spectrum
 * sources (no Q65 mode, no total-power strip-chart equivalent here), the
 * Split Hz control (JT9-only, not supported by this port), and Import/
 * Export of external ".pal" files in the palette editor (edit + save the
 * one user-defined palette is what's reproduced). See README for the full
 * rationale.
 */
public final class WaterfallActivity extends AppCompatActivity implements WaterfallData.Listener {
    private WaterfallView waterfallView;
    private SpectrumCurveView spectrumCurveView;
    private RulerView rulerView;
    private TextView freqLabel;
    private ScrollView controlsScroll;

    private boolean flatten;
    private boolean refSpec;
    private SpectrumCurveView.Source specSource = SpectrumCurveView.Source.CURRENT;
    private int smoothN = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        StationSettings.applyDarkMode(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_waterfall);

        waterfallView = findViewById(R.id.waterfallView);
        spectrumCurveView = findViewById(R.id.spectrumCurveView);
        rulerView = findViewById(R.id.rulerView);
        freqLabel = findViewById(R.id.waterfallFreqLabel);
        controlsScroll = findViewById(R.id.waterfallControlsScroll);

        waterfallView.configure(3000.0);
        spectrumCurveView.configure(3000.0);
        rulerView.configure(3000.0);
        WaterfallData.get().configure(3000.0); // defensive -- MainActivity.setUpWaterfallFeed() normally does this first
        waterfallView.replayFrom(WaterfallData.get());
        waterfallView.setOnFrequencySelected(freqHz -> WaterfallData.get().selectFrequency(freqHz));
        spectrumCurveView.setOnFrequencySelected(freqHz -> WaterfallData.get().selectFrequency(freqHz));

        flatten = StationSettings.waterfallFlatten(this);
        refSpec = StationSettings.waterfallRefSpec(this);
        specSource = SpectrumCurveView.Source.values()[StationSettings.waterfallSpecSource(this)];
        smoothN = StationSettings.waterfallSmooth(this);

        findViewById(R.id.btnWaterfallClose).setOnClickListener(v -> finish());
        findViewById(R.id.btnWaterfallClear).setOnClickListener(v -> {
            WaterfallData.get().clearHistory();
            waterfallView.clear();
            refreshSpectrumCurve();
        });

        CheckBox cbControls = findViewById(R.id.cbWaterfallControls);
        boolean controlsVisible = StationSettings.waterfallControlsVisible(this);
        cbControls.setChecked(controlsVisible);
        controlsScroll.setVisibility(controlsVisible ? android.view.View.VISIBLE : android.view.View.GONE);
        cbControls.setOnCheckedChangeListener((button, checked) -> {
            StationSettings.setWaterfallControlsVisible(this, checked);
            controlsScroll.setVisibility(checked ? android.view.View.VISIBLE : android.view.View.GONE);
        });

        buildControlsPanel();
        applyFreqWindow();
        applyPalette();
        applyBars();
        refreshSpectrumCurve();
        updateFreqLabel();

        WaterfallData.get().addListener(this);
    }

    @Override
    protected void onDestroy() {
        WaterfallData.get().removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onRowPushed(double[] db) {
        runOnUiThread(() -> {
            waterfallView.pushRow(db);
            refreshSpectrumCurve();
        });
    }

    @Override
    public void onCleared() {
        runOnUiThread(() -> {
            waterfallView.clear();
            refreshSpectrumCurve();
        });
    }

    @Override
    public void onFreqStateChanged() {
        runOnUiThread(() -> {
            applyBars();
            updateFreqLabel();
        });
    }

    private void updateFreqLabel() {
        Integer rx = WaterfallData.get().rxFreqHz();
        freqLabel.setText(rx == null ? "" : "Rx: " + rx + " Hz");
    }

    private void applyBars() {
        boolean bars = StationSettings.waterfallBars(this);
        WaterfallData data = WaterfallData.get();
        waterfallView.setBars(bars, data.rxFreqHz(), data.txFreqHz(), data.isTransmitting());
        spectrumCurveView.setBars(bars, data.rxFreqHz(), data.txFreqHz(), data.isTransmitting());
    }

    private void applyFreqWindow() {
        int startHz = StationSettings.waterfallStartHz(this);
        int bpp = StationSettings.waterfallBinsPerPixel(this);
        waterfallView.setFreqWindow(startHz, bpp);
        spectrumCurveView.setFreqWindow(startHz, bpp);
        rulerView.setFreqWindow(startHz, bpp);
    }

    private void applyPalette() {
        String name = StationSettings.waterfallPaletteName(this);
        waterfallView.setPalette(PaletteStore.load(this, name).interpolate());
    }

    /** Selects the spec2dComboBox-equivalent row, applies Flatten, and (for Linear Avg) the Smooth boxcar -- then hands the result to {@link SpectrumCurveView}. */
    private void refreshSpectrumCurve() {
        WaterfallData data = WaterfallData.get();
        double[] row;
        switch (specSource) {
            case CUMULATIVE:
                row = data.cumulativeRow();
                break;
            case LINEAR_AVG:
                row = boxcarSmooth(data.linearAvgRow(), smoothN);
                break;
            case REFERENCE:
                row = data.referenceRow();
                break;
            default:
                row = data.latestRow();
        }
        if (flatten) {
            row = flattenBaseline(row);
        }
        spectrumCurveView.setRow(row);
    }

    /** cbFlatten: subtracts a wide boxcar baseline estimate so a sloped/rippled noise floor doesn't dominate the display. */
    private static double[] flattenBaseline(double[] row) {
        int window = Math.max(5, row.length / 8);
        double[] baseline = boxcarSmooth(row, window);
        double[] result = new double[row.length];
        for (int i = 0; i < row.length; i++) {
            result[i] = row[i] - baseline[i];
        }
        return result;
    }

    private static double[] boxcarSmooth(double[] row, int window) {
        if (window <= 1) {
            return row;
        }
        double[] result = new double[row.length];
        int half = window / 2;
        for (int i = 0; i < row.length; i++) {
            double sum = 0;
            int count = 0;
            for (int j = Math.max(0, i - half); j <= Math.min(row.length - 1, i + half); j++) {
                sum += row[j];
                count++;
            }
            result[i] = sum / count;
        }
        return result;
    }

    /** Same near-invisible-on-black problem as plain labels, but for a Spinner's own closed/selected-item text -- the dropdown popup itself keeps its normal light background and default (dark) text, which is fine, only the closed view needs forcing white. */
    private ArrayAdapter<String> whiteSpinnerAdapter(List<String> items) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items) {
            @Override
            public android.view.View getView(int position, android.view.View convertView, android.view.ViewGroup parent) {
                android.view.View view = super.getView(position, convertView, parent);
                ((TextView) view).setTextColor(Color.WHITE);
                return view;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    /** Plain label, white text -- a bare TextView's theme-default colour is near-black, almost invisible against this screen's deliberately dark (real-app-style) background. */
    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Color.WHITE);
        return view;
    }

    private void buildControlsPanel() {
        LinearLayout container = findViewById(R.id.waterfallControlsContainer);
        Context ctx = this;

        addIntField(container, "Bins/Pixel", 1, 1000, StationSettings.waterfallBinsPerPixel(ctx), value -> {
            StationSettings.setWaterfallBinsPerPixel(ctx, value);
            applyFreqWindow();
        });
        addIntField(container, "Start Hz", 0, 2900, StationSettings.waterfallStartHz(ctx), value -> {
            StationSettings.setWaterfallStartHz(ctx, value);
            applyFreqWindow();
        });
        addIntField(container, "N Avg", 1, 500, StationSettings.waterfallNAvg(ctx), value -> {
            StationSettings.setWaterfallNAvg(ctx, value);
            WaterfallData.get().setNAvg(value);
        });

        LinearLayout paletteRow = new LinearLayout(ctx);
        paletteRow.setOrientation(LinearLayout.HORIZONTAL);
        paletteRow.addView(label("Palette"));
        Spinner paletteSpinner = new Spinner(ctx);
        List<String> paletteNames = PaletteStore.allNames();
        paletteSpinner.setAdapter(whiteSpinnerAdapter(paletteNames));
        int initialIndex = paletteNames.indexOf(StationSettings.waterfallPaletteName(ctx));
        paletteSpinner.setSelection(Math.max(0, initialIndex));
        paletteSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, android.view.View view, int position, long id) {
                StationSettings.setWaterfallPaletteName(ctx, paletteNames.get(position));
                applyPalette();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        paletteRow.addView(paletteSpinner);
        Button adjustButton = new Button(ctx);
        adjustButton.setText("Adjust...");
        adjustButton.setOnClickListener(v -> PaletteEditorDialog.show(ctx, PaletteStore.userDefined(ctx), edited -> {
            PaletteStore.saveUserDefined(ctx, edited);
            StationSettings.setWaterfallPaletteName(ctx, StationSettings.WF_PALETTE_USER_DEFINED);
            paletteSpinner.setSelection(paletteNames.indexOf(StationSettings.WF_PALETTE_USER_DEFINED));
            applyPalette();
        }));
        paletteRow.addView(adjustButton);
        container.addView(paletteRow);

        CheckBox cbFlatten = addCheckbox(container, "Flatten", flatten, null);
        CheckBox cbRef = addCheckbox(container, "Ref Spec", refSpec, null);
        cbFlatten.setOnCheckedChangeListener((button, checked) -> {
            flatten = checked;
            StationSettings.setWaterfallFlatten(ctx, checked);
            if (checked && refSpec) {
                refSpec = false;
                StationSettings.setWaterfallRefSpec(ctx, false);
                cbRef.setChecked(false);
            }
            refreshSpectrumCurve();
        });
        cbRef.setOnCheckedChangeListener((button, checked) -> {
            refSpec = checked;
            StationSettings.setWaterfallRefSpec(ctx, checked);
            if (checked) {
                WaterfallData.get().captureReference();
                if (flatten) {
                    flatten = false;
                    StationSettings.setWaterfallFlatten(ctx, false);
                    cbFlatten.setChecked(false);
                }
            }
            refreshSpectrumCurve();
        });

        LinearLayout sourceRow = new LinearLayout(ctx);
        sourceRow.setOrientation(LinearLayout.HORIZONTAL);
        sourceRow.addView(label("Spec source"));
        Spinner sourceSpinner = new Spinner(ctx);
        List<String> sourceNames = List.of("Current", "Cumulative", "Linear Avg", "Reference");
        sourceSpinner.setAdapter(whiteSpinnerAdapter(sourceNames));
        sourceSpinner.setSelection(specSource.ordinal());
        sourceRow.addView(sourceSpinner);
        container.addView(sourceRow);

        EditText smoothField = addIntField(container, "Smooth", 1, 7, smoothN, value -> {
            smoothN = value;
            StationSettings.setWaterfallSmooth(ctx, value);
            refreshSpectrumCurve();
        });
        smoothField.setEnabled(specSource == SpectrumCurveView.Source.LINEAR_AVG);

        sourceSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, android.view.View view, int position, long id) {
                specSource = SpectrumCurveView.Source.values()[position];
                StationSettings.setWaterfallSpecSource(ctx, position);
                smoothField.setEnabled(specSource == SpectrumCurveView.Source.LINEAR_AVG);
                refreshSpectrumCurve();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        addIntField(container, "Spec %", 5, 100, StationSettings.waterfallSpecPercent(ctx), value -> {
            StationSettings.setWaterfallSpecPercent(ctx, value);
            applySpecPercent(value);
        });

        addCheckbox(container, "Bars", StationSettings.waterfallBars(ctx), checked -> {
            StationSettings.setWaterfallBars(ctx, checked);
            applyBars();
        });
        addCheckbox(container, "Clear on band change", StationSettings.waterfallClearOnBandChange(ctx),
                checked -> StationSettings.setWaterfallClearOnBandChange(ctx, checked));

        addZeroGainSliderPair(container, "Waterfall Zero", "Waterfall Gain",
                (zero, gain) -> waterfallView.setZeroAndGain(zero, gain));
        addZeroGainSliderPair(container, "Spectrum Zero", "Spectrum Gain",
                (zero, gain) -> spectrumCurveView.setZeroAndGain(zero, gain));

        applySpecPercent(StationSettings.waterfallSpecPercent(ctx));
    }

    private void applySpecPercent(int percent) {
        LinearLayout.LayoutParams curveParams = (LinearLayout.LayoutParams) spectrumCurveView.getLayoutParams();
        curveParams.weight = percent;
        spectrumCurveView.setLayoutParams(curveParams);
        LinearLayout.LayoutParams waterfallParams = (LinearLayout.LayoutParams) waterfallView.getLayoutParams();
        waterfallParams.weight = 100 - percent;
        waterfallView.setLayoutParams(waterfallParams);
    }

    private interface IntFieldListener {
        void onChanged(int value);
    }

    private EditText addIntField(LinearLayout container, String label, int min, int max, int initial, IntFieldListener onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(label(label + " (" + min + "-" + max + ")"));
        EditText field = new EditText(this);
        field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        field.setText(String.valueOf(initial));
        field.setTextColor(Color.WHITE);
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                try {
                    int value = Math.max(min, Math.min(max, Integer.parseInt(s.toString().trim())));
                    if (onChange != null) {
                        onChange.onChanged(value);
                    }
                } catch (NumberFormatException ignored) {
                    // Leave the stored value as-is until the user finishes typing a valid number.
                }
            }
        });
        row.addView(field);
        container.addView(row);
        return field;
    }

    private CheckBox addCheckbox(LinearLayout container, String label, boolean initial, java.util.function.Consumer<Boolean> onChange) {
        CheckBox checkBox = new CheckBox(this);
        checkBox.setText(label);
        checkBox.setTextColor(Color.WHITE);
        checkBox.setChecked(initial);
        if (onChange != null) {
            checkBox.setOnCheckedChangeListener((button, checked) -> onChange.accept(checked));
        }
        container.addView(checkBox);
        return checkBox;
    }

    private interface ZeroGainListener {
        void onChanged(float zero, float gain);
    }

    /** zeroSlider/gainSlider (or zero2dSlider/gain2dSlider): one SeekBar each, 0..100 centered at 50, mapped to -0.5..+0.5 (zero) / 0.2..5.0 (gain) same as the main screen's own RF-adjustment sliders. Either slider moving re-applies both current values. */
    private void addZeroGainSliderPair(LinearLayout container, String zeroLabel, String gainLabel, ZeroGainListener onBothChanged) {
        SeekBar zeroBar = new SeekBar(this);
        SeekBar gainBar = new SeekBar(this);
        for (SeekBar bar : new SeekBar[]{zeroBar, gainBar}) {
            bar.setMax(100);
            bar.setProgress(50);
        }

        container.addView(label(zeroLabel));
        container.addView(zeroBar);
        container.addView(label(gainLabel));
        container.addView(gainBar);

        SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float zero = (zeroBar.getProgress() - 50) / 100f;
                float gain = 0.2f + (gainBar.getProgress() / 100f) * 4.8f;
                onBothChanged.onChanged(zero, gain);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
        zeroBar.setOnSeekBarChangeListener(listener);
        gainBar.setOnSeekBarChangeListener(listener);
    }
}
