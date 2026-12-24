package com.wsjtz.android;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

/**
 * Real app's ExportCabrillo dialog: gathers the Cabrillo submission header fields (persisted the
 * same way the real app's QSettings does, so reopening later remembers the last contest's
 * details) and writes "START-OF-LOG:3.0" / header lines / every QSO: line from the current
 * contest's Cabrillo log / "END-OF-LOG:", via the same real file format CabrilloLog::export_qsos
 * already produces.
 */
public final class CabrilloExportActivity extends AppCompatActivity {

    private ActivityResultLauncher<String> saveLauncher;

    static void launch(Context context) {
        context.startActivity(new Intent(context, CabrilloExportActivity.class));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_cabrillo_export);

        EditText location = findViewById(R.id.cabrilloExportLocation);
        EditText contest = findViewById(R.id.cabrilloExportContest);
        EditText callsign = findViewById(R.id.cabrilloExportCallsign);
        EditText categoryOperator = findViewById(R.id.cabrilloExportCategoryOperator);
        EditText categoryTransmitter = findViewById(R.id.cabrilloExportCategoryTransmitter);
        EditText categoryPower = findViewById(R.id.cabrilloExportCategoryPower);
        EditText categoryAssisted = findViewById(R.id.cabrilloExportCategoryAssisted);
        EditText categoryBand = findViewById(R.id.cabrilloExportCategoryBand);
        EditText claimedScore = findViewById(R.id.cabrilloExportClaimedScore);
        EditText operators = findViewById(R.id.cabrilloExportOperators);
        EditText club = findViewById(R.id.cabrilloExportClub);
        EditText name = findViewById(R.id.cabrilloExportName);
        EditText address1 = findViewById(R.id.cabrilloExportAddress1);
        EditText address2 = findViewById(R.id.cabrilloExportAddress2);

        location.setText(StationSettings.cabrilloLocation(this));
        contest.setText(StationSettings.cabrilloContest(this));
        callsign.setText(StationSettings.cabrilloCallsign(this).isEmpty() ? StationSettings.myCall(this) : StationSettings.cabrilloCallsign(this));
        categoryOperator.setText(StationSettings.cabrilloCategoryOperator(this));
        categoryTransmitter.setText(StationSettings.cabrilloCategoryTransmitter(this));
        categoryPower.setText(StationSettings.cabrilloCategoryPower(this));
        categoryAssisted.setText(StationSettings.cabrilloCategoryAssisted(this));
        categoryBand.setText(StationSettings.cabrilloCategoryBand(this));
        claimedScore.setText(StationSettings.cabrilloClaimedScore(this));
        operators.setText(StationSettings.cabrilloOperators(this));
        club.setText(StationSettings.cabrilloClub(this));
        name.setText(StationSettings.cabrilloName(this));
        address1.setText(StationSettings.cabrilloAddress1(this));
        address2.setText(StationSettings.cabrilloAddress2(this));

        ((TextView) findViewById(R.id.cabrilloExportQsoCount)).setText(CabrilloLog.nQso(this) + "  QSOs in the current contest log");

        // "text/plain" makes the system picker force a ".txt" suffix onto a ".cbr" filename
        // (confirmed live: "wsjtz_log.cbr" became "wsjtz_log.cbr.txt"); a MIME type with no
        // canonical extension of its own avoids that.
        saveLauncher = registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"), this::onSaveLocationPicked);

        findViewById(R.id.btnCabrilloExportCancel).setOnClickListener(v -> finish());
        findViewById(R.id.btnCabrilloExportSave).setOnClickListener(v -> {
            StationSettings.setCabrilloLocation(this, location.getText().toString());
            StationSettings.setCabrilloContest(this, contest.getText().toString());
            StationSettings.setCabrilloCallsign(this, callsign.getText().toString());
            StationSettings.setCabrilloCategoryOperator(this, categoryOperator.getText().toString());
            StationSettings.setCabrilloCategoryTransmitter(this, categoryTransmitter.getText().toString());
            StationSettings.setCabrilloCategoryPower(this, categoryPower.getText().toString());
            StationSettings.setCabrilloCategoryAssisted(this, categoryAssisted.getText().toString());
            StationSettings.setCabrilloCategoryBand(this, categoryBand.getText().toString());
            StationSettings.setCabrilloClaimedScore(this, claimedScore.getText().toString());
            StationSettings.setCabrilloOperators(this, operators.getText().toString());
            StationSettings.setCabrilloClub(this, club.getText().toString());
            StationSettings.setCabrilloName(this, name.getText().toString());
            StationSettings.setCabrilloAddress1(this, address1.getText().toString());
            StationSettings.setCabrilloAddress2(this, address2.getText().toString());
            saveLauncher.launch("wsjtz_log.cbr");
        });
    }

    private void onSaveLocationPicked(Uri uri) {
        if (uri == null) {
            return;
        }
        try (OutputStream stream = getContentResolver().openOutputStream(uri)) {
            if (stream == null) {
                throw new IOException("Couldn't open destination for writing");
            }
            try (PrintWriter out = new PrintWriter(new java.io.OutputStreamWriter(stream, StandardCharsets.UTF_8))) {
                out.print("START-OF-LOG:3.0\n");
                out.print("LOCATION: " + StationSettings.cabrilloLocation(this) + "\n");
                out.print("CONTEST: " + StationSettings.cabrilloContest(this) + "\n");
                out.print("CALLSIGN: " + StationSettings.cabrilloCallsign(this) + "\n");
                out.print("CATEGORY-OPERATOR: " + StationSettings.cabrilloCategoryOperator(this) + "\n");
                out.print("CATEGORY-TRANSMITTER: " + StationSettings.cabrilloCategoryTransmitter(this) + "\n");
                out.print("CATEGORY-POWER: " + StationSettings.cabrilloCategoryPower(this) + "\n");
                out.print("CATEGORY-ASSISTED: " + StationSettings.cabrilloCategoryAssisted(this) + "\n");
                out.print("CATEGORY-BAND: " + StationSettings.cabrilloCategoryBand(this) + "\n");
                out.print("CLAIMED-SCORE: " + StationSettings.cabrilloClaimedScore(this) + "\n");
                out.print("OPERATORS: " + StationSettings.cabrilloOperators(this) + "\n");
                out.print("CLUB: " + StationSettings.cabrilloClub(this) + "\n");
                out.print("NAME: " + StationSettings.cabrilloName(this) + "\n");
                out.print("ADDRESS: " + StationSettings.cabrilloAddress1(this) + "\n");
                out.print("ADDRESS: " + StationSettings.cabrilloAddress2(this) + "\n");
                CabrilloLog.exportQsos(this, out);
                out.print("END-OF-LOG:\n");
            }
            new AlertDialog.Builder(this)
                    .setTitle("Cabrillo Log saved")
                    .setPositiveButton("OK", (dialog, which) -> finish())
                    .show();
        } catch (IOException e) {
            Toast.makeText(this, "Export Cabrillo File Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
