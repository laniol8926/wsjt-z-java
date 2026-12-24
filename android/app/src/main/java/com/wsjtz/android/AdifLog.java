package com.wsjtz.android;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads/writes wsjtx_log.adi in the public Downloads folder (not this
 * app's private storage) so a file manager can see it directly, and a
 * log can move between here and a real WSJT-X/WSJT-Z install. Scoped
 * storage (API 29+, which is what every realistic target device runs)
 * has no raw filesystem path for another app's view of Downloads any
 * more, so that side goes through MediaStore; below API 29 a plain
 * java.io.File in the public Downloads directory still works directly.
 */
final class AdifLog {
    static final class Qso {
        final String call;
        final String grid;
        final String band;
        final String mode;

        Qso(String call, String grid, String band, String mode) {
            this.call = call;
            this.grid = grid;
            this.band = band;
            this.mode = mode;
        }
    }

    // Deliberately not "wsjtx_log.adi": MediaStore enforces unique
    // (display name, relative path) pairs across every app, not just this
    // one, and silently renames a colliding insert (to "wsjtx_log (1).adi")
    // -- changing the stored row's actual display name, so this app's own
    // next find-or-create would no longer match it either, and would
    // silently create yet another copy. A name a user wouldn't also pick
    // for their own reference copy of a real WSJT-X log avoids that class
    // of bug entirely, at the cost of not being a byte-for-byte-same
    // filename as the desktop app's.
    static final String DISPLAY_NAME = "wsjtx_log_android.adi";
    static final String DISPLAY_LOCATION = "Downloads/" + DISPLAY_NAME;
    private static final String RELATIVE_PATH = Environment.DIRECTORY_DOWNLOADS + "/";
    // ADIF fields look like <name:length>value or <name:length:type>value --
    // tolerant of either, and of field order/casing, since real ADIF files
    // (including ones re-exported from other loggers) vary on both.
    private static final Pattern FIELD = Pattern.compile("<(\\w+):(\\d+)(?::[^>]*)?>");

    // MediaStore's by-name query only ever returns rows this app itself
    // created (scoped storage hides other apps'/adb's own rows from a query
    // even though MediaStore still sees them well enough to auto-rename a
    // colliding insert) -- so a stray same-named file dropped in Downloads by
    // anything other than this app (e.g. an earlier "adb push" of a real log
    // for testing) permanently shadows the canonical name: every find-or-
    // create call below would otherwise re-query, fail to find it, and
    // silently create a fresh "wsjtx_log_android (N).adi" every single time.
    // Remembering the URI this app itself successfully created/found once
    // sidesteps that: every later call reuses the exact same row directly,
    // without ever re-querying by name.
    private static final String PREFS_NAME = "adif_log";
    private static final String KEY_URI = "uri";
    private static final String KEY_LINKED_URI = "linked_uri";

    private AdifLog() {}

    private static Uri rememberedUri(Context context) {
        String stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_URI, null);
        return stored == null ? null : Uri.parse(stored);
    }

    private static void rememberUri(Context context, Uri uri) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_URI, uri.toString()).apply();
    }

    /**
     * Settings/Reporting's "Link external log file...": an ongoing read+write link to a real
     * wsjtx_log.adi the user picked (e.g. the actual desktop WSJT-Z log, synced/copied into this
     * same Downloads folder) -- once set, every read/append/replace below goes straight to that
     * file instead of this app's own separately-named MediaStore row, so this app and the desktop
     * app share one single log rather than keeping two that silently diverge.
     */
    static Uri linkedUri(Context context) {
        String stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_LINKED_URI, null);
        return stored == null ? null : Uri.parse(stored);
    }

    static void setLinkedFile(Context context, Uri uri) {
        context.getContentResolver().takePersistableUriPermission(uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_LINKED_URI, uri.toString()).apply();
    }

    static void clearLinkedFile(Context context) {
        Uri uri = linkedUri(context);
        if (uri != null) {
            try {
                context.getContentResolver().releasePersistableUriPermission(uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (SecurityException e) {
                // Already released (e.g. the file was deleted) -- fine, we're clearing the pref either way.
            }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().remove(KEY_LINKED_URI).apply();
    }

    /** Human-readable label for Settings/Reporting's log-file row, reflecting whichever location is actually active. */
    static String currentLocationLabel(Context context) {
        Uri linked = linkedUri(context);
        if (linked != null) {
            String name = queryDisplayName(context, linked);
            return "Linked file: " + (name != null ? name : linked.toString());
        }
        return DISPLAY_LOCATION;
    }

    private static boolean isEmptyOrMissing(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE);
                return index < 0 || cursor.isNull(index) || cursor.getLong(index) == 0L;
            }
        } catch (RuntimeException e) {
            // Fall through: treat an unqueryable uri as needing a header, same as "missing".
        }
        return true;
    }

    private static String queryDisplayName(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    return cursor.getString(index);
                }
            }
        } catch (RuntimeException e) {
            // Fall through to the raw uri string.
        }
        return null;
    }

    static List<Qso> readAll(Context context) {
        List<Qso> qsos = new ArrayList<>();
        byte[] bytes = readAllBytes(context);
        if (bytes == null) {
            return qsos;
        }
        String content = new String(bytes, StandardCharsets.UTF_8);
        int headerEnd = content.toUpperCase(Locale.US).indexOf("<EOH>");
        String body = headerEnd >= 0 ? content.substring(headerEnd + 5) : content;
        for (String record : body.split("(?i)<eor>")) {
            Map<String, String> fields = parseFields(record);
            String call = fields.get("call");
            if (call != null && !call.isEmpty()) {
                qsos.add(new Qso(call.toUpperCase(Locale.US),
                        fields.getOrDefault("gridsquare", "").toUpperCase(Locale.US),
                        fields.getOrDefault("band", "").toLowerCase(Locale.US),
                        fields.getOrDefault("mode", "").toUpperCase(Locale.US)));
            }
        }
        return qsos;
    }

    /** Appends one QSO record, creating the file (with an ADIF header) first if it doesn't exist yet. */
    static void append(Context context, String call, String grid, String mode, String band,
                        String rstSent, String rstRcvd, String myCall, String myGrid) {
        append(context, call, grid, mode, band, rstSent, rstRcvd, myCall, myGrid,
                new Date(), new Date(), "", "", "", "", "", "", "");
    }

    /**
     * Full real field set, confirmed against logbook.cpp's QSOToADIF: adds name/tx_pwr/comment/
     * operator/prop_mode/freq, real start/end timestamps instead of "now", and the same
     * exchange-to-stx/srx heuristic the real app uses (last/first space-separated word of the
     * exchange text, if numeric, becomes the serial number).
     */
    static void append(Context context, String call, String grid, String mode, String band,
                        String rstSent, String rstRcvd, String myCall, String myGrid,
                        Date startUtc, Date endUtc, String name, String txPower, String comments,
                        String operatorCall, String propMode, String exchSent, String exchRcvd) {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyyMMdd", Locale.US);
        SimpleDateFormat timeFormat = new SimpleDateFormat("HHmmss", Locale.US);
        dateFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        timeFormat.setTimeZone(TimeZone.getTimeZone("UTC"));

        StringBuilder sb = new StringBuilder();
        sb.append(adifField("call", call));
        if (!isEmpty(grid)) {
            sb.append(adifField("gridsquare", grid));
        }
        // Real app's QSOToADIF: FT2/FT4/FST4/Q65 log as ADIF mode "MFSK" with the real mode as submode.
        if (mode.equals("FT2") || mode.equals("FT4") || mode.equals("FST4") || mode.equals("Q65")) {
            sb.append(adifField("mode", "MFSK")).append(adifField("submode", mode));
        } else {
            sb.append(adifField("mode", mode));
        }
        if (!isEmpty(band)) {
            sb.append(adifField("band", band));
        }
        if (!isEmpty(rstSent)) {
            sb.append(adifField("rst_sent", rstSent));
        }
        if (!isEmpty(rstRcvd)) {
            sb.append(adifField("rst_rcvd", rstRcvd));
        }
        sb.append(adifField("qso_date", dateFormat.format(startUtc)))
                .append(adifField("time_on", timeFormat.format(startUtc)))
                .append(adifField("qso_date_off", dateFormat.format(endUtc)))
                .append(adifField("time_off", timeFormat.format(endUtc)));
        if (!isEmpty(myCall)) {
            sb.append(adifField("station_callsign", myCall));
        }
        if (!isEmpty(myGrid)) {
            sb.append(adifField("my_gridsquare", myGrid));
        }
        if (!isEmpty(txPower)) {
            sb.append(adifField("tx_pwr", txPower));
        }
        if (!isEmpty(comments)) {
            sb.append(adifField("comment", comments));
        }
        if (!isEmpty(name)) {
            sb.append(adifField("name", name));
        }
        if (!isEmpty(operatorCall)) {
            sb.append(adifField("operator", operatorCall));
        }
        if (!isEmpty(propMode)) {
            sb.append(adifField("prop_mode", propMode));
        }
        String stx = exchangeSerial(exchSent, true);
        if (!isEmpty(stx)) {
            sb.append(adifField("stx", stx));
        }
        String srx = exchangeSerial(exchRcvd, false);
        if (!isEmpty(srx)) {
            sb.append(adifField("srx", srx));
        }
        sb.append("<eor>\n");

        appendRaw(context, sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Real app's QSOToADIF: a space-separated exchange's serial number is the last word for
     * xSent (stx) and the second word for a 2-word xRcvd (srx), if that word is purely numeric.
     */
    private static String exchangeSerial(String exchange, boolean sent) {
        if (isEmpty(exchange)) {
            return "";
        }
        String[] words = exchange.trim().split("\\s+");
        if (sent) {
            String last = words[words.length - 1];
            return isNumeric(last) ? last : "";
        }
        if (words.length == 2 && isNumeric(words[1])) {
            return words[1];
        }
        return "";
    }

    private static boolean isNumeric(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) return false;
        }
        return true;
    }

    /**
     * Settings/Reporting's "Import existing log...": replaces
     * Downloads/wsjtx_log.adi wholesale with the picked file's content,
     * the same as copying a log over from another WSJT-X/WSJT-Z install.
     */
    static void importFrom(Context context, Uri sourceUri) throws IOException {
        byte[] bytes;
        try (InputStream in = context.getContentResolver().openInputStream(sourceUri)) {
            if (in == null) {
                throw new IOException("Could not open " + sourceUri);
            }
            bytes = readAllBytes(in);
        }
        writeRaw(context, bytes);
    }

    /** File > Erase wsjtx_log.adi: replaces the log with just a fresh header, same net effect as the real app's delete-and-recreate without disturbing a linked external file's identity. */
    static void eraseLog(Context context) throws IOException {
        writeRaw(context, header());
    }

    private static boolean isEmpty(String s) {
        return s == null || s.isEmpty();
    }

    private static String adifField(String name, String value) {
        return "<" + name + ":" + value.length() + ">" + value + " ";
    }

    private static Map<String, String> parseFields(String record) {
        Map<String, String> fields = new HashMap<>();
        Matcher m = FIELD.matcher(record);
        while (m.find()) {
            String name = m.group(1).toLowerCase(Locale.US);
            int length = Integer.parseInt(m.group(2));
            int start = m.end();
            int end = Math.min(start + length, record.length());
            if (start <= record.length()) {
                fields.put(name, record.substring(start, end));
            }
        }
        return fields;
    }

    private static byte[] header() {
        return ("WSJT-Z Android ADIF Export\n"
                + adifField("adif_ver", "3.1.0")
                + adifField("programid", "WSJT-Z-Android")
                + "<eoh>\n").getBytes(StandardCharsets.UTF_8);
    }

    // --- Storage backend: MediaStore (API 29+) or a plain File (API 24-28) ---

    private static byte[] readAllBytes(Context context) {
        Uri linked = linkedUri(context);
        if (linked != null) {
            try (InputStream in = context.getContentResolver().openInputStream(linked)) {
                return in == null ? null : readAllBytes(in);
            } catch (IOException e) {
                return null;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Uri remembered = rememberedUri(context);
            if (remembered != null) {
                try (InputStream in = context.getContentResolver().openInputStream(remembered)) {
                    if (in != null) {
                        return readAllBytes(in);
                    }
                } catch (IOException e) {
                    // Fall through: the remembered row is gone (e.g. the file was
                    // deleted from outside this app) -- re-resolve it below.
                }
            }
            Uri uri = findMediaStoreEntry(context);
            if (uri == null) {
                return null;
            }
            rememberUri(context, uri);
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                return in == null ? null : readAllBytes(in);
            } catch (IOException e) {
                return null;
            }
        }
        File file = legacyFile();
        if (!file.exists()) {
            return null;
        }
        try (FileInputStream in = new FileInputStream(file)) {
            return readAllBytes(in);
        } catch (IOException e) {
            return null;
        }
    }

    private static void appendRaw(Context context, byte[] recordBytes) {
        Uri linked = linkedUri(context);
        if (linked != null) {
            ContentResolver resolver = context.getContentResolver();
            boolean needsHeader = isEmptyOrMissing(context, linked);
            try (OutputStream out = resolver.openOutputStream(linked, "wa")) {
                if (out == null) {
                    throw new IOException("Could not open " + linked);
                }
                if (needsHeader) {
                    out.write(header());
                }
                out.write(recordBytes);
            } catch (IOException e) {
                throw new RuntimeException("Failed to write " + linked, e);
            }
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = context.getContentResolver();
            Uri uri = rememberedUri(context);
            if (uri != null) {
                try (OutputStream out = resolver.openOutputStream(uri, "wa")) {
                    if (out != null) {
                        out.write(recordBytes);
                        return;
                    }
                } catch (IOException e) {
                    // Fall through: re-resolve/re-create below, same as a null uri.
                }
            }
            uri = findMediaStoreEntry(context);
            boolean needsHeader = uri == null;
            if (uri == null) {
                uri = createMediaStoreEntry(context);
            }
            rememberUri(context, uri);
            try (OutputStream out = resolver.openOutputStream(uri, needsHeader ? "w" : "wa")) {
                if (out == null) {
                    throw new IOException("Could not open " + uri);
                }
                if (needsHeader) {
                    out.write(header());
                }
                out.write(recordBytes);
            } catch (IOException e) {
                throw new RuntimeException("Failed to write " + DISPLAY_LOCATION, e);
            }
            return;
        }
        File file = legacyFile();
        boolean needsHeader = !file.exists();
        try (FileOutputStream out = new FileOutputStream(file, true)) {
            if (needsHeader) {
                out.write(header());
            }
            out.write(recordBytes);
        } catch (IOException e) {
            throw new RuntimeException("Failed to write " + file, e);
        }
    }

    /** Replaces the file wholesale (Import existing log...). */
    private static void writeRaw(Context context, byte[] bytes) throws IOException {
        Uri linked = linkedUri(context);
        if (linked != null) {
            try (OutputStream out = context.getContentResolver().openOutputStream(linked, "w")) {
                if (out == null) {
                    throw new IOException("Could not open " + linked);
                }
                out.write(bytes);
            }
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = context.getContentResolver();
            Uri uri = rememberedUri(context);
            if (uri != null) {
                try (OutputStream out = resolver.openOutputStream(uri, "w")) {
                    if (out != null) {
                        out.write(bytes);
                        return;
                    }
                } catch (IOException e) {
                    // Fall through: re-resolve/re-create below, same as a null uri.
                }
            }
            uri = findMediaStoreEntry(context);
            if (uri == null) {
                uri = createMediaStoreEntry(context);
            }
            rememberUri(context, uri);
            try (OutputStream out = resolver.openOutputStream(uri, "w")) {
                if (out == null) {
                    throw new IOException("Could not open " + uri);
                }
                out.write(bytes);
            }
            return;
        }
        File file = legacyFile();
        file.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(bytes);
        }
    }

    private static Uri findMediaStoreEntry(Context context) {
        Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        String[] projection = {MediaStore.Downloads._ID};
        String selection = MediaStore.Downloads.DISPLAY_NAME + "=? AND " + MediaStore.Downloads.RELATIVE_PATH + "=?";
        String[] args = {DISPLAY_NAME, RELATIVE_PATH};
        try (Cursor cursor = context.getContentResolver().query(collection, projection, selection, args, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID));
                return ContentUris.withAppendedId(collection, id);
            }
        }
        return null;
    }

    private static Uri createMediaStoreEntry(Context context) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, DISPLAY_NAME);
        // Not "text/plain": that has a canonical ".txt" extension, and
        // MediaStore silently renames a mismatched DISPLAY_NAME (here,
        // ".adi") to match it. octet-stream has no canonical extension,
        // so the ".adi" name sticks.
        values.put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream");
        values.put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE_PATH);
        Uri uri = context.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new RuntimeException("Failed to create " + DISPLAY_LOCATION);
        }
        return uri;
    }

    private static File legacyFile() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), DISPLAY_NAME);
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
