package com.wsjtz.wspr;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Port of WSJT-Z's {@code lib/wsprd/osdwspr.f90} -- an ordered-statistics
 * decoder (OSD) for WSPR's K=32 rate-1/2 convolutional code, used as a
 * fallback when the Fano sequential decoder fails. Unlike FT8/FT4's
 * LDPC-based {@code com.wsjtz.ft8.ldpc.Osd174_91}, this generator matrix is
 * a directly-written convolutional generator (a fixed 64-bit table,
 * {@code cshift}ed by 2 for each of the 50 rows), not built from unit-
 * vector encoding, so it isn't reusable from that class -- the surrounding
 * reliability-sort/Gaussian-elimination/weight-escalation search shape is
 * the same algorithm, though, just at a different (N,K) and depth.
 *
 * <p>Restricted to {@code ndeep=4} -- the real WSJT-X GUI's own default for
 * both "Medium" and "Deepest" decode ({@code wsprd -o 4}): {@code nord=2,
 * npre1=1, npre2=1, nt=66, ntheta=22, ntau=16}. Unlike FT8/FT4's {@code
 * npre2=0} (their real call sites never need it), this depth needs the
 * original's second preprocessing stage ({@code boxit}/{@code fetchit}, a
 * hash-indexed search for column pairs matching a target parity residual)
 * -- ported here as a plain {@code Map<Integer, List<int[]>>} built once per
 * call instead of the original's hand-rolled hash table (Fortran has no
 * generic containers), reproducing the identical set of column pairs
 * considered at each step.
 */
final class OsdWspr {
    private static final int N = 162;
    private static final int K = 50;
    private static final int M = N - K; // 112
    private static final int L = 32;
    private static final int NDEEP = 4;
    private static final int NORD = 2;
    private static final int NT = 66;
    private static final int NTHETA = 22;
    private static final int NTAU = 16;

    private static final int[] GG = {
        1, 1, 0, 1, 0, 1, 0, 0, 1, 0, 0, 0, 1, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 1, 1, 1, 0, 1, 1, 0, 0, 0,
        0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 1, 1, 1, 1, 0, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 1, 1, 1, 1, 1, 1,
    };

    private static final int[][] GEN = buildGeneratorMatrix();

    private OsdWspr() {}

    static final class Result {
        final int[] codeword; // 162 bits
        final int nHardError;
        final double dmin;

        Result(int[] codeword, int nHardError, double dmin) {
            this.codeword = codeword;
            this.nHardError = nHardError;
            this.dmin = dmin;
        }
    }

    /**
     * @param ss     162 soft symbol values (e.g. {@code symbols[i]-128.0})
     * @param apmask 162 a-priori mask entries; 1 means the bit is fixed/known
     * @param ndeep  must be 4 (the only value this port's scope supports)
     */
    static Result decode(double[] ss, int[] apmask, int ndeep) {
        if (ss.length != N || apmask.length != N) {
            throw new IllegalArgumentException("ss and apmask must have length " + N);
        }
        if (ndeep != NDEEP) {
            throw new UnsupportedOperationException("ndeep=" + ndeep + " is out of this port's scope (only 4)");
        }

        double[] rx0 = new double[N];
        double[] absrx0 = new double[N];
        int[] hdec0 = new int[N];
        for (int i = 0; i < N; i++) {
            rx0[i] = ss[i] / 127.0;
            absrx0[i] = Math.abs(rx0[i]);
            hdec0[i] = rx0[i] >= 0 ? 1 : 0;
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

        for (int iorder = 1; iorder <= NORD; iorder++) {
            int[] misub = new int[K];
            for (int i = K - iorder; i < K; i++) {
                misub[i] = 1;
            }
            int iflag = K - iorder;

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

                iflag = nextPattern(misub, iorder);
            }
        }

        // npre2=1: a second preprocessing stage reaching weight-(nord+2)
        // patterns via an indexed pair search instead of brute force.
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
        for (int i = K - NORD; i < K; i++) {
            misub2[i] = 1;
        }
        int iflag2 = K - NORD;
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
                    if (weight < NORD + 1 + 1 || apConflict) {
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

            iflag2 = nextPattern(misub2, NORD);
        }

        int[] cwOriginal = new int[N];
        for (int n = 0; n < N; n++) {
            cwOriginal[indices[n]] = cw[n];
        }

        return new Result(cwOriginal, nhardmin, dmin);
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

    /** Port of {@code nextpat}: generates the next weight-{@code iorder}
     * error pattern in {@code mi}, returning the 0-indexed position of its
     * lowest-index set bit, or -1 when patterns of this weight are exhausted. */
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
     * Builds the 50x162 convolutional generator matrix: row 0 is the fixed
     * {@code gg} table in columns 0-63 (zero elsewhere), each later row is
     * the previous row right-shifted (circularly) by 2 columns.
     */
    private static int[][] buildGeneratorMatrix() {
        int[][] gen = new int[K][N];
        System.arraycopy(GG, 0, gen[0], 0, 2 * L);
        for (int i = 1; i < K; i++) {
            gen[i] = cshift(gen[i - 1], -2);
        }
        return gen;
    }

    private static int[] cshift(int[] a, int shift) {
        int n = a.length;
        int[] result = new int[n];
        for (int i = 0; i < n; i++) {
            result[i] = a[((i + shift) % n + n) % n];
        }
        return result;
    }
}
