package com.wsjtz.msk144;

import com.wsjtz.fft.Fft;

/**
 * Port of {@code lib/analytic.f90}, restricted to {@code beq=false} (no
 * adaptive equalization -- see the project README): converts a real
 * passband signal to its analytic (complex baseband-centered) signal via
 * the standard FFT method -- forward FFT, zero the negative frequencies
 * (halving the DC term), inverse FFT -- through a fixed raised-cosine-
 * edged bandpass filter centered on 1500 Hz.
 */
final class Analytic {
    private static final int NFFT = 8192;
    private static final int NH = NFFT / 2;
    private static final double[] H = buildFilter();

    private Analytic() {}

    private static double[] buildFilter() {
        double df = 12000.0 / NFFT;
        double pi = Math.PI;
        double t = 1.0 / 2000.0;
        double beta = 0.1;
        double[] h = new double[NH + 2]; // 1-indexed-style, [1..NH+1]
        for (int i = 1; i <= NH + 1; i++) {
            double ff = (i - 1) * df;
            double f = ff - 1500.0;
            double af = Math.abs(f);
            double hv = 1.0;
            if (af > (1 - beta) / (2 * t) && af <= (1 + beta) / (2 * t)) {
                hv *= 0.5 * (1 + Math.cos((pi * t / beta) * (af - (1 - beta) / (2 * t))));
            } else if (af > (1 + beta) / (2 * t)) {
                hv = 0.0;
            }
            h[i] = hv;
        }
        return h;
    }

    /** @param d    real passband signal, length npts (zero-padded to
     *              {@link #NFFT} internally)
     *  @return {re[], im[]}, length {@link #NFFT} */
    static double[][] compute(double[] d, int npts) {
        double fac = 2.0 / NFFT;
        double[] cRe = new double[NFFT];
        double[] cIm = new double[NFFT];
        for (int i = 0; i < npts; i++) {
            cRe[i] = fac * d[i];
        }

        Fft.forward(cRe, cIm);

        for (int i = 1; i <= NH + 1; i++) {
            cRe[i - 1] *= H[i];
            cIm[i - 1] *= H[i];
        }
        cRe[0] *= 0.5;
        cIm[0] *= 0.5;
        for (int i = NH + 1; i < NFFT; i++) { // c(nh+2:nfft)=0, 0-indexed: [NH+1 .. NFFT-1]
            cRe[i] = 0.0;
            cIm[i] = 0.0;
        }

        Fft.inverse(cRe, cIm);
        return new double[][] {cRe, cIm};
    }
}
