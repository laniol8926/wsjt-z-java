package com.wsjtz.ft4;

/**
 * Port of WSJT-Z's {@code lib/ft2/gfsk_pulse.f90}: the smoothed
 * frequency-deviation pulse shape used by {@code gen_ft4wave.f90} (and
 * several other TX waveform generators) to synthesize a GFSK-modulated
 * reference signal. The original calls gfortran's {@code erf} intrinsic,
 * which has no Java equivalent; {@link #erf} is the standard
 * Abramowitz-Stegun 7.1.26 rational approximation (max error ~1.5e-7),
 * verified against real compiled {@code erf}/{@code gfsk_pulse} output for
 * the full pulse-table range {@code gen_ft4wave.f90} builds -- comfortably
 * within the original's own single-precision float budget.
 */
final class GfskPulse {
    private GfskPulse() {}

    static double pulse(double b, double t) {
        double c = Math.PI * Math.sqrt(2.0 / Math.log(2.0));
        return 0.5 * (erf(c * b * (t + 0.5)) - erf(c * b * (t - 0.5)));
    }

    static double erf(double x) {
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
