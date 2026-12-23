package com.wsjtz.android;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Backs the main screen's Filtering tab (New/New-on-band/Continents criteria): everything ever
 * worked (any band) plus the same broken out per-band, built from the ADIF log
 * ({@link AdifLog#readAll}) exactly like {@code MainActivity}'s own pre-existing
 * workedCalls/workedGrids/workedCountries sets (which still separately drive the Colors tab's
 * highlighting -- this is additional, not a replacement). Real app: logbook/logbook.cpp's
 * {@code LogBook::match}, called once with no band (all-time) and once with the current band;
 * mode is deliberately never part of the match here, same as the real app's own default
 * ({@code config_->highlight_by_mode()} off) -- this port has no such setting, so a QSO in any
 * mode counts as "worked" for every mode.
 */
final class WorkedIndex {
    private final Set<String> calls = new HashSet<>();
    private final Set<String> grids = new HashSet<>();
    private final Set<String> countries = new HashSet<>();
    private final Set<String> continents = new HashSet<>();
    private final Set<Integer> cqZones = new HashSet<>();
    private final Set<Integer> ituZones = new HashSet<>();

    private final Map<String, Set<String>> callsByBand = new HashMap<>();
    private final Map<String, Set<String>> gridsByBand = new HashMap<>();
    private final Map<String, Set<String>> countriesByBand = new HashMap<>();
    private final Map<String, Set<String>> continentsByBand = new HashMap<>();
    private final Map<String, Set<Integer>> cqZonesByBand = new HashMap<>();
    private final Map<String, Set<Integer>> ituZonesByBand = new HashMap<>();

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
        calls.clear();
        grids.clear();
        countries.clear();
        continents.clear();
        cqZones.clear();
        ituZones.clear();
        callsByBand.clear();
        gridsByBand.clear();
        countriesByBand.clear();
        continentsByBand.clear();
        cqZonesByBand.clear();
        ituZonesByBand.clear();
    }

    /** One ADIF log entry's worth of "worked" state -- {@code band} may be empty (unknown/old entry; just skips the per-band side). */
    void add(String call, String grid, CtyDatabase.Record record, String band) {
        calls.add(call);
        addTo(callsByBand, band, call);
        if (!grid.isEmpty()) {
            grids.add(grid);
            addTo(gridsByBand, band, grid);
        }
        // Real app (LogBook::match): an unknown entity never counts as a new country/continent/
        // zone ("we don't want to flag unknown entities") -- simplest way to get that here is to
        // just never add anything for one, so match() below naturally finds no entry either.
        if (!record.entityName.isEmpty()) {
            countries.add(record.entityName);
            addTo(countriesByBand, band, record.entityName);
        }
        if (!record.continent.isEmpty()) {
            continents.add(record.continent);
            addTo(continentsByBand, band, record.continent);
        }
        if (record.cqZone > 0) {
            cqZones.add(record.cqZone);
            addTo(cqZonesByBand, band, record.cqZone);
        }
        if (record.ituZone > 0) {
            ituZones.add(record.ituZone);
            addTo(ituZonesByBand, band, record.ituZone);
        }
    }

    Match match(String call, String grid, CtyDatabase.Record record, String band) {
        boolean unknownEntity = record.entityName.isEmpty();
        return new Match(
                calls.contains(call), containsFor(callsByBand, band, call),
                unknownEntity || countries.contains(record.entityName), unknownEntity || containsFor(countriesByBand, band, record.entityName),
                grids.contains(grid), containsFor(gridsByBand, band, grid),
                unknownEntity || continents.contains(record.continent), unknownEntity || containsFor(continentsByBand, band, record.continent),
                unknownEntity || cqZones.contains(record.cqZone), unknownEntity || containsFor(cqZonesByBand, band, record.cqZone),
                unknownEntity || ituZones.contains(record.ituZone), unknownEntity || containsFor(ituZonesByBand, band, record.ituZone));
    }

    private static <T> void addTo(Map<String, Set<T>> byBand, String band, T value) {
        if (band.isEmpty()) {
            return;
        }
        byBand.computeIfAbsent(band, b -> new HashSet<>()).add(value);
    }

    private static <T> boolean containsFor(Map<String, Set<T>> byBand, String band, T value) {
        if (band.isEmpty()) {
            return false;
        }
        Set<T> set = byBand.get(band);
        return set != null && set.contains(value);
    }
}
