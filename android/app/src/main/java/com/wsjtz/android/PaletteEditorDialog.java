package com.wsjtz.android;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * "Adjust...": the real app's palette designer (a table of colour swatches,
 * one per control point; double-click a swatch to recolour it; a context
 * menu to insert/delete points), condensed into one list with inline +/-
 * buttons instead of a right-click menu. Saves as the user-defined palette.
 * Real app's Import/Export of external ".pal" files is a deliberate scoping
 * cut (see README) -- editing/saving the one user-defined palette is what's
 * reproduced here.
 */
final class PaletteEditorDialog {
    private PaletteEditorDialog() {}

    static void show(Context context, WFPalette initial, Consumer<WFPalette> onSave) {
        List<Integer> points = new ArrayList<>(initial.points());

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 12);
        root.setPadding(pad, pad, pad, pad);

        LinearLayout rowsContainer = new LinearLayout(context);
        rowsContainer.setOrientation(LinearLayout.VERTICAL);

        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            rowsContainer.removeAllViews();
            for (int i = 0; i < points.size(); i++) {
                int row = i;
                LinearLayout rowLayout = new LinearLayout(context);
                rowLayout.setOrientation(LinearLayout.HORIZONTAL);
                rowLayout.setGravity(Gravity.CENTER_VERTICAL);
                rowLayout.setPadding(0, dp(context, 4), 0, dp(context, 4));

                TextView swatch = new TextView(context);
                LinearLayout.LayoutParams swatchParams = new LinearLayout.LayoutParams(dp(context, 48), dp(context, 28));
                swatch.setLayoutParams(swatchParams);
                swatch.setBackground(new ColorDrawable(0xFF000000 | points.get(row)));
                swatch.setOnClickListener(v -> pickColor(context, points.get(row), newColour -> {
                    points.set(row, newColour);
                    rebuild[0].run();
                }));
                rowLayout.addView(swatch);

                TextView label = new TextView(context);
                label.setText(String.format("  #%06X", points.get(row)));
                label.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                rowLayout.addView(label);

                Button remove = new Button(context);
                remove.setText("-");
                remove.setEnabled(points.size() > 2);
                remove.setOnClickListener(v -> {
                    points.remove(row);
                    rebuild[0].run();
                });
                rowLayout.addView(remove);

                Button insertAfter = new Button(context);
                insertAfter.setText("+");
                insertAfter.setOnClickListener(v -> {
                    points.add(row + 1, points.get(row));
                    rebuild[0].run();
                });
                rowLayout.addView(insertAfter);

                rowsContainer.addView(rowLayout);
            }
        };
        rebuild[0].run();

        ScrollView scroll = new ScrollView(context);
        scroll.addView(rowsContainer);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 320)));

        new AlertDialog.Builder(context)
                .setTitle("Adjust palette")
                .setView(root)
                .setPositiveButton("OK", (dialog, which) -> onSave.accept(new WFPalette(points)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void pickColor(Context context, int initialColour, Consumer<Integer> onPick) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 16);
        root.setPadding(pad, pad, pad, pad);

        TextView preview = new TextView(context);
        preview.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 40)));
        preview.setBackground(new ColorDrawable(0xFF000000 | initialColour));
        root.addView(preview);

        int[] rgb = {
                (initialColour >> 16) & 0xFF,
                (initialColour >> 8) & 0xFF,
                initialColour & 0xFF,
        };
        String[] labels = {"R", "G", "B"};
        for (int channel = 0; channel < 3; channel++) {
            int ch = channel;
            TextView label = new TextView(context);
            label.setText(labels[channel] + ": " + rgb[channel]);
            root.addView(label);

            SeekBar seekBar = new SeekBar(context);
            seekBar.setMax(255);
            seekBar.setProgress(rgb[channel]);
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    rgb[ch] = progress;
                    label.setText(labels[ch] + ": " + progress);
                    preview.setBackground(new ColorDrawable(Color.rgb(rgb[0], rgb[1], rgb[2])));
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });
            root.addView(seekBar);
        }

        new AlertDialog.Builder(context)
                .setTitle("Colour")
                .setView(root)
                .setPositiveButton("OK", (dialog, which) -> onPick.accept(Color.rgb(rgb[0], rgb[1], rgb[2]) & 0xFFFFFF))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density);
    }
}
