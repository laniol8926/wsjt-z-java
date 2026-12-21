package com.wsjtz.msk144;

import com.wsjtz.ft8.ldpc.PlaTanh;

/**
 * Port of {@code lib/bpdecode128_90.f90}: a log-domain belief-propagation
 * decoder for the (128,90) LDPC code shared by MSK144 and FT2. The same
 * algorithm structure as phase 1's {@code Ldpc174_91Decoder} (reusing
 * {@link PlaTanh} directly) -- just different dimensions, tables ({@link
 * Ldpc128_90Tables}), early-stop thresholds, and CRC ({@link Crc13}, 13
 * bits here vs FT8's 14). Public (and {@code maxIterations} a parameter
 * rather than a private constant) so {@code com.wsjtz.ft2} can reuse it
 * directly with its own iteration count, the same promotion phase 7 did
 * for {@link PlaTanh}.
 *
 * <p>Phase 15 added {@link #decodeWithOsd}: unlike FT8/FT4/WSPR, no real
 * application wrapper combines this decoder with {@link Osd128_90} (the
 * real {@code msk144decodeframe.f90}/{@code ft2_decode.f90} call only
 * this BP decoder, never {@code osd128_90.f90}) -- the one real sequence
 * that does exist, {@code lib/ldpcsim128_90.f90}'s own {@code bpdecode128_90}
 * -then-{@code osd128_90} fallback (a standalone BER-simulation tool, not
 * the live decoder), is what {@link #decodeWithOsd} follows, ported as a
 * deliberate exception to this project's usual "only port what the real
 * app can reach" scoping, at the user's explicit request.
 */
public final class Ldpc128_90Decoder {
    private static final int N = Ldpc128_90Tables.N; // 128
    private static final int M = Ldpc128_90Tables.M; // 38
    private static final int NCW = Ldpc128_90Tables.NCW; // 3
    private static final int MAX_ROW = 11;

    private Ldpc128_90Decoder() {}

    public static final class Result {
        public final boolean success;
        public final int[] message77; // valid iff success
        public final int[] codeword; // 128 bits, valid iff success
        public final int nHardError; // -1 if decode failed

        Result(boolean success, int[] message77, int[] codeword, int nHardError) {
            this.success = success;
            this.message77 = message77;
            this.codeword = codeword;
            this.nHardError = nHardError;
        }

        static Result failure() {
            return new Result(false, null, null, -1);
        }
    }

    /** @param llr    128 log-likelihood-ratio soft bits (positive favors 1)
     *  @param apmask 128 a-priori mask entries (always 0 in this project's
     *                no-AP scope)
     *  @param maxIterations belief-propagation iteration cap (MSK144 uses
     *                10, FT2 uses 40 -- a real difference between the two
     *                real call sites, not a default) */
    public static Result decode(double[] llr, int[] apmask, int maxIterations) {
        double[][] toc = new double[M][MAX_ROW];
        double[][] tov = new double[N][NCW];
        double[][] tanhtoc = new double[M][MAX_ROW];
        double[] zn = new double[N];
        int[] cw = new int[N];

        for (int j = 0; j < M; j++) {
            int nrw = Ldpc128_90Tables.NRW[j];
            for (int i = 0; i < nrw; i++) {
                int bit = Ldpc128_90Tables.NM[j][i] - 1;
                toc[j][i] = llr[bit];
            }
        }

        int ncnt = 0;
        int nclast = 0;

        for (int iter = 0; iter <= maxIterations; iter++) {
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
                int nrw = Ldpc128_90Tables.NRW[i];
                int synd = 0;
                for (int k = 0; k < nrw; k++) {
                    int bit = Ldpc128_90Tables.NM[i][k] - 1;
                    synd += cw[bit];
                }
                if ((synd & 1) != 0) {
                    ncheck++;
                }
            }

            if (ncheck == 0) {
                int[] decoded90 = new int[90];
                System.arraycopy(cw, 0, decoded90, 0, 90);
                if (checkCrc13(decoded90)) {
                    int[] message77 = new int[77];
                    System.arraycopy(decoded90, 0, message77, 0, 77);
                    int nHardError = 0;
                    for (int i = 0; i < N; i++) {
                        double v = (2 * cw[i] - 1) * llr[i];
                        if (v < 0.0) {
                            nHardError++;
                        }
                    }
                    return new Result(true, message77, cw.clone(), nHardError);
                }
            }

            if (iter > 0) {
                int nd = ncheck - nclast;
                ncnt = (nd < 0) ? 0 : ncnt + 1;
                if (ncnt >= 3 && iter >= 5 && ncheck > 10) {
                    return Result.failure();
                }
            }
            nclast = ncheck;

            for (int j = 0; j < M; j++) {
                int nrw = Ldpc128_90Tables.NRW[j];
                for (int i = 0; i < nrw; i++) {
                    int bit = Ldpc128_90Tables.NM[j][i] - 1;
                    double value = zn[bit];
                    for (int kk = 0; kk < NCW; kk++) {
                        if (Ldpc128_90Tables.MN[bit][kk] - 1 == j) {
                            value -= tov[bit][kk];
                        }
                    }
                    toc[j][i] = value;
                }
            }

            for (int i = 0; i < M; i++) {
                int nrw = Ldpc128_90Tables.NRW[i];
                for (int k = 0; k < nrw; k++) {
                    tanhtoc[i][k] = Math.tanh(-toc[i][k] / 2.0);
                }
            }

            for (int j = 0; j < N; j++) {
                for (int i = 0; i < NCW; i++) {
                    int ichk = Ldpc128_90Tables.MN[j][i] - 1;
                    int nrw = Ldpc128_90Tables.NRW[ichk];
                    double tmn = 1.0;
                    for (int k = 0; k < nrw; k++) {
                        int bit = Ldpc128_90Tables.NM[ichk][k] - 1;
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

    /** Runs {@link #decode} first, falling back to {@link Osd128_90} (at
     * {@code ndeep=4}) on the <em>same</em> {@code llr} if BP fails --
     * mirroring {@code ldpcsim128_90.f90}'s own {@code bpdecode128_90}-
     * then-{@code osd128_90} sequence, the only real precedent for this
     * combination (see the class doc comment). */
    public static Result decodeWithOsd(double[] llr, int[] apmask, int maxIterations) {
        Result bp = decode(llr, apmask, maxIterations);
        if (bp.success) {
            return bp;
        }
        Osd128_90.Result osd = Osd128_90.decode(llr, apmask, 4);
        if (osd.nHardError > 0) {
            return new Result(true, osd.message77, osd.codeword, osd.nHardError);
        }
        return Result.failure();
    }

    /** Port of {@code chkcrc13a.f90}: the CRC field (bits 78-90, 1-indexed)
     * is zeroed before recomputing, matching the "augmented CRC" check
     * convention. */
    private static boolean checkCrc13(int[] decoded90) {
        int received = 0;
        for (int i = 77; i < 90; i++) {
            received = (received << 1) | decoded90[i];
        }
        int[] message77 = new int[77];
        System.arraycopy(decoded90, 0, message77, 0, 77);
        int computed = Crc13.computeForMessage77(message77);
        return received == computed;
    }
}
