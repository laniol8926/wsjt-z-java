package com.wsjtz.jt65;

import com.wsjtz.fft.Fft;
import com.wsjtz.ft8.decode.SpectrumBaseline;

/**
 * Port of {@code lib/filbig.f90} + {@code lib/fil6521.f90}: downconverts
 * and downsamples a candidate frequency from 12000 Sa/s to 1378.125 Sa/s
 * (a big real FFT plus a hand-tuned 8-tap frequency-domain filter built
 * once from {@code halfpulse}, then an inverse FFT sized to give the
 * target rate directly), then a second decimation stage to 344.53125
 * Sa/s (a 21-tap real FIR). The big FFT is cached across candidates the
 * same {@code newdat}-flag way as every downsample routine ported so
 * far; it's additionally whitened against the symbol-spectrum baseline
 * ({@link SymbolSpectra65}'s {@code ref}), the same per-frequency-bin
 * noise-equalization idea as this project's other baseline/SNR work, just
 * applied here directly to the downconversion filter rather than only to
 * a reported SNR value.
 */
final class Downsample65 {
    private static final int NFFT1 = 672000;
    private static final int NFFT2 = 77175;
    private static final int NH2 = 38587;
    private static final double[] HALFPULSE = {
        114.97547150, 36.57879257, -20.93789101, 5.89886379, 1.59355187, -2.49138308, 0.60910773, -0.04248129
    };

    private final double[] rfilt = new double[NFFT2 + 1]; // 1-indexed-style
    private double[] caRe;
    private double[] caIm;
    private boolean computed = false;
    private final double df;

    Downsample65() {
        double[] cfiltRe = new double[NFFT2];
        double[] cfiltIm = new double[NFFT2];
        double fac = 0.00625 / NFFT1;
        cfiltRe[0] = fac * HALFPULSE[0];
        for (int i = 2; i <= 8; i++) {
            cfiltRe[i - 1] = fac * HALFPULSE[i - 1];
            cfiltRe[NFFT2 + 1 - i] = fac * HALFPULSE[i - 1];
        }
        Fft.inverse(cfiltRe, cfiltIm);

        double base = cfiltRe[NH2]; // NH2+1 in 1-indexed Fortran -> index NH2 here
        for (int i = 1; i <= NFFT2; i++) {
            rfilt[i] = cfiltRe[i - 1] - base;
        }
        df = 12000.0 / NFFT1;
    }

    /**
     * @param dd      the full sample buffer (NZMAX, zero-padded beyond npts)
     * @param ref     {@link SymbolSpectra65}'s reference spectrum (1-indexed-style,
     *                length NSZ+1), for whitening
     * @param dfref   {@link Jt65Params#DF} (the reference spectrum's own bin spacing)
     * @param newData true to (re)compute the cached big FFT
     * @param f0      candidate frequency, Hz
     * @return {re[], im[]} at 1378.125 Sa/s, length NFFT2
     */
    static final class FilbigResult {
        final double[] re;
        final double[] im;
        final double sq0;

        FilbigResult(double[] re, double[] im, double sq0) {
            this.re = re;
            this.im = im;
            this.sq0 = sq0;
        }
    }

    FilbigResult filbig(double[] dd, double[] ref, double dfref, boolean newData, double f0) {
        if (newData || !computed) {
            double[] rca = new double[NFFT1];
            int nz = Math.min(dd.length, NFFT1);
            System.arraycopy(dd, 0, rca, 0, nz);
            double[][] ca = Fft.realForward(rca); // length NFFT1/2+1 = 336001
            caRe = ca[0];
            caIm = ca[1];

            int ib = 0;
            for (int j = 1; j <= Jt65Params.NSZ; j++) {
                int ia = ib + 1;
                ib = (int) Math.round(j * dfref / df);
                double fac = Math.sqrt(Math.min(30.0, 1.0 / ref[j]));
                for (int k = ia; k <= ib && k < caRe.length; k++) {
                    caRe[k] = fac * caRe[k];
                    caIm[k] = fac * -caIm[k]; // conjugate
                }
            }
            computed = true;
        }

        int i0 = (int) Math.round(f0 / df) + 1;
        double[] c4aRe = new double[NFFT2];
        double[] c4aIm = new double[NFFT2];
        for (int i = 1; i <= NH2; i++) {
            int j = i0 + i - 1;
            if (j >= 1 && j <= NFFT1 / 2 + 1) {
                c4aRe[i - 1] = rfilt[i] * caRe[j - 1];
                c4aIm[i - 1] = rfilt[i] * caIm[j - 1];
            }
        }
        for (int i = NH2 + 1; i <= NFFT2; i++) {
            int j = i0 + i - 1 - NFFT2;
            if (j >= 1) {
                if (j - 1 < caRe.length) {
                    c4aRe[i - 1] = rfilt[i] * caRe[j - 1];
                    c4aIm[i - 1] = rfilt[i] * caIm[j - 1];
                }
            } else {
                int jj = 2 - j;
                if (jj - 1 < caRe.length) {
                    c4aRe[i - 1] = rfilt[i] * caRe[jj - 1];
                    c4aIm[i - 1] = -rfilt[i] * caIm[jj - 1]; // conjugate
                }
            }
        }

        int nadd = 77; // NFFT2/NZ2 = 77175/1000 (approximately; matches the original's own comment)
        int nz2 = 1000;
        double[] s = new double[nz2];
        int idx = 0;
        for (int j = 0; j < nz2; j++) {
            double sum = 0;
            for (int n = 0; n < nadd; n++) {
                sum += c4aRe[idx] * c4aRe[idx] + c4aIm[idx] * c4aIm[idx];
                idx++;
            }
            s[j] = sum;
        }
        double sq0 = SpectrumBaseline.percentile(s, 30);

        // NB: the original's plan2 uses FFTW sign -1 (its "forward"), not
        // +1, despite the "short reverse transform" comment in filbig.f90
        // -- correct because ca[] was already conjugated during whitening
        // above, so a forward transform here plays the role of the
        // inverse transform the comment describes. Ported as literally
        // coded, not as described.
        Fft.forward(c4aRe, c4aIm);
        return new FilbigResult(c4aRe, c4aIm, sq0);
    }

    /** Port of {@code lib/fil6521.f90}: a 21-tap FIR, downsampling by 4
     * (1378.125 -> 344.53125 Sa/s). */
    static double[][] fil6521(double[] c1Re, double[] c1Im) {
        double[] a = {
            -0.011958606980, -0.013888627387, -0.015601306443, -0.010602249570,
            0.003804023436, 0.028320058273, 0.060903935217, 0.096841904411,
            0.129639871228, 0.152644580853, 0.160917511283, 0.152644580853,
            0.129639871228, 0.096841904411, 0.060903935217, 0.028320058273,
            0.003804023436, -0.010602249570, -0.015601306443, -0.013888627387,
            -0.011958606980
        }; // a(-10..10), 21 taps
        int nh = 10;
        int ndown = 4;
        int n1 = c1Re.length;
        int n2 = (n1 - 21 + ndown) / ndown;
        int k0 = nh - ndown + 1;

        double[] c2Re = new double[n2];
        double[] c2Im = new double[n2];
        for (int i = 1; i <= n2; i++) {
            int k = k0 + ndown * i;
            double sumRe = 0;
            double sumIm = 0;
            for (int j = -nh; j <= nh; j++) {
                int idx = j + k - 1; // 0-indexed into c1
                if (idx >= 0 && idx < n1) {
                    sumRe += c1Re[idx] * a[j + nh];
                    sumIm += c1Im[idx] * a[j + nh];
                }
            }
            c2Re[i - 1] = sumRe;
            c2Im[i - 1] = sumIm;
        }
        return new double[][] {c2Re, c2Im};
    }
}
