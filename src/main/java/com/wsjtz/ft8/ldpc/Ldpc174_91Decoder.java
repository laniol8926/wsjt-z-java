package com.wsjtz.ft8.ldpc;

import com.wsjtz.crc.Crc14;

/**
 * Port of WSJT-Z's {@code lib/ft8/decode174_91.f90} -- a hybrid bp/osd
 * decoder for the (174,91) LDPC code -- restricted to its belief-propagation
 * (bp)-only path ({@code maxosd < 0} in the original, which is also what
 * this port's golden-vector verification harness used against the real
 * compiled Fortran). The ordered-statistics decode (OSD) fallback used for
 * very weak signals is out of scope for this phase and is not ported; a
 * signal too corrupted for bp alone correctly reports a decode failure here,
 * exactly as the original does on its own bp-only path.
 */
public final class Ldpc174_91Decoder {
    private static final int N = Ldpc174_91Tables.N; // 174
    private static final int M = Ldpc174_91Tables.M; // 83
    private static final int NCW = Ldpc174_91Tables.NCW; // 3
    private static final int MAX_ITERATIONS = 30;

    private Ldpc174_91Decoder() {}

    public static final class Result {
        public final boolean success;
        public final int[] message91; // 91 bits (77 message + 14 CRC), valid iff success
        public final int[] codeword; // 174 bits, valid iff success
        public final int nHardError; // -1 if decode failed

        Result(boolean success, int[] message91, int[] codeword, int nHardError) {
            this.success = success;
            this.message91 = message91;
            this.codeword = codeword;
            this.nHardError = nHardError;
        }

        static Result failure() {
            return new Result(false, null, null, -1);
        }
    }

    /**
     * @param llr    174 log-likelihood-ratio soft bits (positive favors 1)
     * @param apmask 174 a-priori mask entries; 1 means llr[i] is a fixed,
     *               known bit (not updated by message passing)
     */
    public static Result decode(double[] llr, int[] apmask) {
        if (llr.length != N || apmask.length != N) {
            throw new IllegalArgumentException("llr and apmask must have length " + N);
        }

        double[][] toc = new double[M][7];
        double[][] tov = new double[N][NCW];
        double[][] tanhtoc = new double[M][7];
        double[] zn = new double[N];
        int[] cw = new int[N];

        for (int j = 0; j < M; j++) {
            int nrw = Ldpc174_91Tables.NRW[j];
            for (int i = 0; i < nrw; i++) {
                int bit = Ldpc174_91Tables.NM[j][i] - 1;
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
                int nrw = Ldpc174_91Tables.NRW[i];
                int synd = 0;
                for (int k = 0; k < nrw; k++) {
                    int bit = Ldpc174_91Tables.NM[i][k] - 1;
                    synd += cw[bit];
                }
                if ((synd & 1) != 0) {
                    ncheck++;
                }
            }

            if (ncheck == 0) {
                int[] message91 = new int[91];
                System.arraycopy(cw, 0, message91, 0, 91);
                int nHardError = 0;
                for (int i = 0; i < N; i++) {
                    double v = (2 * cw[i] - 1) * llr[i];
                    if (v < 0.0) {
                        nHardError++;
                    }
                }
                if (Crc14.checkMessageWithCrc(message91)) {
                    return new Result(true, message91, cw.clone(), nHardError);
                }
            }

            if (iter > 0) {
                int nd = ncheck - nclast;
                ncnt = (nd < 0) ? 0 : ncnt + 1;
                if (ncnt >= 5 && iter >= 10 && ncheck > 15) {
                    return Result.failure();
                }
            }
            nclast = ncheck;

            // bits -> checks
            for (int j = 0; j < M; j++) {
                int nrw = Ldpc174_91Tables.NRW[j];
                for (int i = 0; i < nrw; i++) {
                    int bit = Ldpc174_91Tables.NM[j][i] - 1;
                    double value = zn[bit];
                    for (int kk = 0; kk < NCW; kk++) {
                        if (Ldpc174_91Tables.MN[bit][kk] - 1 == j) {
                            value -= tov[bit][kk];
                        }
                    }
                    toc[j][i] = value;
                }
            }

            // checks -> bits
            for (int i = 0; i < M; i++) {
                int nrw = Ldpc174_91Tables.NRW[i];
                for (int k = 0; k < nrw; k++) {
                    tanhtoc[i][k] = Math.tanh(-toc[i][k] / 2.0);
                }
            }

            for (int j = 0; j < N; j++) {
                for (int i = 0; i < NCW; i++) {
                    int ichk = Ldpc174_91Tables.MN[j][i] - 1;
                    int nrw = Ldpc174_91Tables.NRW[ichk];
                    double tmn = 1.0;
                    for (int k = 0; k < nrw; k++) {
                        int bit = Ldpc174_91Tables.NM[ichk][k] - 1;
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
