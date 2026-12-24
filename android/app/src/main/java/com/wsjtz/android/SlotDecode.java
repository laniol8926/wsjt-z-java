package com.wsjtz.android;

/** Plain value type for one decoded message -- mirrors python/wsjtzui/slot_decode.py. */
final class SlotDecode {
    final String hhmmss;
    final String mode;
    final double snrDb;
    final Double dtSeconds; // null for FT4, matching Ft4BatchDecoder.Decode's lack of a DT field
    final double freqHz;
    final String message;

    SlotDecode(String hhmmss, String mode, double snrDb, Double dtSeconds, double freqHz, String message) {
        this.hhmmss = hhmmss;
        this.mode = mode;
        this.snrDb = snrDb;
        this.dtSeconds = dtSeconds;
        this.freqHz = freqHz;
        this.message = message;
    }

    /** Same column layout established in Phase 17/18's BandActivityPanel. */
    String formatLine() {
        return formatLine(message);
    }

    /** Same as {@link #formatLine()} but with the message column replaced -- used for the "Remove extra characters from decodes" setting, which must display a cleaned-up message while leaving callsign/grid extraction running on the original. */
    String formatLine(String displayMessage) {
        String dt = dtSeconds == null ? "    " : String.format("%4.1f", dtSeconds);
        return String.format("%6s %4.0f %5s %5.0f ~  %s", hhmmss, snrDb, dt, freqHz, displayMessage);
    }
}
