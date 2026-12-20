package com.wsjtz.wspr;

import com.wsjtz.fft.Fft;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of the candidate-search block in {@code lib/wsprd/wsprd.c}'s
 * {@code main()}: windowed 512-point FFTs stepped by 128 samples over the
 * whole buffer, averaged into a spectrum, smoothed with a 7-point window,
 * noise-floor estimated as the 30th percentile, and local maxima picked
 * as candidates. Structurally close to FT4's {@code CandidateSearch4}, but
 * over the whole ~2-minute buffer rather than per downconverted candidate.
 *
 * <p>Only the default (non {@code -d}/{@code more_candidates}) scan is
 * ported -- see the project README for what's out of scope.
 */
final class CandidateSearchWspr {
    private static final int NFFT = 512;
    private static final int NSPEC = 411; // +/- 150 Hz window: (512/2) - 205 .. + 205
    private static final double MIN_SNR = Math.pow(10.0, -8.0 / 10.0);
    private static final double SNR_SCALING_FACTOR = 26.3; // standard (2-minute) WSPR

    private CandidateSearchWspr() {}

    static final class Candidate {
        float freq;
        float snr;

        Candidate(float freq, float snr) {
            this.freq = freq;
            this.snr = snr;
        }
    }

    /** @param ps the per-frame power spectrum, [frequency bin 0..511][frame],
     *      reused by {@link WsprCandidateDecoder}'s coarse search so it
     *      isn't recomputed per candidate (same role as the original's
     *      {@code ps[][]} array, computed once per pass in {@code main()}) */
    static final class Result {
        final List<Candidate> candidates;
        final double[][] ps;
        final int nffts;

        Result(List<Candidate> candidates, double[][] ps, int nffts) {
            this.candidates = candidates;
            this.ps = ps;
            this.nffts = nffts;
        }
    }

    static Result search(float[] idat, float[] qdat, int npoints, float fmin, float fmax) {
        int nffts = 4 * (npoints / NFFT) - 1;
        double[] w = new double[NFFT];
        for (int i = 0; i < NFFT; i++) {
            w[i] = Math.sin(0.006147931 * i);
        }

        double df = WsprParams.SPECTRUM_DF;
        double[] psavg = new double[NFFT];
        double[][] ps = new double[NFFT][nffts];
        for (int i = 0; i < nffts; i++) {
            double[] re = new double[NFFT];
            double[] im = new double[NFFT];
            for (int j = 0; j < NFFT; j++) {
                int k = i * 128 + j;
                re[j] = idat[k] * w[j];
                im[j] = qdat[k] * w[j];
            }
            Fft.forward(re, im);
            for (int j = 0; j < NFFT; j++) {
                int k = j + 256;
                if (k > 511) {
                    k -= 512;
                }
                double power = re[k] * re[k] + im[k] * im[k];
                ps[j][i] = power;
                psavg[j] += power;
            }
        }

        double[] smspec = new double[NSPEC];
        int[] window = {1, 1, 1, 1, 1, 1, 1};
        for (int i = 0; i < NSPEC; i++) {
            double sum = 0;
            for (int j = -3; j <= 3; j++) {
                int k = 256 - 205 + i + j;
                sum += window[j + 3] * psavg[k];
            }
            smspec[i] = sum;
        }

        double[] sorted = smspec.clone();
        java.util.Arrays.sort(sorted);
        double noiseLevel = sorted[122];

        for (int j = 0; j < NSPEC; j++) {
            smspec[j] = smspec[j] / noiseLevel - 1.0;
            if (smspec[j] < MIN_SNR) {
                smspec[j] = 0.1 * MIN_SNR;
            }
        }

        List<Candidate> candidates = new ArrayList<>();
        for (int j = 1; j < NSPEC - 1; j++) {
            if (smspec[j] > smspec[j - 1] && smspec[j] > smspec[j + 1]) {
                float freq = (float) ((j - 205) * df);
                float snr = (float) (10 * Math.log10(smspec[j]) - SNR_SCALING_FACTOR);
                candidates.add(new Candidate(freq, snr));
            }
        }

        candidates.removeIf(c -> c.freq < fmin || c.freq > fmax);
        candidates.sort((a, b) -> Float.compare(b.snr, a.snr));
        return new Result(candidates, ps, nffts);
    }
}
