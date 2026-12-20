package com.wsjtz.fst4w;

import com.wsjtz.fst4.Crc24;

/**
 * Port of WSJT-Z's {@code lib/fst4/fastosd240_74.f90} -- the ordered-
 * statistics decoder FST4W's real decoder actually calls for the
 * (240,74) code ({@code decode240_74.f90} line 143's {@code
 * call osd240_74(...)} is commented out; line 144's {@code call
 * fastosd240_74(...)} is the live call). Structurally unlike every
 * other OSD ported so far ({@code Osd174_91}/{@code OsdWspr}/{@code
 * Osd128_90}/{@code com.wsjtz.fst4.Osd240_101}): no {@code nord=1}
 * weight-escalation + {@code npre1}/{@code npre2} box/fetch stage.
 * Instead: a two-basis retry, a rank-robust row-swapping Gaussian
 * elimination (tracking skipped columns via a second permutation
 * instead of failing), a 32-bit partial-syndrome prefilter, and a
 * distance-threshold early exit that tightens as better codewords are
 * found.
 *
 * <p>{@code K=66} here (Keff, not the full 74), the real unconditional
 * value {@code fst4_decode.f90} passes -- the same kind of partial-CRC
 * cascade {@link com.wsjtz.fst4.Osd240_101} uses: {@code p1=k-50=16} of
 * the 24 CRC bits are detection-only (zeroed out of the generator/
 * search), {@code p2=74-k=8} are cascaded into the search. Restricted
 * to {@code norder=3}: {@code nord=3, xlambda=4.0, nsyndmax=11}.
 */
final class FastOsd240_74 {
    private static final int N = 240;
    private static final int K = 66; // Keff, not the full 74
    private static final int FULL_K = 74;
    private static final int NP = 32;
    private static final int NSWAP = 20;

    private static final int[][] GEN = buildGeneratorMatrix();

    private FastOsd240_74() {}

    static final class Result {
        final int[] message74;
        final int[] codeword; // 240 bits
        final int nHardError; // negative (sign-flipped) if both bases fail their CRC
        final double dmin;

        Result(int[] message74, int[] codeword, int nHardError, double dmin) {
            this.message74 = message74;
            this.codeword = codeword;
            this.nHardError = nHardError;
            this.dmin = dmin;
        }
    }

    /**
     * @param llr    240 log-likelihood-ratio soft bits (positive favors 1)
     * @param apmask 240 a-priori mask entries; 1 means the bit is fixed/known
     * @param norder must be 3 (the only value this port's scope supports)
     */
    static Result decode(double[] llr, int[] apmask, int norder) {
        if (llr.length != N || apmask.length != N) {
            throw new IllegalArgumentException("llr and apmask must have length " + N);
        }
        if (norder != 3) {
            throw new UnsupportedOperationException("norder=" + norder + " is out of this port's scope (only 3)");
        }
        final int nord = 3;
        final double xlambda = 4.0;
        final int nsyndmax = 11;

        Result result = null;
        for (int ibasis = 1; ibasis <= 2; ibasis++) {
            result = tryBasis(llr, apmask, ibasis, nord, xlambda, nsyndmax);
            if (result.nHardError >= 0) {
                return result;
            }
        }
        return result;
    }

    private static Result tryBasis(double[] llr, int[] apmask, int ibasis, int nord, double xlambda, int nsyndmax) {
        double[] absrx0 = new double[N];
        int[] hdec0 = new int[N];
        for (int i = 0; i < N; i++) {
            absrx0[i] = Math.abs(llr[i]);
            hdec0[i] = llr[i] >= 0 ? 1 : 0;
        }

        Integer[] order = sortDescendingByAbs(absrx0);
        int[] indices = new int[N];
        for (int i = 0; i < N; i++) {
            indices[i] = order[i];
        }

        if (ibasis == 2) {
            for (int i = K - NSWAP; i < K; i++) {
                int tmp = indices[i];
                indices[i] = indices[i + NSWAP];
                indices[i + NSWAP] = tmp;
            }
        }

        int[][] genmrb = new int[K][N];
        for (int row = 0; row < K; row++) {
            for (int col = 0; col < N; col++) {
                genmrb[row][col] = GEN[row][indices[col]];
            }
        }

        // Rank-robust Gaussian elimination: columns are visited in their
        // already-sorted order; a column with no available pivot row is
        // skipped (not failed on) and revisited after the k pivots, via
        // a second permutation (indices2) composed with `indices` after.
        int[] indices2 = new int[N];
        int icol = 0;
        int nskipped = 0;
        for (int id = 0; id < K; id++) {
            boolean found = false;
            while (!found) {
                if (genmrb[id][icol] != 1) {
                    for (int j = id + 1; j < K; j++) {
                        if (genmrb[j][icol] == 1) {
                            int[] tmp = genmrb[id];
                            genmrb[id] = genmrb[j];
                            genmrb[j] = tmp;
                            found = true;
                            break;
                        }
                    }
                    if (!found) {
                        indices2[K + nskipped] = icol;
                        nskipped++;
                        icol++;
                    }
                } else {
                    found = true;
                }
            }
            indices2[id] = icol;
            for (int j = 0; j < K; j++) {
                if (j != id && genmrb[j][icol] == 1) {
                    for (int col = 0; col < N; col++) {
                        genmrb[j][col] ^= genmrb[id][col];
                    }
                }
            }
            icol++;
        }
        for (int i = K + nskipped; i < N; i++) {
            indices2[i] = i;
        }

        int[][] genmrbReordered = new int[K][N];
        int[] indicesFinal = new int[N];
        for (int col = 0; col < N; col++) {
            int src = indices2[col];
            indicesFinal[col] = indices[src];
            for (int row = 0; row < K; row++) {
                genmrbReordered[row][col] = genmrb[row][src];
            }
        }
        genmrb = genmrbReordered;
        indices = indicesFinal;

        double[] absrx = new double[N];
        int[] hdec = new int[N];
        int[] apmaskr = new int[N];
        for (int n = 0; n < N; n++) {
            absrx[n] = absrx0[indices[n]];
            hdec[n] = hdec0[indices[n]];
            apmaskr[n] = apmask[indices[n]];
        }

        int[] m0 = new int[K];
        System.arraycopy(hdec, 0, m0, 0, K);

        int[] c0 = mrbEncode(m0, genmrb);
        int nhardmin = 0;
        double dmin = 0.0;
        for (int n = 0; n < N; n++) {
            int x = c0[n] ^ hdec[n];
            nhardmin += x;
            dmin += x * absrx[n];
        }
        int[] cw = c0.clone();

        double s1 = 0.0;
        for (int n = 0; n < K; n++) {
            s1 += absrx[n];
        }
        double s2 = 0.0;
        for (int n = K; n < N; n++) {
            s2 += absrx[n];
        }
        double rho = s1 / (s1 + xlambda * s2);
        double rhodmin = rho * dmin;

        for (int iorder = 1; iorder <= nord; iorder++) {
            int[] mi = new int[K];
            for (int i = K - iorder; i < K; i++) {
                mi[i] = 1;
            }
            int iflag = K - iorder;

            while (iflag >= 0) {
                int[] me = new int[K];
                for (int row = 0; row < K; row++) {
                    me[row] = m0[row] ^ mi[row];
                }

                double d1 = 0.0;
                for (int row = 0; row < K; row++) {
                    d1 += mi[row] * absrx[row];
                }
                if (d1 > rhodmin) {
                    break; // next iorder
                }

                int[] sp = partialSyndrome(me, genmrb);
                int nwhsp = 0;
                for (int j = 0; j < NP; j++) {
                    nwhsp += sp[j] ^ hdec[K - 1 + j];
                }
                if (nwhsp <= nsyndmax) {
                    int[] ce = mrbEncode(me, genmrb);
                    double dd = 0.0;
                    int nxorSum = 0;
                    for (int n = 0; n < N; n++) {
                        int x = ce[n] ^ hdec[n];
                        nxorSum += x;
                        dd += x * absrx[n];
                    }
                    if (dd < dmin) {
                        dmin = dd;
                        rhodmin = rho * dmin;
                        cw = ce.clone();
                        nhardmin = nxorSum;
                    }
                }

                iflag = nextPattern(mi, iorder);
            }
        }

        int[] cwOriginal = new int[N];
        for (int n = 0; n < N; n++) {
            cwOriginal[indices[n]] = cw[n];
        }

        int[] message74 = new int[FULL_K];
        System.arraycopy(cwOriginal, 0, message74, 0, FULL_K);

        if (Crc24.compute(message74, 74) != 0) {
            nhardmin = -nhardmin;
        }

        return new Result(message74, cwOriginal, nhardmin, dmin);
    }

    private static int[] partialSyndrome(int[] me, int[][] genmrb) {
        int[] sp = new int[NP];
        for (int row = 0; row < K; row++) {
            if (me[row] == 1) {
                for (int j = 0; j < NP; j++) {
                    sp[j] ^= genmrb[row][K - 1 + j];
                }
            }
        }
        return sp;
    }

    private static int[] mrbEncode(int[] me, int[][] genmrb) {
        int[] codeword = new int[N];
        for (int row = 0; row < K; row++) {
            if (me[row] == 1) {
                for (int col = 0; col < N; col++) {
                    codeword[col] ^= genmrb[row][col];
                }
            }
        }
        return codeword;
    }

    private static int nextPattern(int[] mi, int iorder) {
        int k = mi.length;
        int ind = -1;
        for (int i = 0; i < k - 1; i++) {
            if (mi[i] == 0 && mi[i + 1] == 1) {
                ind = i;
            }
        }
        if (ind < 0) {
            return -1;
        }
        int[] ms = new int[k];
        System.arraycopy(mi, 0, ms, 0, ind);
        ms[ind] = 1;
        ms[ind + 1] = 0;
        if (ind + 2 < k) {
            int sum = 0;
            for (int v : ms) {
                sum += v;
            }
            int nz = iorder - sum;
            for (int i = k - nz; i < k; i++) {
                ms[i] = 1;
            }
        }
        System.arraycopy(ms, 0, mi, 0, k);
        for (int i = 0; i < k; i++) {
            if (mi[i] == 1) {
                return i;
            }
        }
        return -1;
    }

    private static Integer[] sortDescendingByAbs(double[] arr) {
        Integer[] idx = new Integer[arr.length];
        for (int i = 0; i < idx.length; i++) {
            idx[i] = i;
        }
        java.util.Arrays.sort(idx, (a, b) -> Double.compare(arr[b], arr[a]));
        return idx;
    }

    /**
     * Builds the 66x240 generator matrix by encoding each unit message
     * vector: for message-bit positions ({@code i<50}) this is a CRC-24
     * computing systematic encode ({@code Ldpc240_74Encoder.encode} after
     * splicing the computed CRC into positions 50-73, then zeroing the
     * first {@code p1=16} of those 24 bits back out -- detection-only,
     * not cascaded into the search); for the remaining CRC-bit positions
     * ({@code i>=50}), it's the plain encode of the unit vector itself.
     */
    private static int[][] buildGeneratorMatrix() {
        int[][] gen = new int[K][];
        for (int i = 0; i < K; i++) {
            int[] unit = new int[FULL_K]; // encode240_74 always takes the full 74-length message
            unit[i] = 1;
            if (i < 50) {
                int crc = Crc24.compute(unit, 74);
                for (int b = 0; b < 24; b++) {
                    unit[50 + b] = (crc >> (23 - b)) & 1;
                }
                for (int p = 50; p < K; p++) {
                    unit[p] = 0;
                }
            }
            gen[i] = Ldpc240_74Encoder.encode(unit);
        }
        return gen;
    }
}
