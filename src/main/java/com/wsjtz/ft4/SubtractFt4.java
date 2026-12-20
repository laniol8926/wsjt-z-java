package com.wsjtz.ft4;

import com.wsjtz.fft.Fft;

/**
 * Port of WSJT-Z's {@code lib/ft4/subtractft4.f90}: subtracts a decoded FT4
 * signal from the raw sample buffer (correlate against a synthesized
 * reference waveform, lowpass-filter the complex amplitude via an FFT-based
 * raised-cosine filter, subtract the reconstructed signal back out) so a
 * later candidate-search pass doesn't keep re-finding it. Reuses {@link
 * Ft4Wave} for the reference waveform and {@link
 * com.wsjtz.fft.Fft#forward}/{@link com.wsjtz.fft.Fft#inverse} for the
 * filtering FFTs -- both already verified against real FFTW/{@code four2a}
 * output in phase 3, unchanged here.
 */
final class SubtractFt4 {
    private static final int NMAX = Ft4Params.NMAX; // 72576
    private static final int NSPS = Ft4Params.NSPS; // 576
    private static final int NFFT = NMAX;
    private static final int NFILT = 1400;
    private static final int NFRAME = (Ft4Params.NN + 2) * NSPS; // 60480

    private static final double[] FILTER_RE;
    private static final double[] FILTER_IM;

    static {
        double[] window = new double[NFILT + 1];
        double sum = 0.0;
        for (int j = -NFILT / 2; j <= NFILT / 2; j++) {
            double w = Math.pow(Math.cos(Math.PI * j / NFILT), 2);
            window[j + NFILT / 2] = w;
            sum += w;
        }

        double[] cwRe = new double[NFFT];
        for (int i = 0; i <= NFILT; i++) {
            cwRe[i] = window[i] / sum;
        }
        cwRe = cshiftLeft(cwRe, NFILT / 2 + 1);
        double[] cwIm = new double[NFFT];

        Fft.forward(cwRe, cwIm);
        double fac = 1.0 / NFFT;
        for (int i = 0; i < NFFT; i++) {
            cwRe[i] *= fac;
            cwIm[i] *= fac;
        }
        FILTER_RE = cwRe;
        FILTER_IM = cwIm;
    }

    private SubtractFt4() {}

    /**
     * Subtracts the signal represented by {@code itone}/{@code f0}/{@code
     * dtOffset} from {@code dd} in place.
     *
     * @param dd       the full FT4 sample buffer (length {@link
     *                 Ft4Params#NMAX}), mutated in place
     * @param itone    103 channel tones (0-3) of the decoded message
     * @param f0       the candidate's refined frequency, Hz
     * @param dtOffset the candidate's time offset, seconds ({@code
     *                 ibest/666.67} at the call site)
     */
    static void subtract(double[] dd, int[] itone, double f0, double dtOffset) {
        int nstart = (int) (dtOffset * 12000 + 1 - NSPS); // 1-indexed; truncates like the original's real->int store

        double[][] cref = Ft4Wave.genFt4Wave(itone, NSPS, 12000.0, f0);
        double[] crefRe = cref[0];
        double[] crefIm = cref[1];

        double[] campRe = new double[NFFT];
        double[] campIm = new double[NFFT];
        for (int i = 1; i <= NFRAME; i++) {
            int id = nstart - 1 + i;
            if (id >= 1 && id <= NMAX) {
                double ddVal = dd[id - 1];
                campRe[i - 1] = ddVal * crefRe[i - 1];
                campIm[i - 1] = -ddVal * crefIm[i - 1];
            }
        }

        double[] cfiltRe = campRe;
        double[] cfiltIm = campIm;
        Fft.forward(cfiltRe, cfiltIm);
        for (int i = 0; i < NFFT; i++) {
            double re = cfiltRe[i] * FILTER_RE[i] - cfiltIm[i] * FILTER_IM[i];
            double im = cfiltRe[i] * FILTER_IM[i] + cfiltIm[i] * FILTER_RE[i];
            cfiltRe[i] = re;
            cfiltIm[i] = im;
        }
        Fft.inverse(cfiltRe, cfiltIm);

        for (int i = 1; i <= NFRAME; i++) {
            int j = nstart + i - 1;
            if (j >= 1 && j <= NMAX) {
                double re = cfiltRe[i - 1] * crefRe[i - 1] - cfiltIm[i - 1] * crefIm[i - 1];
                dd[j - 1] -= 2 * re;
            }
        }
    }

    private static double[] cshiftLeft(double[] a, int shift) {
        int n = a.length;
        double[] result = new double[n];
        for (int i = 0; i < n; i++) {
            result[i] = a[(i + shift) % n];
        }
        return result;
    }
}
