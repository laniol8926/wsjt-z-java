package com.wsjtz.ft4;

import com.wsjtz.fft.Fft;

/**
 * Port of WSJT-Z's {@code lib/ft4/ft4_downsample.f90}: downconverts a
 * candidate frequency to baseband and downsamples. Structured differently
 * from FT8's {@code ft8_downsample} -- direct frequency-bin extraction with
 * wraparound handling for negative offsets, and a raised-cosine flat-top
 * window instead of a simple edge taper -- but uses the same {@link Fft}
 * primitive and the same full-buffer-FFT caching idea as phase 3's {@code
 * Downsample}.
 */
final class Downsample4 {
    private static final int NFFT2 = Ft4Params.NMAX / Ft4Params.NDOWN;

    private final double[] window;
    private double[] cxRe;
    private double[] cxIm;
    private boolean computed = false;

    Downsample4() {
        double df = 12000.0 / Ft4Params.NMAX;
        double baud = 12000.0 / Ft4Params.NSPS;
        double bwTransition = 0.5 * baud;
        double bwFlat = 4 * baud;
        int iwt = (int) (bwTransition / df);
        int iwf = (int) (bwFlat / df);

        double[] w = new double[NFFT2];
        for (int i = 0; i < iwt; i++) {
            w[i] = 0.5 * (1 + Math.cos(Math.PI * (iwt - 1 - i) / iwt));
        }
        for (int i = iwt; i < iwt + iwf; i++) {
            w[i] = 1.0;
        }
        for (int i = 0; i < iwt; i++) {
            w[iwt + iwf + i] = 0.5 * (1 + Math.cos(Math.PI * i / iwt));
        }
        int iws = (int) (baud / df);
        window = cshift(w, iws);
    }

    /**
     * @param dd       the full FT4 sample buffer, length {@link Ft4Params#NMAX}
     * @param newData  true to (re)compute the cached full-buffer FFT
     * @param f0       candidate frequency, Hz
     * @return {re[], im[]} of length NFFT2 (== NMAX/NDOWN)
     */
    double[][] downsample(double[] dd, boolean newData, double f0) {
        if (newData || !computed) {
            double[] x = new double[Ft4Params.NMAX];
            System.arraycopy(dd, 0, x, 0, Ft4Params.NMAX);
            double[][] spec = Fft.realForward(x);
            cxRe = spec[0];
            cxIm = spec[1];
            computed = true;
        }

        double df = 12000.0 / Ft4Params.NMAX;
        int i0 = (int) Math.round(f0 / df);

        double[] c1Re = new double[NFFT2];
        double[] c1Im = new double[NFFT2];
        if (i0 >= 0 && i0 <= Ft4Params.NMAX / 2) {
            c1Re[0] = cxRe[i0];
            c1Im[0] = cxIm[i0];
        }
        for (int i = 1; i <= NFFT2 / 2; i++) {
            if (i0 + i >= 0 && i0 + i <= Ft4Params.NMAX / 2) {
                c1Re[i] = cxRe[i0 + i];
                c1Im[i] = cxIm[i0 + i];
            }
            if (i0 - i >= 0 && i0 - i <= Ft4Params.NMAX / 2) {
                c1Re[NFFT2 - i] = cxRe[i0 - i];
                c1Im[NFFT2 - i] = cxIm[i0 - i];
            }
        }
        for (int i = 0; i < NFFT2; i++) {
            c1Re[i] = c1Re[i] * window[i] / NFFT2;
            c1Im[i] = c1Im[i] * window[i] / NFFT2;
        }

        Fft.inverse(c1Re, c1Im);
        return new double[][] {c1Re, c1Im};
    }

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
