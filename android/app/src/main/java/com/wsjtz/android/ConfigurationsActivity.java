package com.wsjtz.android;

import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * File > Configurations..., a port of the real app's MultiSettings-backed
 * menu (Switch To/Clone/Clone Into/Reset/Rename/Delete per configuration),
 * confirmed against MultiSettings.cpp and the real WSJT-X.ini's actual
 * [MultiSettings] group on this machine (Default, QMX, FT-8557D,
 * (tr)usdx, ...). A flat list with a per-row action sheet stands in for
 * the real app's cascading per-configuration sub-menu, which doesn't fit a
 * phone's width.
 */
public final class ConfigurationsActivity extends AppCompatActivity {
    private LinearLayout listContainer;
    private ActivityResultLauncher<String[]> importIniLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        StationSettings.applyDarkMode(this);
        super.onCreate(savedInstanceState);
        importIniLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), this::onIniFilePicked);
        setContentView(R.layout.activity_configurations);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Configurations");
        }

        listContainer = findViewById(R.id.configurationsList);
        findViewById(R.id.newConfigurationButton).setOnClickListener(v -> {
            String newName = MultiSettings.cloneConfiguration(this, MultiSettings.currentName(this));
            Toast.makeText(this, "Created \"" + newName + "\"", Toast.LENGTH_SHORT).show();
            rebuildList();
        });
        findViewById(R.id.importIniButton).setOnClickListener(v -> importIniLauncher.launch(new String[] {"*/*"}));
        findViewById(R.id.doneButton).setOnClickListener(v -> finish());

        rebuildList();
    }

    /** Import WSJT-X.ini...: pulls in every named configuration from a real desktop WSJT-X/WSJT-Z settings file as stored (non-current) configurations here -- never touches whichever one is currently live. */
    private void onIniFilePicked(Uri uri) {
        if (uri == null) {
            return;
        }
        String text;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("Could not open " + uri);
            }
            text = new String(readAll(in), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }

        List<WsjtxIniImporter.Profile> profiles = WsjtxIniImporter.parse(text);
        int imported = 0;
        int skippedCurrent = 0;
        List<String> unrecognizedRigs = new ArrayList<>();
        for (WsjtxIniImporter.Profile profile : profiles) {
            Map<String, Object> values = new HashMap<>();
            if (profile.myCall != null) {
                values.put("my_call", profile.myCall);
            }
            if (profile.myGrid != null) {
                values.put("my_grid", profile.myGrid);
            }
            if (profile.swlMode != null) {
                values.put("swl_mode", profile.swlMode);
            }
            if (profile.darkMode != null) {
                values.put("dark_mode", profile.darkMode);
            }
            if (profile.macros != null) {
                values.put("free_text_macros", profile.macros);
            }
            if (profile.baudRate != null) {
                values.put("rig_baud_rate", profile.baudRate);
            }
            if (profile.pollIntervalSeconds != null) {
                values.put("rig_poll_interval_seconds", profile.pollIntervalSeconds);
            }
            values.put("rig_protocol", profile.rigProtocol);

            if (MultiSettings.importProfile(this, profile.name, values)) {
                imported++;
                if (profile.rigProtocol == StationSettings.RIG_PROTOCOL_NONE && profile.rawRigName != null) {
                    unrecognizedRigs.add(profile.name + " (\"" + profile.rawRigName + "\")");
                }
            } else {
                skippedCurrent++;
            }
        }

        StringBuilder message = new StringBuilder("Imported " + imported + " configuration(s).");
        if (skippedCurrent > 0) {
            message.append("\n\nSkipped ").append(skippedCurrent)
                    .append(" that would have overwritten the currently active configuration -- switch away from it first to import that one too.");
        }
        if (!unrecognizedRigs.isEmpty()) {
            message.append("\n\nRig not recognized (set to None, both CAT families are substring-matched from the desktop's rig name) for: ")
                    .append(String.join(", ", unrecognizedRigs));
        }
        new AlertDialog.Builder(this)
                .setTitle("Import WSJT-X.ini")
                .setMessage(message.toString())
                .setPositiveButton("OK", null)
                .show();
        rebuildList();
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) != -1) {
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void rebuildList() {
        listContainer.removeAllViews();
        String current = MultiSettings.currentName(this);
        for (String name : MultiSettings.allNames(this)) {
            listContainer.addView(buildRow(name, name.equals(current)));
        }
    }

    private View buildRow(String name, boolean isCurrent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 16, 0, 16);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView label = new TextView(this);
        label.setText(isCurrent ? name + "  (current)" : name);
        if (isCurrent) {
            label.setTypeface(null, Typeface.BOLD);
        }
        row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button actionsButton = new Button(this);
        actionsButton.setText("...");
        actionsButton.setOnClickListener(v -> showActionsFor(name, isCurrent));
        row.addView(actionsButton);

        return row;
    }

    private void showActionsFor(String name, boolean isCurrent) {
        List<String> actions = new ArrayList<>();
        if (!isCurrent) {
            actions.add("Switch To");
        }
        actions.add("Clone");
        if (MultiSettings.allNames(this).size() > 1) {
            actions.add("Clone Into...");
        }
        actions.add("Reset");
        actions.add("Rename...");
        if (!isCurrent) {
            actions.add("Delete");
        }

        new AlertDialog.Builder(this)
                .setTitle(name)
                .setItems(actions.toArray(new String[0]), (dialog, which) -> {
                    switch (actions.get(which)) {
                        case "Switch To":
                            switchTo(name);
                            break;
                        case "Clone":
                            clone(name);
                            break;
                        case "Clone Into...":
                            cloneInto(name);
                            break;
                        case "Reset":
                            confirmReset(name);
                            break;
                        case "Rename...":
                            rename(name);
                            break;
                        case "Delete":
                            confirmDelete(name);
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    private void switchTo(String name) {
        MultiSettings.selectConfiguration(this, name);
        Toast.makeText(this, "Switched to \"" + name + "\"", Toast.LENGTH_SHORT).show();
        rebuildList();
    }

    private void clone(String name) {
        String newName = MultiSettings.cloneConfiguration(this, name);
        Toast.makeText(this, "Cloned to \"" + newName + "\"", Toast.LENGTH_SHORT).show();
        rebuildList();
    }

    private void cloneInto(String targetName) {
        List<String> sources = new ArrayList<>(MultiSettings.allNames(this));
        sources.remove(targetName);
        if (sources.isEmpty()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Clone Into \"" + targetName + "\" from...")
                .setItems(sources.toArray(new String[0]), (dialog, which) -> {
                    String sourceName = sources.get(which);
                    new AlertDialog.Builder(this)
                            .setTitle("Clone Into Configuration")
                            .setMessage("Overwrite all values in \"" + targetName + "\" with values from \"" + sourceName + "\"?")
                            .setPositiveButton("Overwrite", (d2, w2) -> {
                                MultiSettings.cloneInto(this, sourceName, targetName);
                                Toast.makeText(this, "\"" + targetName + "\" overwritten from \"" + sourceName + "\"", Toast.LENGTH_SHORT).show();
                                rebuildList();
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                })
                .show();
    }

    private void confirmReset(String name) {
        new AlertDialog.Builder(this)
                .setTitle("Reset Configuration")
                .setMessage("Reset \"" + name + "\" to default values?")
                .setPositiveButton("Reset", (dialog, which) -> {
                    MultiSettings.resetConfiguration(this, name);
                    Toast.makeText(this, "\"" + name + "\" reset to defaults", Toast.LENGTH_SHORT).show();
                    rebuildList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void rename(String targetName) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(targetName);
        new AlertDialog.Builder(this)
                .setTitle("Rename \"" + targetName + "\"")
                .setView(input)
                .setPositiveButton("Rename", (dialog, which) -> {
                    String newName = input.getText().toString().trim();
                    if (newName.isEmpty() || newName.equals(targetName)) {
                        return;
                    }
                    if (MultiSettings.allNames(this).contains(newName)) {
                        Toast.makeText(this, "\"" + newName + "\" is already in use", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    MultiSettings.renameConfiguration(this, targetName, newName);
                    Toast.makeText(this, "Renamed to \"" + newName + "\"", Toast.LENGTH_SHORT).show();
                    rebuildList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete(String name) {
        new AlertDialog.Builder(this)
                .setTitle("Delete Configuration")
                .setMessage("Delete \"" + name + "\"? This can't be undone.")
                .setPositiveButton("Delete", (dialog, which) -> {
                    MultiSettings.deleteConfiguration(this, name);
                    Toast.makeText(this, "\"" + name + "\" deleted", Toast.LENGTH_SHORT).show();
                    rebuildList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
