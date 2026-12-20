package com.wsjtz.ft8.ldpc;

import com.wsjtz.crc.Crc14;

/**
 * Port of WSJT-Z's {@code lib/ft8/decode174_91.f90} -- a hybrid bp/osd
 * decoder for the (174,91) LDPC code. Runs belief propagation (bp) first,
 * returning immediately on a valid-CRC codeword; if bp doesn't converge to
 * one (including via the original's early-stopping criterion, which here
 * breaks out of the bp loop instead of returning, matching the original's
 * {@code exit} -- OSD is still attempted afterward), it falls back to
 * {@link Osd174_91} on up to {@code maxOsd} snapshots of bp's partially
 * converged soft bits ({@code zsave} in the original), exactly as
 * {@code ft8b.f90} calls this with {@code maxosd=2, norder=2} whenever
 * {@code ndepth != 1}. The 2-argument {@link #decode(double[], int[])}
 * overload preserves this class's original bp-only behavior ({@code
 * maxosd < 0}, matching {@code ndepth=1}).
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
        return decode(llr, apmask, -1, 2);
    }

    /**
     * @param llr    174 log-likelihood-ratio soft bits (positive favors 1)
     * @param apmask 174 a-priori mask entries; 1 means llr[i] is a fixed,
     *               known bit (not updated by message passing)
     * @param maxOsd negative: bp only. 0: one OSD attempt using the raw channel llr.
     *               positive (capped at 3): that many OSD attempts on bp's saved snapshots.
     * @param norder passed through to {@link Osd174_91#decode} (must be 2, its only supported value)
     */
    public static Result decode(double[] llr, int[] apmask, int maxOsd, int norder) {
        if (llr.length != N || apmask.length != N) {
            throw new IllegalArgumentException("llr and apmask must have length " + N);
        }
        int cappedMaxOsd = Math.min(maxOsd, 3);
        int nosd;
        double[][] zsave = new double[3][];
        if (cappedMaxOsd == 0) {
            nosd = 1;
            zsave[0] = llr.clone();
        } else if (cappedMaxOsd > 0) {
            nosd = cappedMaxOsd;
        } else {
            nosd = 0;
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
        double[] zsum = new double[N];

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
                zsum[i] += zn[i];
            }
            if (iter > 0 && iter <= cappedMaxOsd) {
                zsave[iter - 1] = zsum.clone();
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

            boolean earlyStop = false;
            if (iter > 0) {
                int nd = ncheck - nclast;
                ncnt = (nd < 0) ? 0 : ncnt + 1;
                if (ncnt >= 5 && iter >= 10 && ncheck > 15) {
                    earlyStop = true;
                }
            }
            nclast = ncheck;
            if (earlyStop) {
                break;
            }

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

        for (int i = 0; i < nosd; i++) {
            Osd174_91.Result osd = Osd174_91.decode(zsave[i], apmask, norder);
            if (osd.nHardError > 0) {
                // decode174_91.f90 passes osd174_91's own nharderror straight through
                // unchanged here, only recomputing dmin (which this Result doesn't track).
                return new Result(true, osd.message91, osd.codeword, osd.nHardError);
            }
        }

        return Result.failure();
    }
}
