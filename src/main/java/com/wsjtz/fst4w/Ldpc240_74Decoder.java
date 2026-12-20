package com.wsjtz.fst4w;

import com.wsjtz.ft8.ldpc.PlaTanh;
import com.wsjtz.fst4.Crc24;

/**
 * Hybrid bp+OSD decoder for FST4W's (240,74) LDPC code, ported from
 * {@code decode240_74.f90} -- structurally identical to {@code
 * com.wsjtz.fst4.Ldpc240_101Decoder} (reusing {@link PlaTanh} and
 * {@link Crc24#compute} directly, {@code len=74} instead of {@code
 * 101}), just {@code M=166} and max check-node degree 5 (not 6). BP
 * runs first and returns immediately on a valid CRC-24 codeword.
 *
 * <p>Phase 16 note: earlier phases' doc comments here claimed OSD was
 * excluded, matching FT8's {@code maxosd<0} precedent -- re-reading
 * {@code fst4_decode.f90} directly for this phase found that was
 * mistaken: the real decoder sets {@code maxosd=2} <em>unconditionally</em>,
 * regardless of {@code ndepth}. {@link #decodeWithOsd} corrects that
 * gap, falling back to {@link FastOsd240_74} (the real decoder's actual
 * live call at this call site -- {@code osd240_74.f90}'s own call is
 * commented out in the original, dead code) on a saved BP snapshot,
 * exactly as {@code decode240_74.f90} does, including its own recompute
 * of {@code nHardError} from the original channel {@code llr} after a
 * successful OSD attempt (the same real difference from FT8's hybrid
 * overload that {@code com.wsjtz.fst4.Ldpc240_101Decoder} documents).
 * The existing 2-argument {@link #decode(double[], int[])} remains
 * BP-only.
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
        return decode(llr, apmask, -1, 3);
    }

    /** @param maxOsd negative: bp only. 0: one OSD attempt using the raw channel llr.
     *                positive (capped at 3): that many OSD attempts on bp's saved snapshots.
     *  @param norder passed through to {@link FastOsd240_74#decode} (must be 3) */
    static Result decode(double[] llr, int[] apmask, int maxOsd, int norder) {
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

            boolean earlyStop = false;
            if (iter > 0) {
                int nd = ncheck - nclast;
                ncnt = nd < 0 ? 0 : ncnt + 1;
                if (ncnt >= 5 && iter >= 10 && ncheck > 15) {
                    earlyStop = true;
                }
            }
            nclast = ncheck;
            if (earlyStop) {
                break;
            }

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

        for (int i = 0; i < nosd; i++) {
            FastOsd240_74.Result osd = FastOsd240_74.decode(zsave[i], apmask, norder);
            if (osd.nHardError > 0) {
                // decode240_74.f90 explicitly recomputes nHardError from the
                // original channel llr here, unlike FT8's decode174_91.f90.
                int nHardError = 0;
                for (int n = 0; n < N; n++) {
                    int hdec = llr[n] >= 0 ? 1 : 0;
                    if (hdec != osd.codeword[n]) {
                        nHardError++;
                    }
                }
                return new Result(true, osd.message74, osd.codeword, nHardError);
            }
        }

        return Result.failure();
    }
}
