package com.wsjtz.android;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Backs both the main screen's Filtering tab (New/New-on-band/Continents criteria) and the
 * Colors tab's New Call/New Grid/New DXCC/.../Worked B4 highlighting, built from the ADIF log
 * ({@link AdifLog#readAll}) exactly like {@code MainActivity}'s own pre-existing
 * workedCalls/workedGrids/workedCountries sets (which still separately drive the Colors tab's
 * older, simpler New Call/New Grid/Worked B4 checkboxes -- this is additional, not a
 * replacement). Real app: logbook/logbook.cpp's {@code LogBook::match}, backed by
 * logbook/WorkedBefore.cpp's per-entry (call, grid, band, mode, country, continent, CQ zone,
 * ITU zone) set, called once with no band (all-time) and once with the current band; mode is
 * only ever considered when "Highlight by Mode" is on (an empty {@code mode} argument to
 * {@link #match} means "ignore mode", matching the real app's
 * {@code highlight_by_mode() ? mode : QString{}} substitution). A plain linear scan over every
 * logged QSO (not a set-per-field index like the real app's boost::multi_index) -- simpler, and
 * plenty fast for how many QSOs a phone's own log will ever realistically hold.
 */
final class WorkedIndex {
    private static final class Entry {
        final String call;
        final String grid;
        final String band;
        final String mode;
        final String country;
        final String continent;
        final int cqZone;
        final int ituZone;

        Entry(String call, String grid, String band, String mode, String country, String continent, int cqZone, int ituZone) {
            this.call = call;
            this.grid = grid;
            this.band = band;
            this.mode = mode;
            this.country = country;
            this.continent = continent;
            this.cqZone = cqZone;
            this.ituZone = ituZone;
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    static final class Match {
        final boolean callB4;
        final boolean callB4onBand;
        final boolean countryB4;
        final boolean countryB4onBand;
        final boolean gridB4;
        final boolean gridB4onBand;
        final boolean continentB4;
        final boolean continentB4onBand;
        final boolean cqZoneB4;
        final boolean cqZoneB4onBand;
        final boolean ituZoneB4;
        final boolean ituZoneB4onBand;

        Match(boolean callB4, boolean callB4onBand, boolean countryB4, boolean countryB4onBand,
                boolean gridB4, boolean gridB4onBand, boolean continentB4, boolean continentB4onBand,
                boolean cqZoneB4, boolean cqZoneB4onBand, boolean ituZoneB4, boolean ituZoneB4onBand) {
            this.callB4 = callB4;
            this.callB4onBand = callB4onBand;
            this.countryB4 = countryB4;
            this.countryB4onBand = countryB4onBand;
            this.gridB4 = gridB4;
            this.gridB4onBand = gridB4onBand;
            this.continentB4 = continentB4;
            this.continentB4onBand = continentB4onBand;
            this.cqZoneB4 = cqZoneB4;
            this.cqZoneB4onBand = cqZoneB4onBand;
            this.ituZoneB4 = ituZoneB4;
            this.ituZoneB4onBand = ituZoneB4onBand;
        }
    }

    void clear() {
        entries.clear();
    }

    /** One ADIF log entry's worth of "worked" state. {@code band}/{@code mode} may be empty (older entries). */
    void add(String call, String grid, CtyDatabase.Record record, String band, String mode) {
        entries.add(new Entry(call.toUpperCase(Locale.US), grid.toUpperCase(Locale.US),
                band.toUpperCase(Locale.US), mode.toUpperCase(Locale.US),
                record.entityName, record.continent, record.cqZone, record.ituZone));
    }

    /**
     * @param mode          current QSO mode to require a match on, or "" to ignore mode entirely
     *                      (Settings/Colors' "Highlight by Mode" checkbox off, the real default).
     * @param onlyGridFields Settings/Colors' "Only grid Fields sought": when true, two grids match
     *                      on their leading 2-letter Maidenhead field (e.g. EN37/EN41), not the
     *                      full 4-character square.
     */
    Match match(String call, String grid, CtyDatabase.Record record, String band, String mode, boolean onlyGridFields) {
        String upperCall = call.toUpperCase(Locale.US);
        String upperGrid = grid.toUpperCase(Locale.US);
        String upperBand = band.toUpperCase(Locale.US);
        String upperMode = mode.toUpperCase(Locale.US);
        String gridKey = onlyGridFields ? fieldOf(upperGrid) : upperGrid;
        boolean unknownEntity = record.entityName.isEmpty();

        boolean callB4 = false, callB4onBand = false;
        boolean countryB4 = false, countryB4onBand = false;
        boolean gridB4 = false, gridB4onBand = false;
        boolean continentB4 = false, continentB4onBand = false;
        boolean cqZoneB4 = false, cqZoneB4onBand = false;
        boolean ituZoneB4 = false, ituZoneB4onBand = false;

        for (Entry e : entries) {
            if (!upperMode.isEmpty() && !upperMode.equals(e.mode)) {
                continue;
            }
            boolean onBand = !upperBand.isEmpty() && upperBand.equals(e.band);
            if (upperCall.equals(e.call)) {
                callB4 = true;
                if (onBand) callB4onBand = true;
            }
            if (!unknownEntity && record.entityName.equals(e.country)) {
                countryB4 = true;
                if (onBand) countryB4onBand = true;
            }
            if (!upperGrid.isEmpty() && !e.grid.isEmpty()
                    && gridKey.equals(onlyGridFields ? fieldOf(e.grid) : e.grid)) {
                gridB4 = true;
                if (onBand) gridB4onBand = true;
            }
            if (!unknownEntity && !record.continent.isEmpty() && record.continent.equals(e.continent)) {
                continentB4 = true;
                if (onBand) continentB4onBand = true;
            }
            if (!unknownEntity && record.cqZone > 0 && record.cqZone == e.cqZone) {
                cqZoneB4 = true;
                if (onBand) cqZoneB4onBand = true;
            }
            if (!unknownEntity && record.ituZone > 0 && record.ituZone == e.ituZone) {
                ituZoneB4 = true;
                if (onBand) ituZoneB4onBand = true;
            }
        }

        // Real app (LogBook::match): "we don't want to flag unknown entities" -- an unrecognized
        // callsign's country/continent/zone are all treated as already-worked.
        if (unknownEntity) {
            countryB4 = countryB4onBand = true;
            continentB4 = continentB4onBand = true;
            cqZoneB4 = cqZoneB4onBand = true;
            ituZoneB4 = ituZoneB4onBand = true;
        }

        return new Match(callB4, callB4onBand, countryB4, countryB4onBand, gridB4, gridB4onBand,
                continentB4, continentB4onBand, cqZoneB4, cqZoneB4onBand, ituZoneB4, ituZoneB4onBand);
    }

    private static String fieldOf(String grid) {
        return grid.length() >= 2 ? grid.substring(0, 2) : grid;
    }
}
