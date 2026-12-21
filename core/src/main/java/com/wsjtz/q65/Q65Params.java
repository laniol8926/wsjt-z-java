package com.wsjtz.q65;

/**
 * Q65's mode-space parameters, ported from {@code q65params.f90} and the
 * {@code ibwa}/{@code ibwb}/{@code maxiters} tuning in {@code
 * q65_decode.f90} at minimal ({@code ndepth=0}) search depth.
 */
final class Q65Params {
    private Q65Params() {}

    /** Samples per symbol at 12000 Sa/s for each T/R period (15,30,60,120,300 s). */
    static int sampsPerSymbol(int trPeriodSeconds) {
        switch (trPeriodSeconds) {
            case 15:
                return 1800;
            case 30:
                return 3600;
            case 60:
                return 7200;
            case 120:
                return 16000;
            case 300:
                return 41472;
            default:
                throw new IllegalArgumentException("invalid T/R period: " + trPeriodSeconds);
        }
    }

    /** Tone-spacing multiplier for submode 0..4 (A..E). */
    static int modeQ65(int submode) {
        return 1 << submode;
    }

    static final class IbwRange {
        final int ibwa;
        final int ibwb;
        final int maxIters;

        IbwRange(int ibwa, int ibwb, int maxIters) {
            this.ibwa = ibwa;
            this.ibwb = ibwb;
            this.maxIters = maxIters;
        }
    }

    /** Fast-fading bandwidth search range at minimal ndepth, from {@code q65_decode.f90}. */
    static IbwRange ibwRange(int modeQ65) {
        int ibwa;
        if (modeQ65 == 1) {
            ibwa = 1;
        } else if (modeQ65 == 2) {
            ibwa = 3;
        } else {
            ibwa = 8; // modeQ65 == 4, 8, or 16
        }
        int ibwb = Math.min(15, ibwa + 6);
        return new IbwRange(ibwa, ibwb, 40);
    }
}
