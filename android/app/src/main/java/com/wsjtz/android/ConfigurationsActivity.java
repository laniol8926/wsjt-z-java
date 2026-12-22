package com.wsjtz.android;

import android.graphics.Typeface;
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

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        StationSettings.applyDarkMode(this);
        super.onCreate(savedInstanceState);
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
        findViewById(R.id.doneButton).setOnClickListener(v -> finish());

        rebuildList();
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
