package com.wsjtz.fst4;

import com.wsjtz.fft.Fft;

/**
 * Finds FST4 candidate frequencies, ported from {@code
 * get_candidates_fst4.f90}: a low-resolution power spectrum, a 4-tone
 * cross-correlation against it, baseline-normalized ({@link
 * Fst4Baseline}), then the CLEAN-algorithm iterative peak-removal
 * candidate list (up to 200 candidates). {@code hmod} (modulation index)
 * is always 1 in this project's scope. Public: this search is
 * {@code iwspr}-independent, so {@code com.wsjtz.fst4w} (FST4W) reuses
 * it unmodified.
 */
public final class Fst4CandidateSearch {
    private Fst4CandidateSearch() {}

    private static final double[] XDB = {0.25, 0.50, 0.75, 1.0, 0.75, 0.50, 0.25}; // index -3..3, offset +3
    private static final int HMOD = 1;

    public static final class Candidate {
        public final double freqHz;
        public final double snrRough;
        public final double baseline;

        Candidate(double freqHz, double snrRough, double baseline) {
            this.freqHz = freqHz;
            this.snrRough = snrRough;
            this.baseline = baseline;
        }
    }

    /**
     * @param bigFftRe real part of the full real-to-complex FFT of the raw buffer (bins 0..nfft1/2)
     * @param bigFftIm imag part, same layout
     * @param nfft1 the FFT length (not bigFftRe.length, which is nfft1/2+1)
     * @param nsps samples per symbol at 12000 Sa/s
     * @param fs sample rate (12000.0)
     * @param fa low frequency search bound (Hz)
     * @param fb high frequency search bound (Hz)
     * @param nfa low frequency noise-baseline bound (Hz)
     * @param nfb high frequency noise-baseline bound (Hz)
     * @param minsync candidate acceptance threshold
     */
    public static java.util.List<Candidate> findCandidates(
            double[] bigFftRe,
            double[] bigFftIm,
            int nfft1,
            int nsps,
            double fs,
            double fa,
            double fb,
            double nfa,
            double nfb,
            double minsync) {
        double df1 = fs / nfft1;
        double baud = fs / nsps;
        double df2 = baud / 2.0;
        int nd = (int) (df2 / df1);
        int ndh = nd / 2;
        int ia = (int) Math.round(Math.max(100.0, fa) / df2);
        int ib = (int) Math.round(Math.min(4800.0, fb) / df2);
        int ina = (int) Math.round(Math.max(100.0, nfa) / df2);
        int inb = (int) Math.round(Math.min(4800.0, nfb) / df2);
        if (ia < ina) {
            ia = ina;
        }
        if (ib > inb) {
            ib = inb;
        }

        int nnw = (int) Math.round(48000.0 * nsps * 2.0 / fs);
        double[] s = new double[nnw];
        for (int i = ina; i <= inb; i++) {
            int j0 = (int) Math.round(i * df2 / df1);
            double sum = 0;
            for (int j = j0 - ndh; j <= j0 + ndh; j++) {
                sum += bigFftRe[j] * bigFftRe[j] + bigFftIm[j] * bigFftIm[j];
            }
            s[i] = sum;
        }

        ina = Math.max(ina, 1 + 3 * HMOD);
        inb = Math.min(inb, nnw - 3 * HMOD);

        double[] s2 = new double[nnw];
        for (int i = ina; i <= inb; i++) {
            s2[i] = s[i - HMOD * 3] + s[i - HMOD] + s[i + HMOD] + s[i + HMOD * 3];
        }

        int npctile = 30;
        double[] sbase = Fst4Baseline.compute(s2, nnw, ina + HMOD * 3, inb - HMOD * 3, npctile);
        for (int i = ina; i <= inb; i++) {
            if (sbase[i] <= 0.0) {
                return java.util.List.of();
            }
        }
        for (int i = ina; i <= inb; i++) {
            s2[i] /= sbase[i];
        }

        java.util.List<Candidate> candidates = new java.util.ArrayList<>();
        if (ia < 3) {
            ia = 3;
        }
        if (ib > nnw - 2) {
            ib = nnw - 2;
        }

        while (candidates.size() < 200) {
            int iploc = -1;
            double best = -1;
            for (int i = ia; i <= ib; i++) {
                if (s2[i] > best) {
                    best = s2[i];
                    iploc = i;
                }
            }
            double pval = s2[iploc];
            if (pval < minsync) {
                break;
            }
            for (int i = -3; i <= 3; i++) {
                int k = iploc + 2 * HMOD * i;
                if (k >= ia && k <= ib) {
                    s2[k] = Math.max(0, s2[k] - 0.9 * pval * XDB[i + 3]);
                }
            }
            candidates.add(new Candidate(df2 * iploc, pval, sbase[iploc]));
        }
        return candidates;
    }

    /** Real-to-complex FFT of the raw waveform, with no noise blanking in this phase's scope
     * (matching the original's {@code blanker} degenerating to a plain copy at {@code npct=0}). */
    public static double[][] bigFft(short[] iwave, int nfft1) {
        double[] x = new double[nfft1];
        for (int i = 0; i < nfft1; i++) {
            x[i] = iwave[i];
        }
        return Fft.realForward(x);
    }
}
