package com.wsjtz.fst4w;

import com.wsjtz.ft8.ldpc.PlaTanh;
import com.wsjtz.fst4.Crc24;

/**
 * BP-only decoder for FST4W's (240,74) LDPC code, ported from the
 * inline belief-propagation loop in {@code decode240_74.f90} --
 * structurally identical to {@code com.wsjtz.fst4.Ldpc240_101Decoder}
 * (reusing {@link PlaTanh} and {@link Crc24#compute} directly, {@code
 * len=74} instead of {@code 101}), just {@code M=166} and max
 * check-node degree 5 (not 6). The original is a hybrid BP+OSD decoder,
 * but BP runs first and returns immediately on a valid CRC-24 codeword;
 * OSD ({@code osd240_74.f90}/{@code fastosd240_74.f90}) is only reached
 * if all 30 BP iterations fail -- excluded the same way phase 10
 * excluded {@code osd240_101}, matching this project's documented FT8
 * {@code maxosd<0} precedent.
 */
final class Ldpc240_74Decoder {
    private Ldpc240_74Decoder() {}

    private static final int N = Ldpc240_74Tables.N; // 240
    private static final int M = Ldpc240_74Tables.M; // 166
    private static final int NCW = Ldpc240_74Tables.NCW; // 3
    private static final int MAXCDEG = Ldpc240_74Tables.MAXCDEG; // 5
    private static final int MAX_ITERATIONS = 30;

    static final class Result {
        final boolean success;
        final int[] message74; // valid iff success (includes the 24-bit CRC)
        final int[] codeword; // 240 bits, valid iff success
        final int nHardError;

        private Result(boolean success, int[] message74, int[] codeword, int nHardError) {
            this.success = success;
            this.message74 = message74;
            this.codeword = codeword;
            this.nHardError = nHardError;
        }

        static Result failure() {
            return new Result(false, null, null, -1);
        }
    }

    /** @param llr 240 log-likelihood-ratio soft bits (positive favors 1)
     *  @param apmask 240 a-priori mask entries (always 0 in this project's no-AP scope) */
    static Result decode(double[] llr, int[] apmask) {
        double[][] toc = new double[M][MAXCDEG];
        double[][] tov = new double[N][NCW];
        double[][] tanhtoc = new double[M][MAXCDEG];
        double[] zn = new double[N];
        int[] cw = new int[N];

        for (int j = 0; j < M; j++) {
            int nrw = Ldpc240_74Tables.NRW[j];
            for (int i = 0; i < nrw; i++) {
                int bit = Ldpc240_74Tables.NM[j][i] - 1;
                toc[j][i] = llr[bit];
            }
        }

        int ncnt = 0;
        int nclast = 0;

        for (int iter = 0; iter <= MAX_ITERATIONS; iter++) {
            for (int i = 0; i < N; i++) {
                if (apmask[i] != 1) {
                    double sum = 0;
                    for (int k = 0; k < NCW; k++) {
                        sum += tov[i][k];
                    }
                    zn[i] = llr[i] + sum;
                } else {
                    zn[i] = llr[i];
                }
            }

            for (int i = 0; i < N; i++) {
                cw[i] = zn[i] > 0.0 ? 1 : 0;
            }

            int ncheck = 0;
            for (int i = 0; i < M; i++) {
                int nrw = Ldpc240_74Tables.NRW[i];
                int synd = 0;
                for (int k = 0; k < nrw; k++) {
                    int bit = Ldpc240_74Tables.NM[i][k] - 1;
                    synd += cw[bit];
                }
                if ((synd & 1) != 0) {
                    ncheck++;
                }
            }

            if (ncheck == 0) {
                int[] message74 = new int[74];
                System.arraycopy(cw, 0, message74, 0, 74);
                if (Crc24.compute(message74, 74) == 0) {
                    int nHardError = 0;
                    for (int i = 0; i < N; i++) {
                        int hdec = llr[i] >= 0 ? 1 : 0;
                        if (hdec != cw[i]) {
                            nHardError++;
                        }
                    }
                    return new Result(true, message74, cw.clone(), nHardError);
                }
            }

            if (iter > 0) {
                int nd = ncheck - nclast;
                ncnt = nd < 0 ? 0 : ncnt + 1;
                if (ncnt >= 5 && iter >= 10 && ncheck > 15) {
                    return Result.failure();
                }
            }
            nclast = ncheck;

            for (int j = 0; j < M; j++) {
                int nrw = Ldpc240_74Tables.NRW[j];
                for (int i = 0; i < nrw; i++) {
                    int bit = Ldpc240_74Tables.NM[j][i] - 1;
                    double value = zn[bit];
                    for (int kk = 0; kk < NCW; kk++) {
                        if (Ldpc240_74Tables.MN[bit][kk] - 1 == j) {
                            value -= tov[bit][kk];
                        }
                    }
                    toc[j][i] = value;
                }
            }

            for (int i = 0; i < M; i++) {
                int nrw = Ldpc240_74Tables.NRW[i];
                for (int k = 0; k < nrw; k++) {
                    tanhtoc[i][k] = Math.tanh(-toc[i][k] / 2.0);
                }
            }

            for (int j = 0; j < N; j++) {
                for (int i = 0; i < NCW; i++) {
                    int ichk = Ldpc240_74Tables.MN[j][i] - 1;
                    int nrw = Ldpc240_74Tables.NRW[ichk];
                    double tmn = 1.0;
                    for (int k = 0; k < nrw; k++) {
                        int bit = Ldpc240_74Tables.NM[ichk][k] - 1;
                        if (bit != j) {
                            tmn *= tanhtoc[ichk][k];
                        }
                    }
                    double y = PlaTanh.compute(-tmn);
                    tov[j][i] = 2 * y;
                }
            }
        }

        return Result.failure();
    }
}
