package com.wsjtz.msk144;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Port of WSJT-Z's {@code lib/osd128_90.f90} -- an ordered-statistics
 * decoder (OSD) for MSK144/FT2's (128,90) LDPC code. Unlike FT8's {@code
 * Osd174_91}, whose generator matrix comes from encoding unit vectors
 * through an LDPC encoder, this one is filled directly as a systematic
 * {@code [I | P]} matrix: the identity part trivially, and the parity
 * part {@code P} straight from {@link Ldpc128_90Tables#GENERATOR_HEX}
 * (oriented transposed from FT8's own table).
 *
 * <p>Phase 15 note: unlike FT8/FT4/WSPR, {@code osd128_90.f90} is never
 * called from either real decode path that uses this code
 * (`msk144decodeframe.f90`/`ft2_decode.f90` call only `bpdecode128_90`,
 * BP-only, no OSD hook) -- its only real caller anywhere in the original
 * codebase is `ldpcsim128_90.f90`, a standalone BER-simulation tool. This
 * class, and {@link Ldpc128_90Decoder#decodeWithOsd}, are ported as a
 * deliberate exception to this project's usual "only port what the real
 * app can reach" scoping, at the user's explicit request -- a library
 * capability beyond what the live application exposes, not a reduction
 * of some real reachable configuration.
 *
 * <p>Restricted to {@code ndeep=4} (`nord=1, npre1=1, npre2=1, nt=12,
 * ntheta=4, ntau=15`) -- there's no real default to prefer here (`ndeep`
 * is a free CLI argument even in the one real caller), and `ndeep=4` and
 * `5` cost the same to support (`nord=1` for both; only `ntau` differs),
 * so `4` was picked as the unremarkable one of the two. The weight-
 * escalation search (`nord=1, npre1=1`) is the same shape already
 * verified in {@code Osd174_91}; `npre2=1`'s second preprocessing stage
 * (`boxit90`/`fetchit90` in the original) is ported the same way {@code
 * OsdWspr} already did -- a plain {@code Map<Integer, List<int[]>>}
 * instead of Fortran's hand-rolled hash table.
 */
final class Osd128_90 {
    private static final int N = 128;
    private static final int K = 90;
    private static final int M = N - K; // 38
    private static final int NDEEP = 4;
    private static final int NT = 12;
    private static final int NTHETA = 4;
    private static final int NTAU = 15;

    private static final int[][] GEN = buildGeneratorMatrix();

    private Osd128_90() {}

    static final class Result {
        final int[] message77;
        final int[] codeword; // 128 bits
        final int nHardError; // negative (sign-flipped) if the best candidate still fails its CRC
        final double dmin;

        Result(int[] message77, int[] codeword, int nHardError, double dmin) {
            this.message77 = message77;
            this.codeword = codeword;
            this.nHardError = nHardError;
            this.dmin = dmin;
        }
    }

    /**
     * @param llr    128 log-likelihood-ratio soft bits (positive favors 1)
     * @param apmask 128 a-priori mask entries; 1 means the bit is fixed/known
     * @param ndeep  must be 4 (the only value this port's scope supports)
     */
    static Result decode(double[] llr, int[] apmask, int ndeep) {
        if (llr.length != N || apmask.length != N) {
            throw new IllegalArgumentException("llr and apmask must have length " + N);
        }
        if (ndeep != NDEEP) {
            throw new UnsupportedOperationException("ndeep=" + ndeep + " is out of this port's scope (only 4)");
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

        int[] message77 = new int[77];
        System.arraycopy(cwOriginal, 0, message77, 0, 77);
        int[] decoded90 = new int[90];
        System.arraycopy(cwOriginal, 0, decoded90, 0, 90);
        if (!checkCrc13(decoded90)) {
            nhardmin = -nhardmin;
        }

        return new Result(message77, cwOriginal, nhardmin, dmin);
    }

    /** Mirrors {@code Ldpc128_90Decoder}'s own {@code checkCrc13}: the CRC field
     * (bits 77-89, 0-indexed) is the received value, recomputed from the message. */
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
     * Builds the 90x128 systematic generator matrix: the identity part
     * trivially (column {@code irow} of row {@code irow}), the parity part
     * from {@link Ldpc128_90Tables#GENERATOR_HEX} -- each hex row spans the
     * K=90 message dimension for one fixed parity column.
     */
    private static int[][] buildGeneratorMatrix() {
        int[][] gen = new int[K][N];
        for (int irow = 0; irow < K; irow++) {
            gen[irow][irow] = 1;
        }
        String[] hexRows = Ldpc128_90Tables.GENERATOR_HEX;
        for (int i = 0; i < M; i++) {
            String hex = hexRows[i];
            for (int j = 1; j <= 23; j++) {
                int istr = Character.digit(hex.charAt(j - 1), 16);
                int ibmax = (j == 23) ? 2 : 4;
                for (int jj = 1; jj <= ibmax; jj++) {
                    int irow = (j - 1) * 4 + jj - 1; // 0-indexed
                    int bit = 4 - jj;
                    if (((istr >> bit) & 1) != 0) {
                        gen[irow][K + i] = 1;
                    }
                }
            }
        }
        return gen;
    }
}
