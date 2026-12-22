package com.wsjtz.android;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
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
 * Reads/writes wsjtx_log.adi on the phone, in the same ADIF format the real
 * WSJT-X writes, so a log can move between them -- push an existing one here
 * and this app both reads it (Settings/Colors' Worked B4, New Call, New
 * Grid) and appends to it (Log QSO), unlike every other Colors highlight
 * category, which needs a DXCC/country database this port doesn't have.
 */
final class AdifLog {
    static final class Qso {
        final String call;
        final String grid;

        Qso(String call, String grid) {
            this.call = call;
            this.grid = grid;
        }
    }

    private static final String FILE_NAME = "wsjtx_log.adi";
    // ADIF fields look like <name:length>value or <name:length:type>value --
    // tolerant of either, and of field order/casing, since real ADIF files
    // (including ones re-exported from other loggers) vary on both.
    private static final Pattern FIELD = Pattern.compile("<(\\w+):(\\d+)(?::[^>]*)?>");

    private AdifLog() {}

    static File file(Context context) {
        return new File(context.getExternalFilesDir(null), FILE_NAME);
    }

    static List<Qso> readAll(Context context) {
        List<Qso> qsos = new ArrayList<>();
        File file = file(context);
        if (!file.exists()) {
            return qsos;
        }
        String content;
        try {
            content = new String(readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return qsos;
        }
        int headerEnd = content.toUpperCase(Locale.US).indexOf("<EOH>");
        String body = headerEnd >= 0 ? content.substring(headerEnd + 5) : content;
        for (String record : body.split("(?i)<eor>")) {
            Map<String, String> fields = parseFields(record);
            String call = fields.get("call");
            if (call != null && !call.isEmpty()) {
                qsos.add(new Qso(call.toUpperCase(Locale.US), fields.getOrDefault("gridsquare", "").toUpperCase(Locale.US)));
            }
        }
        return qsos;
    }

    /** Appends one QSO record, creating the file (with an ADIF header) first if it doesn't exist yet. */
    static void append(Context context, String call, String grid, String mode,
                        String rstSent, String rstRcvd, String myCall, String myGrid) {
        File file = file(context);
        boolean needsHeader = !file.exists();

        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyyMMdd", Locale.US);
        SimpleDateFormat timeFormat = new SimpleDateFormat("HHmmss", Locale.US);
        dateFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        timeFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        Date now = new Date();
        String date = dateFormat.format(now);
        String time = timeFormat.format(now);

        StringBuilder sb = new StringBuilder();
        if (needsHeader) {
            sb.append("WSJT-Z Android ADIF Export\n")
                    .append(adifField("adif_ver", "3.1.0"))
                    .append(adifField("programid", "WSJT-Z-Android"))
                    .append("<eoh>\n");
        }
        sb.append(adifField("call", call));
        if (!isEmpty(grid)) {
            sb.append(adifField("gridsquare", grid));
        }
        sb.append(adifField("mode", mode));
        if (!isEmpty(rstSent)) {
            sb.append(adifField("rst_sent", rstSent));
        }
        if (!isEmpty(rstRcvd)) {
            sb.append(adifField("rst_rcvd", rstRcvd));
        }
        sb.append(adifField("qso_date", date))
                .append(adifField("time_on", time))
                .append(adifField("qso_date_off", date))
                .append(adifField("time_off", time));
        if (!isEmpty(myCall)) {
            sb.append(adifField("station_callsign", myCall));
        }
        if (!isEmpty(myGrid)) {
            sb.append(adifField("my_gridsquare", myGrid));
        }
        sb.append("<eor>\n");

        try (FileOutputStream out = new FileOutputStream(file, true)) {
            out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new RuntimeException("Failed to write " + file, e);
        }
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

    private static byte[] readAllBytes(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
}
