package com.wsjtz.ft2;

import com.wsjtz.fft.Fft;

/**
 * Finds FT2's single candidate frequency, ported from {@code
 * getcandidates2a.f90}: an averaged, zero-padded symbol power spectrum
 * (stepping by {@link Ft2Params#NSTEP}), 3-point smoothed, normalized by
 * its own 30th-percentile value (a sort + rank lookup, not a full
 * candidate-ranking routine), then the single highest local-maximum peak
 * above a fixed threshold within [fa,fb].
 */
final class Ft2CandidateSearch {
    private Ft2CandidateSearch() {}

    /** @return the candidate frequency (Hz), or -1 if none clears the threshold */
    static double findCandidate(short[] iwave, double fa, double fb) {
        int nfft1 = Ft2Params.NFFT1;
        int nh1 = Ft2Params.NH1;
        int nsps = Ft2Params.NSPS;
        int nstep = Ft2Params.NSTEP;
        int nhsym = Ft2Params.NHSYM;
        double fac = 1.0 / 300.0;
        double df = 12000.0 / nfft1;

        double[] savg = new double[nh1 + 1]; // 1-indexed, like the original

        for (int j = 1; j <= nhsym; j++) {
            int ia = (j - 1) * nstep; // 0-indexed start
            double[] x = new double[nfft1];
            for (int i = 0; i < nsps; i++) {
                x[i] = fac * iwave[ia + i];
            }
            double[][] spectrum = Fft.realForward(x);
            double[] re = spectrum[0];
            double[] im = spectrum[1];
            for (int i = 1; i <= nh1; i++) {
                savg[i] += re[i] * re[i] + im[i] * im[i];
            }
        }

        double[] savsm = new double[nh1 + 1];
        for (int i = 2; i <= nh1 - 1; i++) {
            savsm[i] = (savg[i - 1] + savg[i] + savg[i + 1]) / 3.0;
        }
        savsm[1] = savg[1];
        savsm[nh1] = savg[nh1];

        int nfa = (int) Math.round(fa / df);
        int nfb = (int) Math.round(fb / df);
        int np = nfb - nfa + 1;

        double[] window = new double[np];
        for (int i = 0; i < np; i++) {
            window[i] = savsm[nfa + i];
        }
        double[] sorted = window.clone();
        java.util.Arrays.sort(sorted);
        int rank = (int) Math.round(0.3 * np);
        if (rank < 1) {
            rank = 1;
        }
        if (rank > np) {
            rank = np;
        }
        double xn = sorted[rank - 1];
        if (xn != 0) {
            for (int i = 1; i <= nh1; i++) {
                savsm[i] /= xn;
            }
        }

        int imax = -1;
        double xmax = -99;
        for (int i = 2; i <= nh1 - 1; i++) {
            if (savsm[i] > savsm[i - 1] && savsm[i] > savsm[i + 1] && savsm[i] > xmax) {
                xmax = savsm[i];
                imax = i;
            }
        }

        if (xmax > 1.2) {
            return imax * df;
        }
        return -1;
    }
}
