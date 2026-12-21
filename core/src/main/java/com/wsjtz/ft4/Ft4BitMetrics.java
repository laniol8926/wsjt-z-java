package com.wsjtz.ft4;

import com.wsjtz.fft.Fft;

/**
 * Port of WSJT-Z's {@code lib/ft4/get_ft4_bitmetrics.f90}: per-symbol
 * 32-point FFT demodulation, a hard-decision Costas sync-quality check, and
 * Gray-coded multi-symbol soft-bit metric extraction (coherent sequences of
 * 1, 2, and 4 symbols -- all powers of two, since FT4 is 4-tone/2-bit-per-
 * symbol, unlike FT8's 1/2/3 split). Uses the same "one(subset, bit)"
 * mask-table technique as FT8's {@code CandidateDecoder}.
 */
final class Ft4BitMetrics {
    private static final int NSS = Ft4Params.NSPS / Ft4Params.NDOWN; // 32
    private static final int NN = Ft4Params.NN; // 103
    private static final int[] ICOS4A = {0, 1, 3, 2};
    private static final int[] ICOS4B = {1, 0, 2, 3};
    private static final int[] ICOS4C = {2, 3, 1, 0};
    private static final int[] ICOS4D = {3, 2, 0, 1};
    private static final int[] GRAYMAP = {0, 1, 3, 2};

    private static final boolean[][] ONE = buildOneTable();

    private Ft4BitMetrics() {}

    static final class Result {
        final boolean badSync;
        final double[][] bitmetrics; // [nseq 1..3][pos 1..2*NN], index 0 unused in both dims

        Result(boolean badSync, double[][] bitmetrics) {
            this.badSync = badSync;
            this.bitmetrics = bitmetrics;
        }
    }

    static Result compute(double[] cdRe, double[] cdIm) {
        double[][] csRe = new double[4][NN + 1];
        double[][] csIm = new double[4][NN + 1];
        double[][] s4 = new double[4][NN + 1];

        for (int k = 1; k <= NN; k++) {
            int i1 = (k - 1) * NSS;
            double[] symRe = new double[NSS];
            double[] symIm = new double[NSS];
            System.arraycopy(cdRe, i1, symRe, 0, NSS);
            System.arraycopy(cdIm, i1, symIm, 0, NSS);
            Fft.forward(symRe, symIm);
            for (int tone = 0; tone < 4; tone++) {
                csRe[tone][k] = symRe[tone];
                csIm[tone][k] = symIm[tone];
                s4[tone][k] = Math.hypot(symRe[tone], symIm[tone]);
            }
        }

        int is1 = 0;
        int is2 = 0;
        int is3 = 0;
        int is4 = 0;
        for (int k = 1; k <= 4; k++) {
            if (ICOS4A[k - 1] == argmaxTone(s4, k)) {
                is1++;
            }
            if (ICOS4B[k - 1] == argmaxTone(s4, k + 33)) {
                is2++;
            }
            if (ICOS4C[k - 1] == argmaxTone(s4, k + 66)) {
                is3++;
            }
            if (ICOS4D[k - 1] == argmaxTone(s4, k + 99)) {
                is4++;
            }
        }
        int nsync = is1 + is2 + is3 + is4;
        if (nsync < 8) {
            return new Result(true, null);
        }

        double[][] bitmetrics = new double[4][2 * NN + 1]; // [nseq][pos]
        for (int nseq = 1; nseq <= 3; nseq++) {
            int nsym = (nseq == 1) ? 1 : (nseq == 2) ? 2 : 4;
            int nt = 1 << (2 * nsym);
            for (int ks = 1; ks <= NN - nsym + 1; ks += nsym) {
                double[] s2 = new double[nt];
                for (int i = 0; i < nt; i++) {
                    int i1 = i / 64;
                    int i2 = (i >> 4) & 3;
                    int i3 = (i >> 2) & 3;
                    int i4 = i & 3;
                    if (nsym == 1) {
                        s2[i] = Math.hypot(csRe[GRAYMAP[i4]][ks], csIm[GRAYMAP[i4]][ks]);
                    } else if (nsym == 2) {
                        double re = csRe[GRAYMAP[i3]][ks] + csRe[GRAYMAP[i4]][ks + 1];
                        double im = csIm[GRAYMAP[i3]][ks] + csIm[GRAYMAP[i4]][ks + 1];
                        s2[i] = Math.hypot(re, im);
                    } else {
                        double re = csRe[GRAYMAP[i1]][ks] + csRe[GRAYMAP[i2]][ks + 1]
                                + csRe[GRAYMAP[i3]][ks + 2] + csRe[GRAYMAP[i4]][ks + 3];
                        double im = csIm[GRAYMAP[i1]][ks] + csIm[GRAYMAP[i2]][ks + 1]
                                + csIm[GRAYMAP[i3]][ks + 2] + csIm[GRAYMAP[i4]][ks + 3];
                        s2[i] = Math.hypot(re, im);
                    }
                }
                int ipt = 1 + (ks - 1) * 2;
                int ibmax = (nsym == 1) ? 1 : (nsym == 2) ? 3 : 7;
                for (int ib = 0; ib <= ibmax; ib++) {
                    if (ipt + ib > 2 * NN) {
                        continue;
                    }
                    int bitIndex = ibmax - ib;
                    double maxOne = Double.NEGATIVE_INFINITY;
                    double maxZero = Double.NEGATIVE_INFINITY;
                    for (int i = 0; i < nt; i++) {
                        if (ONE[i][bitIndex]) {
                            maxOne = Math.max(maxOne, s2[i]);
                        } else {
                            maxZero = Math.max(maxZero, s2[i]);
                        }
                    }
                    bitmetrics[nseq][ipt + ib] = maxOne - maxZero;
                }
            }
        }

        bitmetrics[2][205] = bitmetrics[1][205];
        bitmetrics[2][206] = bitmetrics[1][206];
        bitmetrics[3][201] = bitmetrics[2][201];
        bitmetrics[3][202] = bitmetrics[2][202];
        bitmetrics[3][203] = bitmetrics[2][203];
        bitmetrics[3][204] = bitmetrics[2][204];
        bitmetrics[3][205] = bitmetrics[1][205];
        bitmetrics[3][206] = bitmetrics[1][206];

        normalize(bitmetrics[1]);
        normalize(bitmetrics[2]);
        normalize(bitmetrics[3]);

        return new Result(false, bitmetrics);
    }

    private static int argmaxTone(double[][] s4, int symbol) {
        int best = 0;
        double bestVal = s4[0][symbol];
        for (int tone = 1; tone < 4; tone++) {
            if (s4[tone][symbol] > bestVal) {
                bestVal = s4[tone][symbol];
                best = tone;
            }
        }
        return best;
    }

    private static void normalize(double[] bmet) {
        int n = 2 * NN;
        double sum = 0;
        double sumSq = 0;
        for (int i = 1; i <= n; i++) {
            sum += bmet[i];
            sumSq += bmet[i] * bmet[i];
        }
        double mean = sum / n;
        double meanSq = sumSq / n;
        double var = meanSq - mean * mean;
        double sigma = (var > 0.0) ? Math.sqrt(var) : Math.sqrt(meanSq);
        for (int i = 1; i <= n; i++) {
            bmet[i] /= sigma;
        }
    }

    private static boolean[][] buildOneTable() {
        boolean[][] one = new boolean[256][8];
        for (int i = 0; i < 256; i++) {
            for (int j = 0; j <= 7; j++) {
                one[i][j] = (i & (1 << j)) != 0;
            }
        }
        return one;
    }
}
