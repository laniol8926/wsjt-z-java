package com.wsjtz.ft8.decode;

import com.wsjtz.fft.Fft;

/**
 * Port of WSJT-Z's {@code lib/ft8/ft8_downsample.f90}: downconverts a
 * candidate frequency to baseband and downsamples to 32 samples/symbol
 * (200 Hz effective sample rate).
 *
 * <p>Stateful, matching the original exactly: the expensive full-buffer
 * (192000-point) FFT is cached and reused across calls with different
 * candidate frequencies for the same signal buffer -- callers pass {@code
 * forceRecompute=true} only when {@code dd} itself has changed (the
 * original's {@code newdat} parameter).
 */
public final class Downsample {
    private static final int NMAX = 15 * 12000;
    private static final int NSPS = 1920;
    private static final int NFFT1 = 192000;
    private static final int NFFT2 = 3200;

    private final double[] taper = new double[101];
    private double[] cxRe;
    private double[] cxIm;
    private boolean computed = false;

    public Downsample() {
        for (int i = 0; i <= 100; i++) {
            taper[i] = 0.5 * (1.0 + Math.cos(i * Math.PI / 100));
        }
    }

    /**
     * @param dd             the full 15s real sample buffer, length {@link #NMAX}
     * @param forceRecompute true to (re)compute the cached full-buffer FFT;
     *                       pass false to reuse it for a different f0 against
     *                       the same dd
     * @param f0             candidate frequency, Hz
     * @return {re[], im[]} of length {@link #NFFT2} (32 samples/symbol baseband)
     */
    public double[][] downsample(double[] dd, boolean forceRecompute, double f0) {
        if (forceRecompute || !computed) {
            double[] x = new double[NFFT1];
            System.arraycopy(dd, 0, x, 0, NMAX);
            double[][] spec = Fft.realForward(x);
            cxRe = spec[0];
            cxIm = spec[1];
            computed = true;
        }

        double df = 12000.0 / NFFT1;
        double baud = 12000.0 / NSPS;
        int i0 = (int) Math.round(f0 / df);
        double ft = f0 + 8.5 * baud;
        int it = Math.min((int) Math.round(ft / df), NFFT1 / 2);
        double fb = f0 - 1.5 * baud;
        int ib = Math.max(1, (int) Math.round(fb / df));

        double[] c1Re = new double[NFFT2];
        double[] c1Im = new double[NFFT2];
        int k = 0;
        for (int i = ib; i <= it && k < NFFT2; i++) {
            c1Re[k] = cxRe[i];
            c1Im[k] = cxIm[i];
            k++;
        }

        for (int i = 0; i <= 100 && i < k; i++) {
            double t = taper[100 - i];
            c1Re[i] *= t;
            c1Im[i] *= t;
        }
        int startTail = k - 1 - 100;
        for (int i = 0; i <= 100; i++) {
            int idx = startTail + i;
            if (idx >= 0 && idx < k) {
                c1Re[idx] *= taper[i];
                c1Im[idx] *= taper[i];
            }
        }

        int shift = i0 - ib;
        double[] shiftedRe = cshift(c1Re, shift);
        double[] shiftedIm = cshift(c1Im, shift);

        Fft.inverse(shiftedRe, shiftedIm);
        double fac = 1.0 / Math.sqrt((double) NFFT1 * NFFT2);
        for (int i = 0; i < NFFT2; i++) {
            shiftedRe[i] *= fac;
            shiftedIm[i] *= fac;
        }
        return new double[][] {shiftedRe, shiftedIm};
    }

    /** Fortran's {@code cshift}: a circular left shift by {@code shift} positions. */
    private static double[] cshift(double[] a, int shift) {
        int n = a.length;
        double[] result = new double[n];
        for (int i = 0; i < n; i++) {
            int src = ((i + shift) % n + n) % n;
            result[i] = a[src];
        }
        return result;
    }
}
