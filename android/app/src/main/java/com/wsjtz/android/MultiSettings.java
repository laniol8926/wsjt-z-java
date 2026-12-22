package com.wsjtz.android;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Port of the real app's {@code MultiSettings} class (multiple named rig/
 * station configurations, switchable via File > Configurations, with
 * Clone/Clone Into/Reset/Rename/Delete -- confirmed against the real
 * ai5ii-customized source, {@code MultiSettings.cpp}, and cross-checked
 * against the real WSJT-X.ini's actual [MultiSettings] group on this
 * machine's live install, which has {@code Default}, {@code QMX},
 * {@code FT-8557D}, {@code (tr)usdx} and others).
 *
 * <p>The real app keeps one QSettings INI file where the *current*
 * configuration's values live at the un-prefixed root, and every *other*
 * configuration is a snapshot under a reserved {@code MultiSettings} group,
 * keyed {@code <name>\<settingKey>}. This class keeps the same shape but in
 * two separate SharedPreferences stores: {@code StationSettings}'s own flat
 * store IS the "current configuration" (so switching rigs/calls really is
 * just swapping what's in that one store), and a second store here holds
 * every other configuration's snapshot, keyed {@code <name>::<settingKey>}.
 *
 * <p>Snapshotting is generic ({@link SharedPreferences#getAll()} plus a
 * type-switch writer) exactly like the real app's {@code QVariant}-keyed
 * {@code Dictionary} -- this class never needs to know what the individual
 * settings keys are, so it stays correct as {@code StationSettings} grows.
 */
final class MultiSettings {
    static final String DEFAULT_NAME = "Default";

    private static final String STORE_NAME = "wsjtz_multisettings";
    private static final String SEP = "::";
    private static final String PLACEHOLDER_SUFFIX = SEP + "__placeholder";
    private static final String KEY_CURRENT_NAME = "__current_name";
    private static final String KEY_KNOWN_OTHER_NAMES = "__known_other_names";

    private MultiSettings() {}

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences(STORE_NAME, Context.MODE_PRIVATE);
    }

    static String currentName(Context context) {
        String name = store(context).getString(KEY_CURRENT_NAME, null);
        return name != null ? name : DEFAULT_NAME;
    }

    private static List<String> knownOtherNames(Context context) {
        String joined = store(context).getString(KEY_KNOWN_OTHER_NAMES, "");
        List<String> names = new ArrayList<>();
        for (String name : joined.split("\n")) {
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        Collections.sort(names);
        return names;
    }

    private static void setKnownOtherNames(Context context, List<String> names) {
        store(context).edit().putString(KEY_KNOWN_OTHER_NAMES, String.join("\n", names)).apply();
    }

    /** Every configuration name, current one first (matches the real menu's ordering), others alphabetical. */
    static List<String> allNames(Context context) {
        List<String> all = new ArrayList<>();
        all.add(currentName(context));
        all.addAll(knownOtherNames(context));
        return all;
    }

    // ---- generic snapshot/restore, mirrors get_settings()/load_from() --------

    private static Map<String, ?> snapshotLive(Context context) {
        return StationSettings.rawPrefs(context).getAll();
    }

    private static void restoreLive(Context context, Map<String, ?> values) {
        SharedPreferences.Editor editor = StationSettings.rawPrefs(context).edit();
        editor.clear();
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            putGeneric(editor, entry.getKey(), entry.getValue());
        }
        editor.apply();
    }

    private static Map<String, Object> snapshotStored(Context context, String name) {
        Map<String, Object> result = new HashMap<>();
        String prefix = name + SEP;
        for (Map.Entry<String, ?> entry : store(context).getAll().entrySet()) {
            if (entry.getKey().startsWith(prefix) && !entry.getKey().endsWith(PLACEHOLDER_SUFFIX)) {
                result.put(entry.getKey().substring(prefix.length()), entry.getValue());
            }
        }
        return result;
    }

    /** Replaces name's entire stored snapshot with values (an empty map still leaves the name visible, via a placeholder key). */
    private static void writeStored(Context context, String name, Map<String, ?> values) {
        SharedPreferences.Editor editor = store(context).edit();
        removeStoredKeys(context, editor, name);
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            putGeneric(editor, name + SEP + entry.getKey(), entry.getValue());
        }
        if (values.isEmpty()) {
            editor.putBoolean(name + PLACEHOLDER_SUFFIX, true);
        }
        editor.apply();
    }

    private static void removeStored(Context context, String name) {
        SharedPreferences.Editor editor = store(context).edit();
        removeStoredKeys(context, editor, name);
        editor.apply();
    }

    private static void removeStoredKeys(Context context, SharedPreferences.Editor editor, String name) {
        String prefix = name + SEP;
        for (String key : store(context).getAll().keySet()) {
            if (key.startsWith(prefix)) {
                editor.remove(key);
            }
        }
    }

    private static void putGeneric(SharedPreferences.Editor editor, String key, Object value) {
        if (value instanceof Boolean) {
            editor.putBoolean(key, (Boolean) value);
        } else if (value instanceof Integer) {
            editor.putInt(key, (Integer) value);
        } else if (value instanceof Long) {
            editor.putLong(key, (Long) value);
        } else if (value instanceof Float) {
            editor.putFloat(key, (Float) value);
        } else if (value instanceof String) {
            editor.putString(key, (String) value);
        } else if (value instanceof Set) {
            //noinspection unchecked
            editor.putStringSet(key, (Set<String>) value);
        }
    }

    // ---- operations, mirroring MultiSettings::impl's menu actions ------------

    /** Switch To: the current configuration's live settings are stashed, targetName's become live. No-op if targetName isn't a known other configuration. */
    static void selectConfiguration(Context context, String targetName) {
        String current = currentName(context);
        if (targetName.equals(current)) {
            return;
        }
        List<String> others = knownOtherNames(context);
        if (!others.contains(targetName)) {
            return;
        }

        Map<String, Object> targetSnapshot = snapshotStored(context, targetName);
        Map<String, ?> currentSnapshot = snapshotLive(context);

        writeStored(context, current, currentSnapshot);
        removeStored(context, targetName);
        restoreLive(context, targetSnapshot);

        others.remove(targetName);
        if (!others.contains(current)) {
            others.add(current);
        }
        setKnownOtherNames(context, others);
        store(context).edit().putString(KEY_CURRENT_NAME, targetName).apply();
    }

    /** Clone: copies sourceName (current or stored) into a new, uniquely-named configuration; returns the new name. */
    static String cloneConfiguration(Context context, String sourceName) {
        String current = currentName(context);
        Map<String, ?> source = sourceName.equals(current) ? snapshotLive(context) : snapshotStored(context, sourceName);

        String newName = uniqueCloneName(sourceName, allNames(context));
        writeStored(context, newName, source);

        List<String> others = knownOtherNames(context);
        others.add(newName);
        setKnownOtherNames(context, others);
        return newName;
    }

    /** Matches MultiSettings::impl::clone_configuration's naming: "X - Copy", then "X - Copy(1)", "X - Copy(2)", ... */
    static String uniqueCloneName(String sourceName, List<String> existingNames) {
        String root = sourceName + " - Copy";
        String candidate = root;
        int index = 0;
        while (existingNames.contains(candidate)) {
            index++;
            candidate = root + "(" + index + ")";
        }
        return candidate;
    }

    /** Clone Into: overwrites targetName's entire settings with sourceName's. */
    static void cloneInto(Context context, String sourceName, String targetName) {
        String current = currentName(context);
        Map<String, ?> source = sourceName.equals(current) ? snapshotLive(context) : snapshotStored(context, sourceName);
        if (targetName.equals(current)) {
            restoreLive(context, source);
        } else {
            writeStored(context, targetName, source);
        }
    }

    /** Reset: clears targetName's settings so every StationSettings getter's built-in default applies again. */
    static void resetConfiguration(Context context, String targetName) {
        if (targetName.equals(currentName(context))) {
            restoreLive(context, Collections.emptyMap());
        } else {
            writeStored(context, targetName, Collections.emptyMap());
        }
    }

    /** Rename: newName must not already be in {@link #allNames}. */
    static void renameConfiguration(Context context, String targetName, String newName) {
        String current = currentName(context);
        if (targetName.equals(current)) {
            store(context).edit().putString(KEY_CURRENT_NAME, newName).apply();
            return;
        }
        Map<String, Object> snapshot = snapshotStored(context, targetName);
        removeStored(context, targetName);
        writeStored(context, newName, snapshot);

        List<String> others = knownOtherNames(context);
        others.remove(targetName);
        others.add(newName);
        setKnownOtherNames(context, others);
    }

    /** Delete: refuses (no-op) if targetName is the current configuration, same as the real app's "suicide not allowed". */
    static void deleteConfiguration(Context context, String targetName) {
        if (targetName.equals(currentName(context))) {
            return;
        }
        removeStored(context, targetName);
        List<String> others = knownOtherNames(context);
        others.remove(targetName);
        setKnownOtherNames(context, others);
    }

    /**
     * Used by {@link WsjtxIniImporter}: writes/overwrites name as a stored
     * (non-current) configuration. Refuses (returns false) if name is the
     * current configuration -- an import should never silently clobber
     * whatever's live right now. Re-importing the same real .ini file is
     * safe to repeat: it overwrites the same stored name in place instead
     * of piling up numbered duplicates.
     */
    static boolean importProfile(Context context, String name, Map<String, ?> values) {
        if (name.equals(currentName(context))) {
            return false;
        }
        List<String> others = knownOtherNames(context);
        if (!others.contains(name)) {
            others.add(name);
            setKnownOtherNames(context, others);
        }
        writeStored(context, name, values);
        return true;
    }
}
