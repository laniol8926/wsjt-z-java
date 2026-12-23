package com.wsjtz.android;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Loads waterfall palettes: the real app's bundled {@code Palettes/*.pal}
 * files (shipped as Android assets, same "r;g;b" format, unchanged) plus one
 * user-defined palette persisted in {@link StationSettings} (the "Adjust..."
 * editor's own saved result) -- mirrors the real app's readPalette()/
 * paletteComboBox, minus the real app's Import/Export-to-external-file
 * extras (a deliberate scoping cut; see README).
 */
final class PaletteStore {
    // Alphabetical, matching the bundled asset file names (no ".pal").
    static final String[] BUNDLED_NAMES = {
            "Banana", "Blue1", "Blue2", "Blue3", "Brown", "Cyan1", "Cyan2", "Cyan3",
            "Default", "Digipan", "Fldigi", "Gmfsk", "Gray1", "Gray2", "Green1", "Green2",
            "Jungle", "Linrad", "Negative", "Orange", "Pink", "Rainbow", "Scope", "Sunburst",
            "VK4BDJ", "Yellow1", "Yellow2", "YL2KF", "ZL1FZ",
    };

    private PaletteStore() {}

    /** Every selectable name, bundled palettes first, then the user-defined one. */
    static List<String> allNames() {
        List<String> names = new ArrayList<>(Arrays.asList(BUNDLED_NAMES));
        names.add(StationSettings.WF_PALETTE_USER_DEFINED);
        return names;
    }

    static WFPalette load(Context context, String name) {
        if (StationSettings.WF_PALETTE_USER_DEFINED.equals(name)) {
            return userDefined(context);
        }
        try (InputStream in = context.getAssets().open("palettes/" + name + ".pal")) {
            return WFPalette.parse(readAll(in));
        } catch (IOException e) {
            return WFPalette.parse(readDefaultOrThrow(context));
        }
    }

    static WFPalette userDefined(Context context) {
        List<String> lines = StationSettings.waterfallUserPalette(context);
        if (lines.isEmpty()) {
            // First time the editor is opened: seed it from whatever's active so there's something to adjust.
            return load(context, "Default");
        }
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append(line.replace(',', ';')).append('\n');
        }
        return WFPalette.parse(sb.toString());
    }

    static void saveUserDefined(Context context, WFPalette palette) {
        List<Integer> points = palette.points();
        List<String> lines = new ArrayList<>(points.size());
        for (int colour : points) {
            lines.add(((colour >> 16) & 0xFF) + "," + ((colour >> 8) & 0xFF) + "," + (colour & 0xFF));
        }
        StationSettings.setWaterfallUserPalette(context, lines);
    }

    private static String readDefaultOrThrow(Context context) {
        try (InputStream in = context.getAssets().open("palettes/Default.pal")) {
            return readAll(in);
        } catch (IOException e) {
            throw new IllegalStateException("Bundled Default.pal palette asset is missing", e);
        }
    }

    private static String readAll(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        while ((line = reader.readLine()) != null) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }
}
