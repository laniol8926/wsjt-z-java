package com.wsjtz.ft8.ldpc;

import com.wsjtz.crc.Crc14;

/**
 * Port of WSJT-Z's {@code lib/ft8/osd174_91.f90} -- an ordered-statistics
 * decoder (OSD) for the (174,91) code, used by {@link Ldpc174_91Decoder} as
 * a fallback when belief propagation (BP) alone doesn't converge to a
 * valid-CRC codeword.
 *
 * <p>Restricted to {@code norder=2} ({@code ndeep=2} in the original:
 * {@code nord=1, npre1=1, npre2=0, nt=40, ntheta=10}) -- the only value
 * {@code ft8b.f90} ever actually passes. At this value {@code npre2} is
 * always 0, so the original's secondary {@code boxit91}/{@code fetchit91}
 * hash-table preprocessing block (only reached for {@code ndeep>=3}) is dead
 * code for this phase's scope and is not ported; {@link #decode} throws if
 * ever asked for a {@code norder} that would need it.
 *
 * <p>With {@code nord=1, npre1=1}, the search explores every error pattern
 * of weight 1 or 2 on the {@code k=91} most-reliable bits (by {@code |llr|}
 * magnitude, column-reordered the same way {@code indexx} does -- using a
 * stable Java sort instead of the original's quicksort, the same
 * tie-handling substitute phase 1's {@code SyncCandidateSearch.sortIndices}
 * already established, justified the same way: real {@code |llr|} values
 * aren't expected to tie exactly), screened by a cheap incremental XOR
 * weight test ({@code nd1kpt<=ntheta}) before the full Euclidean-distance
 * re-encode.
 */
public final class Osd174_91 {
    private static final int N = 174;
    private static final int K = 91;
    private static final int M = N - K; // 83
    private static final int NORDER = 2;
    private static final int NORD = 1; // npre1=1 is baked into the fixed iend=0 below; npre2=0 means no box/fetch step
    private static final int NT = 40;
    private static final int NTHETA = 10;

    private static final int[][] GEN = buildGeneratorMatrix();

    private Osd174_91() {}

    public static final class Result {
        public final int[] message91; // 91 bits, valid iff success
        public final int[] codeword; // 174 bits, valid iff success
        public final int nHardError; // negative (sign-flipped) if the best candidate still fails its CRC
        public final double dmin;

        Result(int[] message91, int[] codeword, int nHardError, double dmin) {
            this.message91 = message91;
            this.codeword = codeword;
            this.nHardError = nHardError;
            this.dmin = dmin;
        }
    }

    /**
     * @param llr    174 log-likelihood-ratio soft bits (positive favors 1)
     * @param apmask 174 a-priori mask entries; 1 means llr[i] is a fixed, known bit
     * @param norder must be 2 (the only value this phase's scope supports)
     */
    public static Result decode(double[] llr, int[] apmask, int norder) {
        if (llr.length != N || apmask.length != N) {
            throw new IllegalArgumentException("llr and apmask must have length " + N);
        }
        if (norder != NORDER) {
            throw new UnsupportedOperationException(
                    "norder=" + norder + " needs npre2=1 preprocessing, out of this port's scope (only norder=2 is"
                            + " ever used by the real decoder)");
        }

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

        int[][] genmrb = new int[K][N];
        for (int row = 0; row < K; row++) {
            for (int col = 0; col < N; col++) {
                genmrb[row][col] = GEN[row][indices[col]];
            }
        }

        // Gaussian elimination: put the most reliable K received bits into
        // systematic (identity) form, in decreasing order of reliability.
        for (int id = 0; id < K; id++) {
            for (int icol = id; icol <= K + 19 && icol < N; icol++) {
                if (genmrb[id][icol] != 1) {
                    continue;
                }
                if (icol != id) {
                    for (int row = 0; row < K; row++) {
                        int tmp = genmrb[row][id];
                        genmrb[row][id] = genmrb[row][icol];
                        genmrb[row][icol] = tmp;
                    }
                    int tmp = indices[id];
                    indices[id] = indices[icol];
                    indices[icol] = tmp;
                }
                for (int ii = 0; ii < K; ii++) {
                    if (ii != id && genmrb[ii][id] == 1) {
                        for (int col = 0; col < N; col++) {
                            genmrb[ii][col] ^= genmrb[id][col];
                        }
                    }
                }
                break;
            }
        }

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

        // nord=1: base error patterns of weight 1 on the K most reliable
        // bits, each then combined (npre1=1) with a second flipped bit at
        // every position <= the first, exploring all weight<=2 patterns.
        int[] misub = new int[K];
        misub[K - 1] = 1;
        int iflag = K - 1;
        while (iflag >= 0) {
            int iend = 0; // npre1=1, so always re-examine down to position 0
            double d1 = 0.0;
            int[] e2sub = new int[M];
            for (int n1 = iflag; n1 >= iend; n1--) {
                int[] mi = misub.clone();
                mi[n1] = 1;
                boolean apConflict = false;
                for (int row = 0; row < K; row++) {
                    if (apmaskr[row] == 1 && mi[row] == 1) {
                        apConflict = true;
                        break;
                    }
                }
                if (apConflict) {
                    continue;
                }

                int[] me = new int[K];
                for (int row = 0; row < K; row++) {
                    me[row] = m0[row] ^ mi[row];
                }

                int nd1kpt;
                int[] e2 = new int[M];
                if (n1 == iflag) {
                    int[] ce = mrbEncode(me, genmrb);
                    int sum = 0;
                    for (int j = 0; j < M; j++) {
                        e2sub[j] = ce[K + j] ^ hdec[K + j];
                        if (j < NT) {
                            sum += e2sub[j];
                        }
                    }
                    e2 = e2sub.clone();
                    nd1kpt = sum + 1;
                    d1 = 0.0;
                    for (int row = 0; row < K; row++) {
                        d1 += (me[row] ^ hdec[row]) * absrx[row];
                    }
                } else {
                    int sum = 0;
                    for (int j = 0; j < M; j++) {
                        e2[j] = e2sub[j] ^ genmrb[n1][K + j];
                        if (j < NT) {
                            sum += e2[j];
                        }
                    }
                    nd1kpt = sum + 2;
                }

                if (nd1kpt <= NTHETA) {
                    int[] ce = mrbEncode(me, genmrb);
                    double dd;
                    if (n1 == iflag) {
                        dd = d1;
                        for (int j = 0; j < M; j++) {
                            dd += e2sub[j] * absrx[K + j];
                        }
                    } else {
                        dd = d1 + (ce[n1] ^ hdec[n1]) * absrx[n1];
                        for (int j = 0; j < M; j++) {
                            dd += e2[j] * absrx[K + j];
                        }
                    }
                    if (dd < dmin) {
                        dmin = dd;
                        cw = ce.clone();
                        int nxorSum = 0;
                        for (int n = 0; n < N; n++) {
                            nxorSum += ce[n] ^ hdec[n];
                        }
                        nhardmin = nxorSum;
                    }
                }
            }

            iflag = nextPattern(misub, NORD);
        }

        // Scatter back to original bit-position order.
        int[] cwOriginal = new int[N];
        for (int n = 0; n < N; n++) {
            cwOriginal[indices[n]] = cw[n];
        }

        int[] message91 = new int[K];
        System.arraycopy(cwOriginal, 0, message91, 0, K);

        if (!Crc14.checkMessageWithCrc(message91)) {
            nhardmin = -nhardmin;
        }

        return new Result(message91, cwOriginal, nhardmin, dmin);
    }

    /** Fast encode for low-weight test patterns: XORs together the generator rows selected by {@code me}. */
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

    /**
     * Port of {@code nextpat91}: generates the next weight-{@code iorder}
     * error pattern in {@code mi} (combinatorial successor), returning the
     * 0-indexed position of its lowest-index set bit, or -1 when patterns of
     * this weight are exhausted.
     */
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
        System.arraycopy(mi, 0, ms, 0, ind); // ms[0..ind-1] = mi[0..ind-1] (already 0)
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

    /** Stable-sort substitute for {@code indexx}, matching phase 1's {@code SyncCandidateSearch.sortIndices}
     * precedent: returns 0-indexed positions sorted by decreasing {@code arr[i]}. */
    private static Integer[] sortDescendingByAbs(double[] arr) {
        Integer[] idx = new Integer[arr.length];
        for (int i = 0; i < idx.length; i++) {
            idx[i] = i;
        }
        java.util.Arrays.sort(idx, (a, b) -> Double.compare(arr[b], arr[a]));
        return idx;
    }

    /**
     * Builds the 91x174 generator matrix by encoding each unit message
     * vector, exactly as {@code osd174_91.f90} does on its first call: for
     * message-bit positions (i&lt;77) this is a CRC-computing systematic
     * encode ({@link Ldpc174_91Encoder#encode}); for the 14 CRC-bit
     * positions (included since the real decoder always uses the full
     * {@code Keff=91}) it's the plain no-CRC encode ({@link
     * Ldpc174_91Encoder#encodeNoCrc}) of the unit vector itself.
     */
    private static int[][] buildGeneratorMatrix() {
        int[][] gen = new int[K][];
        for (int i = 0; i < K; i++) {
            int[] unit91 = new int[K];
            unit91[i] = 1;
            if (i < 77) {
                int[] unit77 = java.util.Arrays.copyOf(unit91, 77);
                gen[i] = Ldpc174_91Encoder.encode(unit77);
            } else {
                gen[i] = Ldpc174_91Encoder.encodeNoCrc(unit91);
            }
        }
        return gen;
    }
}
