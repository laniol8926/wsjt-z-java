package com.wsjtz.ft4;

import com.wsjtz.fft.Fft;
import com.wsjtz.ft8.decode.SpectrumBaseline;

/**
 * Port of WSJT-Z's {@code lib/ft4/getcandidates4.f90}: FT4's candidate
 * search. Unlike FT8's {@code sync8} (a Costas-correlation 2D surface
 * search), this is a simple local-maxima peak-picker over a smoothed,
 * baseline-normalized averaged spectrum.
 */
final class CandidateSearch4 {
    private static final double DF = 12000.0 / Ft4Params.NFFT1;

    private CandidateSearch4() {}

    static final class Candidate {
        final double freqHz;
        final double peak;

        Candidate(double freqHz, double peak) {
            this.freqHz = freqHz;
            this.peak = peak;
        }
    }

    static final class Result {
        final Candidate[] candidates;
        final double[] sbase; // 1-indexed-style, length NH1+1

        Result(Candidate[] candidates, double[] sbase) {
            this.candidates = candidates;
            this.sbase = sbase;
        }
    }

    static Result search(double[] dd, double fa, double fb, double syncMin, double nfqso, int maxCand) {
        double[] window = SpectrumBaseline.nuttallWindow(Ft4Params.NFFT1);
        double fac = 1.0 / 300.0;

        double[] savg = new double[Ft4Params.NH1 + 1];
        for (int j = 1; j <= Ft4Params.NHSYM; j++) {
            int ia0 = (j - 1) * Ft4Params.NSTEP + 1;
            int ib0 = ia0 + Ft4Params.NFFT1 - 1;
            if (ib0 > Ft4Params.NMAX) {
                break;
            }
            double[] x = new double[Ft4Params.NFFT1];
            for (int i = 0; i < Ft4Params.NFFT1; i++) {
                x[i] = fac * dd[ia0 - 1 + i] * window[i];
            }
            double[][] spec = Fft.realForward(x);
            for (int i = 1; i <= Ft4Params.NH1; i++) {
                double re = spec[0][i];
                double im = spec[1][i];
                savg[i] += re * re + im * im;
            }
        }
        for (int i = 1; i <= Ft4Params.NH1; i++) {
            savg[i] /= Ft4Params.NHSYM;
        }

        double[] savsm = new double[Ft4Params.NH1 + 1];
        for (int i = 8; i <= Ft4Params.NH1 - 7; i++) {
            double sum = 0;
            for (int k = i - 7; k <= i + 7; k++) {
                sum += savg[k];
            }
            savsm[i] = sum / 15.0;
        }

        int nfa = (int) (fa / DF);
        if (nfa < Math.round(200.0 / DF)) {
            nfa = (int) Math.round(200.0 / DF);
        }
        int nfb = (int) (fb / DF);
        if (nfb > Math.round(4910.0 / DF)) {
            nfb = (int) Math.round(4910.0 / DF);
        }

        double[] sbase = Ft4Baseline.compute(savg, nfa, nfb);
        for (int i = nfa; i <= nfb; i++) {
            if (sbase[i] <= 0) {
                return new Result(new Candidate[0], sbase);
            }
        }
        for (int i = nfa; i <= nfb; i++) {
            savsm[i] /= sbase[i];
        }

        double fOffset = -1.5 * 12000.0 / Ft4Params.NSPS;
        java.util.List<Candidate> candidatesInOrder = new java.util.ArrayList<>();
        for (int i = nfa + 1; i <= nfb - 1; i++) {
            if (savsm[i] >= savsm[i - 1] && savsm[i] >= savsm[i + 1] && savsm[i] >= syncMin) {
                double den = savsm[i - 1] - 2 * savsm[i] + savsm[i + 1];
                double del = 0;
                if (den != 0.0) {
                    del = 0.5 * (savsm[i - 1] - savsm[i + 1]) / den;
                }
                double fpeak = (i + del) * DF + fOffset;
                if (fpeak < 200.0 || fpeak > 4910.0) {
                    continue;
                }
                double speak = savsm[i] - 0.25 * (savsm[i - 1] - savsm[i + 1]) * del;
                candidatesInOrder.add(new Candidate(fpeak, speak));
                if (candidatesInOrder.size() == maxCand) {
                    break;
                }
            }
        }

        java.util.List<Candidate> near = new java.util.ArrayList<>();
        java.util.List<Candidate> far = new java.util.ArrayList<>();
        for (Candidate c : candidatesInOrder) {
            if (Math.abs(c.freqHz - nfqso) <= 20.0) {
                near.add(c);
            } else {
                far.add(c);
            }
        }
        near.addAll(far);
        return new Result(near.toArray(new Candidate[0]), sbase);
    }
}
