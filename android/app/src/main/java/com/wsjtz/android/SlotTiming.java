package com.wsjtz.android;

/**
 * Pure slot-timing math for the UTC-aligned FT8/FT4 capture scheduler --
 * deliberately free of any android.* import so it (and SlotCaptureEngineTest)
 * run as plain JVM unit tests, no emulator/device needed. Same simplified
 * wall-clock-aligned approach as the desktop Python port's live_capture.py
 * (real WSJT-Z's own timing is sample-count-driven and fires slightly before
 * the nominal boundary -- an intentional simplification here too).
 */
final class SlotTiming {
    static final int SAMPLE_RATE_HZ = 12000;

    private SlotTiming() {}

    static double periodSecondsForMode(String mode) {
        switch (mode) {
            case "FT8":
                return 15.0;
            case "FT4":
                return 7.5;
            default:
                throw new IllegalArgumentException("unknown mode: " + mode);
        }
    }

    /** The smallest multiple of periodSeconds (in millis) that is >= nowMillis. */
    static long nextSlotBoundaryMillis(long nowMillis, double periodSeconds) {
        return nextSlotBoundaryMillis(nowMillis, periodSeconds, null);
    }

    /**
     * Same as the two-arg form, but when {@code wantEvenSlot} is non-null,
     * skips forward one extra period if the next boundary's own UTC slot
     * index (periods since the epoch) doesn't have the requested parity --
     * the real app's "Tx even/1st" checkbox (txFirstCheckBox).
     */
    static long nextSlotBoundaryMillis(long nowMillis, double periodSeconds, Boolean wantEvenSlot) {
        long periodMillis = Math.round(periodSeconds * 1000);
        long rem = nowMillis % periodMillis;
        long boundary = rem == 0 ? nowMillis : nowMillis + (periodMillis - rem);
        if (wantEvenSlot != null) {
            boolean isEven = (boundary / periodMillis) % 2 == 0;
            if (isEven != wantEvenSlot) {
                boundary += periodMillis;
            }
        }
        return boundary;
    }

    static int samplesForPeriod(double periodSeconds) {
        return (int) Math.round(periodSeconds * SAMPLE_RATE_HZ);
    }
}
