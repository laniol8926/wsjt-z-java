package com.wsjtz.fst4;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Port of WSJT-Z's {@code lib/fst4/osd240_101.f90} -- an ordered-statistics
 * decoder (OSD) for FST4's (240,101) LDPC code, used by {@link
 * Ldpc240_101Decoder} as a fallback when belief propagation (BP) alone
 * doesn't converge to a valid-CRC codeword.
 *
 * <p>Phase 16 note: unlike every prior phase's own documentation (which
 * claimed this OSD fallback was excluded, matching FT8's {@code
 * maxosd<0} precedent), re-reading {@code fst4_decode.f90} directly for
 * this phase found that was mistaken -- the real decoder sets {@code
 * maxosd=2} <em>unconditionally</em> at this call site, regardless of
 * {@code ndepth} (only {@code nblock}/{@code jittermax}/{@code
 * do_k50_decode} are {@code ndepth}-gated). So at this project's own
 * chosen {@code ndepth=1} scope, the real decoder always attempts OSD;
 * this phase corrects that gap rather than reversing a genuine
 * exclusion.
 *
 * <p>Restricted to {@code norder=3} (the real unconditional value):
 * {@code nord=1, npre1=1, npre2=1, nt=40, ntheta=12, ntau=14} -- the
 * exact same shape already built for {@code com.wsjtz.wspr.OsdWspr}/
 * {@code com.wsjtz.msk144.Osd128_90} (reliability sort, Gaussian
 * elimination, {@code nord=1}/{@code npre1=1} weight-escalation, {@code
 * npre2=1}'s {@code boxit}/{@code fetchit} ported as a {@code
 * Map<Integer, List<int[]>>}).
 *
 * <p>{@code K=91} here, <em>not</em> the full message-plus-CRC length
 * 101 -- {@code Keff=91} is the real, unconditional value {@code
 * fst4_decode.f90} passes (a partial-CRC cascade, the same {@code
 * p1}/{@code p2} split {@code osd174_91.f90} uses: of the 24 CRC bits,
 * the first {@code p1=k-77=14} are reserved purely for the final
 * validity check -- zeroed out of the generator/search entirely -- and
 * the last {@code p2=101-k=10} are cascaded into the search same as any
 * other bit). The generator matrix is built the FT8 way (unit-vector +
 * CRC-24 splice + systematic encode, since {@code osd240_101.f90}'s own
 * generator-fill loop is written exactly like {@code osd174_91.f90}'s),
 * reusing {@link Ldpc240_101Encoder#encode} directly -- {@code
 * encode240_101.f90} is itself crc-less and always takes the full
 * 101-length message regardless of {@code Keff}, so no separate "nocrc"
 * variant is needed for the higher-index ({@code i>=77}) unit-vector
 * rows either.
 */
final class Osd240_101 {
    private static final int N = 240;
    private static final int K = 91; // Keff, not the full 101
    private static final int FULL_K = 101;
    private static final int M = N - K; // 149
    private static final int NORDER = 3;
    private static final int NT = 40;
    private static final int NTHETA = 12;
    private static final int NTAU = 14;

    private static final int[][] GEN = buildGeneratorMatrix();

    private Osd240_101() {}

    static final class Result {
        final int[] message101;
        final int[] codeword; // 240 bits
        final int nHardError; // negative (sign-flipped) if the best candidate still fails its CRC
        final double dmin;

        Result(int[] message101, int[] codeword, int nHardError, double dmin) {
            this.message101 = message101;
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
        if (norder != NORDER) {
            throw new UnsupportedOperationException("norder=" + norder + " is out of this port's scope (only 3)");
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

        // nord=1, npre1=1: weight-1 base patterns on the K most reliable
        // bits, each combined with a second flipped bit at every position
        // <= the first, exploring all weight<=2 patterns.
        int[] misub = new int[K];
        misub[K - 1] = 1;
        int iflag = K - 1;
        while (iflag >= 0) {
            int iend = 0;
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

            iflag = nextPattern(misub, 1);
        }

        // npre2=1: a second preprocessing stage reaching weight-3 patterns
        // via an indexed pair search instead of brute force.
        Map<Integer, List<int[]>> pairsByPattern = new HashMap<>();
        for (int i1 = K - 1; i1 >= 0; i1--) {
            for (int i2 = i1 - 1; i2 >= 0; i2--) {
                int pat = 0;
                for (int j = 0; j < NTAU; j++) {
                    if ((genmrb[i1][K + j] ^ genmrb[i2][K + j]) == 1) {
                        pat |= 1 << (NTAU - 1 - j);
                    }
                }
                pairsByPattern.computeIfAbsent(pat, k -> new ArrayList<>()).add(new int[] {i1, i2});
            }
        }

        int[] misub2 = new int[K];
        misub2[K - 1] = 1; // nord=1
        int iflag2 = K - 1;
        while (iflag2 >= 0) {
            int[] me0 = new int[K];
            for (int row = 0; row < K; row++) {
                me0[row] = m0[row] ^ misub2[row];
            }
            int[] ce0 = mrbEncode(me0, genmrb);
            int[] e2sub = new int[M];
            for (int j = 0; j < M; j++) {
                e2sub[j] = ce0[K + j] ^ hdec[K + j];
            }

            for (int i2 = 0; i2 <= NTAU; i2++) {
                int pat = 0;
                for (int j = 0; j < NTAU; j++) {
                    int bit = e2sub[j] ^ (i2 > 0 && j == i2 - 1 ? 1 : 0);
                    if (bit == 1) {
                        pat |= 1 << (NTAU - 1 - j);
                    }
                }
                for (int[] pair : pairsByPattern.getOrDefault(pat, List.of())) {
                    int in1 = pair[0];
                    int in2 = pair[1];
                    int[] mi = misub2.clone();
                    mi[in1] = 1;
                    mi[in2] = 1;
                    int weight = 0;
                    boolean apConflict = false;
                    for (int row = 0; row < K; row++) {
                        weight += mi[row];
                        if (apmaskr[row] == 1 && mi[row] == 1) {
                            apConflict = true;
                        }
                    }
                    if (weight < 3 || apConflict) { // nord(1)+npre1(1)+npre2(1)
                        continue;
                    }
                    int[] me = new int[K];
                    for (int row = 0; row < K; row++) {
                        me[row] = m0[row] ^ mi[row];
                    }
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
                        cw = ce.clone();
                        nhardmin = nxorSum;
                    }
                }
            }

            iflag2 = nextPattern(misub2, 1);
        }

        int[] cwOriginal = new int[N];
        for (int n = 0; n < N; n++) {
            cwOriginal[indices[n]] = cw[n];
        }

        int[] message101 = new int[FULL_K];
        System.arraycopy(cwOriginal, 0, message101, 0, FULL_K);

        if (Crc24.compute(message101, 101) != 0) {
            nhardmin = -nhardmin;
        }

        return new Result(message101, cwOriginal, nhardmin, dmin);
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
     * Builds the 101x240 generator matrix by encoding each unit message
     * vector: for message-bit positions ({@code i<77}) this is a CRC-24
     * computing systematic encode ({@code Ldpc240_101Encoder.encode} after
     * splicing the computed CRC into positions 77-100); for the remaining
     * CRC-bit positions ({@code i>=77}), it's the plain encode of the unit
     * vector itself (no splice needed, since {@code encode240_101} is
     * itself crc-less).
     */
    private static int[][] buildGeneratorMatrix() {
        int[][] gen = new int[K][];
        for (int i = 0; i < K; i++) {
            int[] unit = new int[FULL_K]; // encode240_101 always takes the full 101-length message
            unit[i] = 1;
            if (i < 77) {
                int crc = Crc24.compute(unit, 101);
                for (int b = 0; b < 24; b++) {
                    unit[77 + b] = (crc >> (23 - b)) & 1;
                }
                // p1=k-77=14 of the 24 CRC bits are detection-only, not cascaded
                // into the search: zero them back out (positions 77..k-1).
                for (int p = 77; p < K; p++) {
                    unit[p] = 0;
                }
            }
            gen[i] = Ldpc240_101Encoder.encode(unit);
        }
        return gen;
    }
}
