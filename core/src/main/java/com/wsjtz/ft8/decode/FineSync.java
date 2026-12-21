package com.wsjtz.ft8.decode;

/**
 * Port of WSJT-Z's {@code lib/ft8/sync8d.f90} and {@code lib/ft8/twkfreq1.f90}:
 * fine time/frequency sync refinement around a coarse {@link
 * SyncCandidateSearch} candidate, against the downsampled (32
 * samples/symbol) baseband signal {@link Downsample} produces.
 */
public final class FineSync {
    private static final int NP2 = 2812;
    private static final int[] ICOS7 = {3, 1, 4, 0, 6, 5, 2};

    private final double[][] csyncRe = new double[7][32];
    private final double[][] csyncIm = new double[7][32];

    public FineSync() {
        double twopi = 8.0 * Math.atan(1.0);
        for (int i = 0; i < 7; i++) {
            double phi = 0.0;
            double dphi = twopi * ICOS7[i] / 32.0;
            for (int j = 0; j < 32; j++) {
                csyncRe[i][j] = Math.cos(phi);
                csyncIm[i][j] = Math.sin(phi);
                phi = (phi + dphi) % twopi;
            }
        }
    }

    /**
     * Port of {@code sync8d}: sync power for a candidate sample offset
     * {@code i0} into the downsampled signal, optionally applying a
     * per-symbol frequency tweak ({@code ctwk}, 32 complex values).
     */
    public double syncPower(double[] cd0Re, double[] cd0Im, int i0, double[] ctwkRe, double[] ctwkIm,
            boolean applyTweak) {
        double sync = 0;
        for (int i = 0; i < 7; i++) {
            int i1 = i0 + i * 32;
            int i2 = i1 + 36 * 32;
            int i3 = i1 + 72 * 32;

            double[] csync2Re = new double[32];
            double[] csync2Im = new double[32];
            for (int j = 0; j < 32; j++) {
                if (applyTweak) {
                    csync2Re[j] = ctwkRe[j] * csyncRe[i][j] - ctwkIm[j] * csyncIm[i][j];
                    csync2Im[j] = ctwkRe[j] * csyncIm[i][j] + ctwkIm[j] * csyncRe[i][j];
                } else {
                    csync2Re[j] = csyncRe[i][j];
                    csync2Im[j] = csyncIm[i][j];
                }
            }

            sync += power(correlate(cd0Re, cd0Im, i1, csync2Re, csync2Im));
            sync += power(correlate(cd0Re, cd0Im, i2, csync2Re, csync2Im));
            sync += power(correlate(cd0Re, cd0Im, i3, csync2Re, csync2Im));
        }
        return sync;
    }

    private static double[] correlate(double[] cd0Re, double[] cd0Im, int start, double[] csync2Re,
            double[] csync2Im) {
        if (start < 0 || start + 31 > NP2 - 1) {
            return new double[] {0, 0};
        }
        double zr = 0;
        double zi = 0;
        for (int k = 0; k < 32; k++) {
            double a = cd0Re[start + k];
            double b = cd0Im[start + k];
            double c = csync2Re[k];
            double d = -csync2Im[k]; // conjugate
            zr += a * c - b * d;
            zi += a * d + b * c;
        }
        return new double[] {zr, zi};
    }

    private static double power(double[] z) {
        return z[0] * z[0] + z[1] * z[1];
    }

    /**
     * Port of {@code twkfreq1}: applies a polynomial frequency-correction
     * phase ramp to a complex signal. Only {@code a[0]} (a constant
     * frequency shift) is used anywhere in this phase's scope -- the rest
     * default to 0 and their higher-order terms vanish -- but the full
     * polynomial is ported for fidelity with the original.
     */
    public static double[][] twkfreq1(double[] caRe, double[] caIm, double fsample, double[] a) {
        int npts = caRe.length;
        double twopi = 6.283185307;
        double wr = 1.0;
        double wi = 0.0;
        double x0 = 0.5 * (npts + 1);
        double s = 2.0 / npts;
        double[] cbRe = new double[npts];
        double[] cbIm = new double[npts];
        for (int i = 1; i <= npts; i++) {
            double x = s * (i - x0);
            double p2 = 1.5 * x * x - 0.5;
            double p3 = 2.5 * x * x * x - 1.5 * x;
            double p4 = 4.375 * x * x * x * x - 3.75 * x * x + 0.375;
            double dphi = (a[0] + x * a[1] + p2 * a[2] + p3 * a[3] + p4 * a[4]) * (twopi / fsample);
            double wstepR = Math.cos(dphi);
            double wstepI = Math.sin(dphi);
            double newWr = wr * wstepR - wi * wstepI;
            double newWi = wr * wstepI + wi * wstepR;
            wr = newWr;
            wi = newWi;
            int idx = i - 1;
            cbRe[idx] = wr * caRe[idx] - wi * caIm[idx];
            cbIm[idx] = wr * caIm[idx] + wi * caRe[idx];
        }
        return new double[][] {cbRe, cbIm};
    }
}
