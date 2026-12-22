package com.wsjtz.android;

/**
 * Standard IARU "ALL region" FT8/FT4 calling frequencies, trimmed from real
 * WSJT-Z's own default frequency table (models/FrequencyList.cpp's
 * default_frequency_list) down to the bands/modes this port actually
 * implements. Region-specific variants, FreqCal markers, and every other
 * mode (JT65/JT9/WSPR/Q65/...) are deliberately left out -- this is the
 * practical subset for picking a band on a phone, not a full band-plan
 * editor like the real app's Settings > Frequencies table.
 *
 * <p>160m has no standard FT4 calling frequency in the real app's own
 * defaults either -- {@link #ft4Hz} falls back to the FT8 one there, same
 * as leaving that band's FT4 slot blank would otherwise just mean "pick
 * whatever FT8 uses".
 */
enum Band {
    M160("160m", 1_840_000, 1_840_000),
    M80("80m", 3_573_000, 3_575_000),
    M40("40m", 7_074_000, 7_047_500),
    M30("30m", 10_136_000, 10_140_000),
    M20("20m", 14_074_000, 14_080_000),
    M17("17m", 18_100_000, 18_104_000),
    M15("15m", 21_074_000, 21_140_000),
    M12("12m", 24_915_000, 24_919_000),
    M10("10m", 28_074_000, 28_180_000),
    M6("6m", 50_313_000, 50_318_000),
    M2("2m", 144_174_000, 144_170_000);

    final String label;
    final long ft8Hz;
    final long ft4Hz;

    Band(String label, long ft8Hz, long ft4Hz) {
        this.label = label;
        this.ft8Hz = ft8Hz;
        this.ft4Hz = ft4Hz;
    }

    /** The standard calling/working dial frequency for whichever of this port's two modes is current. */
    long dialHzFor(String mode) {
        return "FT4".equals(mode) ? ft4Hz : ft8Hz;
    }

    /** ADIF's Band enumeration spells these lowercase (e.g. "40m"), which {@link #label} already is. */
    String adifBand() {
        return label;
    }

    static Band[] all() {
        return values();
    }
}
