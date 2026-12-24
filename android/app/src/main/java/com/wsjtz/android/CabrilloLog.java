package com.wsjtz.android;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Real app's models/CabrilloLog.cpp/.hpp: a per-contest QSO log, separate from the ADIF log
 * (AdifLog), populated only while a Cabrillo-contest {@link SpecialOperatingActivity} is active.
 * The real app backs this with its own SQLite table; this port uses a private app-storage CSV
 * file instead (same pattern as {@code LotwUsers}), since there's no SQLite usage anywhere else
 * in this port either.
 */
final class CabrilloLog {
    static final class Qso {
        final long frequencyHz;
        final String mode;
        final long whenEpochSeconds;
        final String call;
        final String exchangeSent;
        final String exchangeRcvd;
        final String band;

        Qso(long frequencyHz, String mode, long whenEpochSeconds, String call, String exchangeSent, String exchangeRcvd, String band) {
            this.frequencyHz = frequencyHz;
            this.mode = mode;
            this.whenEpochSeconds = whenEpochSeconds;
            this.call = call;
            this.exchangeSent = exchangeSent;
            this.exchangeRcvd = exchangeRcvd;
            this.band = band;
        }
    }

    private CabrilloLog() {
    }

    private static File file(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), "cabrillo_log.csv");
    }

    /** Real app's CabrilloLog::add_QSO -- returns false only if the underlying write fails (real app: SQL insert failure). */
    static synchronized boolean addQso(Context context, long frequencyHz, String mode, long whenEpochSeconds,
                                        String call, String exchangeSent, String exchangeRcvd, String band) {
        List<Qso> qsos = load(context);
        qsos.add(new Qso(frequencyHz, mode, whenEpochSeconds, call, exchangeSent, exchangeRcvd, band));
        return save(context, qsos);
    }

    static synchronized int nQso(Context context) {
        return load(context).size();
    }

    /** Real app's CabrilloLog::reset -- erases the contest log; QSOs already written to the ADIF log are untouched. */
    static synchronized void reset(Context context) {
        File f = file(context);
        if (f.exists()) {
            f.delete();
        }
    }

    /** Most-recent-first, matching the real model's {@code setSort(..., Qt::DescendingOrder)}. */
    static synchronized List<Qso> list(Context context) {
        List<Qso> qsos = load(context);
        Collections.reverse(qsos);
        return qsos;
    }

    /**
     * Real app's CabrilloLog::export_qsos: one fixed-width "QSO:" line per contact, in the exact
     * Cabrillo v3 format the real app emits (frequency, "DG" mode code for digital, date/time,
     * my call, exchange sent, worked call, exchange received).
     */
    static synchronized void exportQsos(Context context, PrintWriter out) {
        List<Qso> qsos = load(context);
        // Real app exports in chronological (ascending) order -- the opposite of the log view's own sort.
        for (Qso q : qsos) {
            String freq = cabrilloFrequencyString(q.band, q.frequencyHz);
            String when = String.format(Locale.US, "%1$tY-%1$tm-%1$td %1$tH%1$tM",
                    new java.util.Date(q.whenEpochSeconds * 1000L));
            out.printf(Locale.US, "QSO: %1$5s DG %2$s %3$-12s %4$-13s %5$-12s %6$-13s\n",
                    freq, when, StationSettings.myCall(context), q.exchangeSent, q.call, q.exchangeRcvd);
        }
    }

    /** Real app's CabrilloLog::impl::cabrillo_frequency_string -- band-name-to-Cabrillo-code table for VHF/UHF/microwave bands, plain kHz otherwise. */
    private static String cabrilloFrequencyString(String band, long frequencyHz) {
        switch (band) {
            case "1mm": return "LIGHT";
            case "2mm": return "241G";
            case "2.5mm": return "134G";
            case "4mm": return "75G";
            case "6mm": return "47G";
            case "1.25cm": return "24G";
            case "3cm": return "10G";
            case "6cm": return "5.7G";
            case "9cm": return "3.4G";
            case "13cm": return "2.3G";
            case "23cm": return "1.2G";
            case "33cm": return "902";
            case "70cm": return "432";
            case "1.25m": return "222";
            case "2m": return "144";
            case "4m": return "70";
            case "6m": return "50";
            default: return String.valueOf(frequencyHz / 1000L);
        }
    }

    private static List<Qso> load(Context context) {
        List<Qso> qsos = new ArrayList<>();
        File f = file(context);
        if (!f.exists()) {
            return qsos;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    continue;
                }
                String[] parts = line.split("\t", -1);
                if (parts.length != 7) {
                    continue;
                }
                qsos.add(new Qso(Long.parseLong(parts[0]), parts[1], Long.parseLong(parts[2]),
                        parts[3], parts[4], parts[5], parts[6]));
            }
        } catch (IOException | NumberFormatException e) {
            return new ArrayList<>();
        }
        return qsos;
    }

    private static boolean save(Context context, List<Qso> qsos) {
        File tempFile = new File(context.getApplicationContext().getFilesDir(), "cabrillo_log.csv.tmp");
        try (PrintWriter writer = new PrintWriter(new FileOutputStream(tempFile), false, StandardCharsets.UTF_8)) {
            for (Qso q : qsos) {
                writer.printf(Locale.US, "%d\t%s\t%d\t%s\t%s\t%s\t%s\n",
                        q.frequencyHz, q.mode, q.whenEpochSeconds, q.call, q.exchangeSent, q.exchangeRcvd, q.band);
            }
            writer.flush();
            if (writer.checkError()) {
                return false;
            }
        } catch (IOException e) {
            return false;
        }
        return tempFile.renameTo(file(context));
    }
}
