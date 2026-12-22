package com.wsjtz.ft8;

/**
 * Port of WSJT-Z's {@code lib/ft2/gfsk_pulse.f90}: the smoothed
 * frequency-deviation pulse shape used by {@code gen_ft8wave.f90} to
 * synthesize a GFSK-modulated Tx waveform. Deliberately duplicated from
 * {@code com.wsjtz.ft4.GfskPulse} (same real source routine, shared
 * across several of the original's Tx generators) rather than exposed
 * cross-package, to keep the ft4/ft8 packages self-contained -- it's a
 * tiny, stable leaf function.
 */
final class GfskPulse {
    private GfskPulse() {}

    static double pulse(double b, double t) {
        double c = Math.PI * Math.sqrt(2.0 / Math.log(2.0));
        return 0.5 * (erf(c * b * (t + 0.5)) - erf(c * b * (t - 0.5)));
    }

    private static double erf(double x) {
        double sign = x < 0 ? -1 : 1;
        x = Math.abs(x);
        double a1 = 0.254829592;
        double a2 = -0.284496736;
        double a3 = 1.421413741;
        double a4 = -1.453152027;
        double a5 = 1.061405429;
        double p = 0.3275911;
        double t = 1.0 / (1.0 + p * x);
        double y = 1.0 - (((((a5 * t + a4) * t) + a3) * t + a2) * t + a1) * t * Math.exp(-x * x);
        return sign * y;
    }
}
