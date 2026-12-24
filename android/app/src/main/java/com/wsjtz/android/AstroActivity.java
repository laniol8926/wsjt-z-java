package com.wsjtz.android;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;
import java.util.TimeZone;

/**
 * Real app's Astro window (widgets/astro.ui/astro.cpp): Sun/Moon az/el, EME Doppler-shift
 * estimate, Doppler-tracking method selection, sked frequency, Echo Mode's RIT/Dither. See
 * {@link AstroMath} for the real (if not bit-exact) ephemeris this port computes instead of the
 * real app's JPL-ephemeris-backed astrosub().
 */
public final class AstroActivity extends AppCompatActivity {
    static final String EXTRA_RX_FREQ_HZ = "rx_freq_hz";
    static final String EXTRA_TX_FREQ_HZ = "tx_freq_hz";
    static final String EXTRA_DX_GRID = "dx_grid";

    private static final long TICK_MS = 1000;

    private TextView astroDataText;
    private TextView skedRxFreqText;
    private TextView skedTxFreqText;
    private long rxFreqHz;
    private long txFreqHz;
    private String dxGrid;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        StationSettings.applyDarkMode(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_astro);
        setTitle(getString(R.string.app_name) + " - Astronomical Data");

        rxFreqHz = getIntent().getLongExtra(EXTRA_RX_FREQ_HZ, 144_000_000L);
        txFreqHz = getIntent().getLongExtra(EXTRA_TX_FREQ_HZ, rxFreqHz);
        dxGrid = getIntent().getStringExtra(EXTRA_DX_GRID);

        astroDataText = findViewById(R.id.astroDataText);
        skedRxFreqText = findViewById(R.id.skedRxFreqText);
        skedTxFreqText = findViewById(R.id.skedTxFreqText);
        skedRxFreqText.setText(String.format(Locale.US, "%.6f", rxFreqHz / 1.0e6));
        skedTxFreqText.setText(String.format(Locale.US, "%.6f", txFreqHz / 1.0e6));

        LinearLayout dopplerWidget = findViewById(R.id.dopplerWidget);
        CheckBox cbDopplerTracking = findViewById(R.id.cbDopplerTracking);
        cbDopplerTracking.setChecked(StationSettings.dopplerTracking(this));
        dopplerWidget.setVisibility(cbDopplerTracking.isChecked() ? android.view.View.VISIBLE : android.view.View.GONE);
        cbDopplerTracking.setOnCheckedChangeListener((button, checked) -> {
            StationSettings.setDopplerTracking(this, checked);
            dopplerWidget.setVisibility(checked ? android.view.View.VISIBLE : android.view.View.GONE);
        });

        RadioGroup methodGroup = findViewById(R.id.dopplerMethodGroup);
        RadioButton rbFullTrack = findViewById(R.id.rbFullTrack);
        RadioButton rbOwnEcho = findViewById(R.id.rbOwnEcho);
        RadioButton rbConstFreqOnMoon = findViewById(R.id.rbConstFreqOnMoon);
        RadioButton rbOnDxEcho = findViewById(R.id.rbOnDxEcho);
        RadioButton rbCallDx = findViewById(R.id.rbCallDx);
        RadioButton rbNoDoppler = findViewById(R.id.rbNoDoppler);
        // Real app's m_DopplerMethod ids: 0=None 1=FullTrack 2=ConstFreqOnMoon 3=OwnEcho 4=OnDxEcho 5=CallDx
        RadioButton[] byMethod = {rbNoDoppler, rbFullTrack, rbConstFreqOnMoon, rbOwnEcho, rbOnDxEcho, rbCallDx};
        int method = StationSettings.dopplerMethod(this);
        if (method < 0 || method >= byMethod.length) method = 0;
        byMethod[method].setChecked(true);
        methodGroup.setOnCheckedChangeListener((group, checkedId) -> {
            for (int i = 0; i < byMethod.length; i++) {
                if (byMethod[i].getId() == checkedId) {
                    StationSettings.setDopplerMethod(this, i);
                    break;
                }
            }
        });

        EditText ritField = findViewById(R.id.astroRitHz);
        ritField.setText(String.valueOf(StationSettings.astroRitHz(this)));
        ritField.addTextChangedListener(new SimpleTextWatcher(text -> {
            try {
                StationSettings.setAstroRitHz(this, Integer.parseInt(text));
            } catch (NumberFormatException ignored) {
            }
        }));
        CheckBox cbDither = findViewById(R.id.cbDither);
        cbDither.setChecked(StationSettings.astroDither(this));
        cbDither.setOnCheckedChangeListener((button, checked) -> StationSettings.setAstroDither(this, checked));

        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.postDelayed(tick, TICK_MS);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    private void refresh() {
        long now = System.currentTimeMillis();
        String myGrid = StationSettings.myGrid(this);
        double[] myLatLon = GridLocator.toLatLon(myGrid);

        java.text.SimpleDateFormat dateFmt = new java.text.SimpleDateFormat("yyyy MMM dd", Locale.US);
        java.text.SimpleDateFormat timeFmt = new java.text.SimpleDateFormat("HH:mm:ss", Locale.US);
        dateFmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        timeFmt.setTimeZone(TimeZone.getTimeZone("UTC"));

        StringBuilder sb = new StringBuilder();
        sb.append(dateFmt.format(now)).append('\n');
        sb.append("UTC:    ").append(timeFmt.format(now)).append('\n');

        if (myLatLon == null) {
            sb.append("\nSet My Grid in Settings to compute Sun/Moon az/el.");
            astroDataText.setText(sb.toString());
            return;
        }

        AstroMath.EquatorialPosition sunEq = AstroMath.sunPosition(now);
        AstroMath.HorizontalPosition sunAltAz = AstroMath.altAz(sunEq, myLatLon[0], myLatLon[1], now);
        AstroMath.EquatorialPosition moonEq = AstroMath.moonPosition(now);
        AstroMath.HorizontalPosition moonAltAz = AstroMath.altAz(moonEq, myLatLon[0], myLatLon[1], now);
        double carrierHz = rxFreqHz > 0 ? rxFreqHz : 144_000_000.0;
        double selfDop = AstroMath.selfEchoDopplerHz(myLatLon[0], myLatLon[1], now, carrierHz);
        double delaySeconds = AstroMath.echoDelaySeconds(myLatLon[0], myLatLon[1], now);

        sb.append(String.format(Locale.US, "Az:     %6.1f\n", moonAltAz.azimuthDeg));
        sb.append(String.format(Locale.US, "El:     %6.1f\n", moonAltAz.elevationDeg));
        sb.append(String.format(Locale.US, "SelfDop:%6.1f\n", selfDop));
        sb.append("Width:  --\n"); // real app's echo pulse-width measurement -- needs Phase 8's Echo backend
        sb.append(String.format(Locale.US, "Delay:  %6.2f\n", delaySeconds));

        double[] dxLatLon = dxGrid == null ? null : GridLocator.toLatLon(dxGrid);
        if (dxLatLon != null) {
            AstroMath.HorizontalPosition dxMoonAltAz = AstroMath.altAz(moonEq, dxLatLon[0], dxLatLon[1], now);
            double dxDop = AstroMath.twoWayDopplerHz(myLatLon[0], myLatLon[1], dxLatLon[0], dxLatLon[1], now, carrierHz);
            sb.append(String.format(Locale.US, "DxAz:   %6.1f\n", dxMoonAltAz.azimuthDeg));
            sb.append(String.format(Locale.US, "DxEl:   %6.1f\n", dxMoonAltAz.elevationDeg));
            sb.append(String.format(Locale.US, "DxDop:  %6.1f\n", dxDop));
        } else {
            sb.append("DxAz:   --\nDxEl:   --\nDxDop:  --\n");
        }
        sb.append("DxWid:  --\n"); // same as Width -- needs Phase 8
        sb.append(String.format(Locale.US, "Dec:    %6.1f\n", moonEq.decDeg));
        sb.append(String.format(Locale.US, "SunAz:  %6.1f\n", sunAltAz.azimuthDeg));
        sb.append(String.format(Locale.US, "SunEl:  %6.1f\n", sunAltAz.elevationDeg));
        sb.append(String.format(Locale.US, "Freq:   %6.3f", carrierHz / 1.0e6));

        astroDataText.setText(sb.toString());
    }

    static void launch(Context context, long rxFreqHz, long txFreqHz, String dxGrid) {
        Intent intent = new Intent(context, AstroActivity.class);
        intent.putExtra(EXTRA_RX_FREQ_HZ, rxFreqHz);
        intent.putExtra(EXTRA_TX_FREQ_HZ, txFreqHz);
        intent.putExtra(EXTRA_DX_GRID, dxGrid);
        context.startActivity(intent);
    }
}
