package com.wsjtz.android;

/** Real app's Configuration::SpecialOperatingActivity enum (Configuration.hpp) -- same order, same names. */
enum SpecialOperatingActivity {
    NONE("None"),
    NA_VHF("NA VHF"),
    EU_VHF("EU VHF Contest"),
    FIELD_DAY("ARRL Field Day"),
    RTTY("FT Roundup"),
    WW_DIGI("WW Digi Contest"),
    FOX("Fox"),
    HOUND("Hound"),
    ARRL_DIGI("ARRL Digi Contest"),
    Q65_PILEUP("Q65 Pileup");

    final String label;

    SpecialOperatingActivity(String label) {
        this.label = label;
    }

    /**
     * Real app's logqso.cpp accept() gate: {@code (NONE < special_op && special_op < FOX) ||
     * (special_op > HOUND)} -- every contest type except NONE/FOX/HOUND requires a Cabrillo
     * exchange and gets logged to the contest log. FOX/HOUND run through their own Fox log
     * instead (Phase 7, not implemented in this port).
     */
    boolean isCabrilloContest() {
        return this != NONE && this != FOX && this != HOUND;
    }

    /** FOX/HOUND select here (matching the real radio group) but have no engine behind them yet. */
    boolean isFoxOrHound() {
        return this == FOX || this == HOUND;
    }

    static SpecialOperatingActivity fromOrdinal(int ordinal) {
        SpecialOperatingActivity[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : NONE;
    }
}
