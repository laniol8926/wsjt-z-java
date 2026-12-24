package com.wsjtz.android;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

/**
 * Real app's CabrilloLogWindow: lists every QSO in the current contest's Cabrillo log
 * (band/freq/mode/when/call/sent/rcvd, matching CabrilloLogWindow.ui's column set, with the
 * same "band moved to first column" layout the real window applies), plus a running QSO count.
 */
public final class CabrilloLogActivity extends AppCompatActivity {

    static void launch(Context context) {
        context.startActivity(new Intent(context, CabrilloLogActivity.class));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_cabrillo_log);

        findViewById(R.id.btnCabrilloLogClose).setOnClickListener(v -> finish());
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        var qsos = CabrilloLog.list(this);
        ((TextView) findViewById(R.id.cabrilloLogNqso)).setText(qsos.size() + "  QSOs");

        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "%-6s %-9s %-5s %-16s %-12s %-13s %-13s%n",
                "Band", "Freq(MHz)", "Mode", "Date & Time(UTC)", "Call", "Sent", "Rcvd"));
        for (CabrilloLog.Qso q : qsos) {
            String freqMHz = String.format(Locale.US, "%.6f", q.frequencyHz / 1_000_000.0);
            String when = String.format(Locale.US, "%1$tY-%1$tm-%1$td %1$tH:%1$tM:%1$tS",
                    new java.util.Date(q.whenEpochSeconds * 1000L));
            sb.append(String.format(Locale.US, "%-6s %-9s %-5s %-16s %-12s %-13s %-13s%n",
                    q.band, freqMHz, q.mode, when, q.call, q.exchangeSent, q.exchangeRcvd));
        }
        ((TextView) findViewById(R.id.cabrilloLogText)).setText(sb.toString());
    }
}
