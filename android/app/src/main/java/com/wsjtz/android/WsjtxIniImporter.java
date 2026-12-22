package com.wsjtz.android;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Parses a real desktop WSJT-X/WSJT-Z {@code .ini} settings file (Qt
 * QSettings INI format) well enough to pull out every named configuration
 * and the handful of settings this Android port actually has an equivalent
 * for -- confirmed against the real ai5ii-customized source
 * ({@code Configuration.cpp}'s own setting key names: {@code MyCall},
 * {@code MyGrid}, {@code Rig}, {@code CATSerialRate}, {@code Macros},
 * {@code Polling}; {@code SWL}/{@code darkMode} confirmed live in this
 * machine's own WSJT-X.ini's {@code [Common]} group) and cross-checked
 * against that same live file's actual {@code [MultiSettings]} group
 * (Default, QMX, FT-8557D, (tr)usdx, RS-978 - Copy, RS-978 - Copy(2), plus
 * whichever one is current per its {@code CurrentName} key).
 *
 * <p>Not a general QSettings parser: {@code @Variant(...)}/{@code
 * @ByteArray(...)} blob values (decode highlighting colors, window
 * geometry, ...) are left opaque on purpose -- this port's own simpler
 * per-type highlighting booleans have no faithful round-trip from that Qt
 * binary serialization, so those are intentionally left at this app's own
 * defaults rather than guessed at.
 */
final class WsjtxIniImporter {
    static final class Profile {
        final String name;
        String myCall;
        String myGrid;
        Boolean swlMode;
        Boolean darkMode;
        String macros;
        Integer baudRate;
        Integer pollIntervalSeconds;
        String rawRigName;
        int rigProtocol = StationSettings.RIG_PROTOCOL_NONE;

        Profile(String name) {
            this.name = name;
        }
    }

    private WsjtxIniImporter() {}

    static List<Profile> parse(String iniText) {
        Map<String, Map<String, String>> flat = new HashMap<>(); // profile name ("" = currently active) -> "Group/Key" -> value
        String currentSection = "";
        String currentName = null;

        for (String rawLine : iniText.split("\r?\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith(";") || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                currentSection = line.substring(1, line.length() - 1);
                continue;
            }
            int eq = line.indexOf('=');
            if (eq < 0) {
                continue;
            }
            String key = line.substring(0, eq);
            String value = line.substring(eq + 1);

            if ("MultiSettings".equals(currentSection)) {
                int firstSlash = key.indexOf('\\');
                if (firstSlash < 0) {
                    if ("CurrentName".equals(key)) {
                        currentName = value;
                    }
                    continue; // MultiSettingsPlaceHolder or another reserved bare key
                }
                String profileName = percentDecode(key.substring(0, firstSlash));
                String groupAndKey = key.substring(firstSlash + 1).replace('\\', '/');
                flat.computeIfAbsent(profileName, k -> new HashMap<>()).put(groupAndKey, value);
            } else if ("Configuration".equals(currentSection) || "Common".equals(currentSection)) {
                flat.computeIfAbsent("", k -> new HashMap<>()).put(currentSection + "/" + key, value);
            }
        }

        List<Profile> profiles = new ArrayList<>();
        for (Map.Entry<String, Map<String, String>> entry : flat.entrySet()) {
            String name = entry.getKey().isEmpty() ? (currentName != null ? currentName : MultiSettings.DEFAULT_NAME) : entry.getKey();
            profiles.add(buildProfile(name, entry.getValue()));
        }
        return profiles;
    }

    private static Profile buildProfile(String name, Map<String, String> values) {
        Profile profile = new Profile(name);
        profile.myCall = unquote(values.get("Configuration/MyCall"));
        profile.myGrid = unquote(values.get("Configuration/MyGrid"));
        profile.swlMode = parseBool(values.get("Common/SWL"));
        profile.darkMode = parseBool(values.get("Common/darkMode"));
        profile.macros = parseMacros(unquote(values.get("Configuration/Macros")));
        profile.baudRate = parseInt(values.get("Configuration/CATSerialRate"));
        profile.pollIntervalSeconds = parseInt(values.get("Configuration/Polling"));
        profile.rawRigName = unquote(values.get("Configuration/Rig"));
        profile.rigProtocol = inferRigProtocol(profile.rawRigName);
        return profile;
    }

    private static String percentDecode(String s) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length()) {
                try {
                    out.append((char) Integer.parseInt(s.substring(i + 1, i + 3), 16));
                    i += 3;
                    continue;
                } catch (NumberFormatException ignored) {
                    // not a valid escape, fall through and keep the '%' literally
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** Qt's QSettings INI writer quotes string values that have leading/trailing whitespace (confirmed live: {@code Rig="FLRig "}). */
    private static String unquote(String value) {
        if (value != null && value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static Boolean parseBool(String value) {
        if ("true".equalsIgnoreCase(value)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(value)) {
            return Boolean.FALSE;
        }
        return null;
    }

    private static Integer parseInt(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Qt writes a single-item QStringList as a bare string, multi-item as ", "-joined; this app's own macros are "\n"-joined. */
    private static String parseMacros(String value) {
        if (value == null) {
            return null;
        }
        return String.join("\n", value.split(", "));
    }

    private static int inferRigProtocol(String rigName) {
        if (rigName == null) {
            return StationSettings.RIG_PROTOCOL_NONE;
        }
        String lower = rigName.toLowerCase(Locale.US);
        if (lower.contains("mchf") || lower.contains("ft-817") || lower.contains("ft817")
                || lower.contains("ft-857") || lower.contains("ft857")) {
            return StationSettings.RIG_PROTOCOL_YAESU_FT817;
        }
        if (lower.contains("qmx") || lower.contains("usdx") || lower.contains("kenwood")
                || lower.contains("ts-480") || lower.contains("ts480")
                || lower.contains("ts-440") || lower.contains("ts440")) {
            return StationSettings.RIG_PROTOCOL_KENWOOD;
        }
        return StationSettings.RIG_PROTOCOL_NONE;
    }
}
