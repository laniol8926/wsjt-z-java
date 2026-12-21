package com.wsjtz.jt65;

import com.wsjtz.fft.Fft;
import com.wsjtz.ft8.decode.SpectrumBaseline;

/**
 * Port of {@code lib/symspec65.f90} + {@code lib/flat65.f90}: computes
 * JT65 symbol spectra at quarter-symbol steps (an 8192-point real FFT
 * every ~1114.56 samples), then flattens the 2D spectrum by dividing out
 * a smoothed, percentile-based reference spectrum -- the JT65 analog of
 * FT8/FT4's baseline normalization, but applied to the whole 2D
 * (frequency, time) spectrum rather than a single 1D noise floor.
 */
final class SymbolSpectra65 {
    private static final int NFFT = Jt65Params.NFFT;
    private static final int NSZ = Jt65Params.NSZ;
    private static final double FAC1 = 1.0e-3;

    private SymbolSpectra65() {}

    static final class Result {
        final double[][] ss; // [quarter-symbol step][freq bin 1..NSZ], 1-indexed-style
        final double[] savg; // [freq bin 1..NSZ], 1-indexed-style
        final double[] ref; // [freq bin 1..NSZ], 1-indexed-style; shared with Downsample65's whitening
        final int nqsym;

        Result(double[][] ss, double[] savg, double[] ref, int nqsym) {
            this.ss = ss;
            this.savg = savg;
            this.ref = ref;
            this.nqsym = nqsym;
        }
    }

    static Result compute(double[] dd, int npts) {
        double hstep = 2048.0 * 12000.0 / 11025.0;
        double qstep = hstep / 2.0;
        int nhsym = (int) ((npts - NFFT) / hstep);
        int nqsym = (int) ((npts - NFFT) / qstep);

        double[] window = new double[NFFT];
        for (int i = 0; i < NFFT; i++) {
            window[i] = (i < 4458) ? 1.0 : 0.0;
        }

        double[][] ss = new double[nqsym + 1][NSZ + 1];
        double[] savg = new double[NSZ + 1];

        for (int j = 1; j <= nqsym; j++) {
            int i0 = (int) ((j - 1) * qstep);
            double[] x = new double[NFFT];
            for (int i = 0; i < NFFT; i++) {
                double sample = (i0 + i < dd.length) ? dd[i0 + i] : 0.0;
                x[i] = FAC1 * window[i] * sample;
            }
            double[][] spec = Fft.realForward(x);
            for (int i = 1; i <= NSZ; i++) {
                double re = spec[0][i];
                double im = spec[1][i];
                double s = re * re + im * im;
                ss[j][i] = s;
                savg[i] += s;
            }
        }
        for (int i = 1; i <= NSZ; i++) {
            savg[i] /= nhsym;
        }

        double[] ref = flat65(ss, nqsym);
        for (int i = 1; i <= NSZ; i++) {
            savg[i] /= ref[i];
        }
        for (int j = 1; j <= nqsym; j++) {
            for (int i = 1; i <= NSZ; i++) {
                ss[j][i] /= ref[i];
            }
        }

        return new Result(ss, savg, ref, nqsym);
    }

    /** Port of {@code lib/flat65.f90}: percentile-based smoothed reference
     * spectrum, used to flatten the 2D symbol spectrum. */
    private static double[] flat65(double[][] ss, int nhsym) {
        int npct = 28;
        double[] stmp = new double[NSZ + 1];
        for (int i = 1; i <= NSZ; i++) {
            double[] column = new double[nhsym];
            for (int j = 1; j <= nhsym; j++) {
                column[j - 1] = ss[j][i];
            }
            stmp[i] = SpectrumBaseline.percentile(column, npct);
        }

        int nsmo = 33;
        int ia = nsmo / 2 + 1;
        int ib = NSZ - nsmo / 2 - 1;
        double[] ref = new double[NSZ + 1];
        for (int i = ia; i <= ib; i++) {
            double[] window = new double[nsmo];
            for (int k = 0; k < nsmo; k++) {
                window[k] = stmp[i - nsmo / 2 + k];
            }
            ref[i] = SpectrumBaseline.percentile(window, npct);
        }
        for (int i = 1; i < ia; i++) {
            ref[i] = ref[ia];
        }
        for (int i = ib + 1; i <= NSZ; i++) {
            ref[i] = ref[ib];
        }
        for (int i = 1; i <= NSZ; i++) {
            ref[i] *= 4.0;
        }
        return ref;
    }
}
