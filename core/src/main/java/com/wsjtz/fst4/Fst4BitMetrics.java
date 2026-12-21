package com.wsjtz.fst4;

/**
 * Extracts FST4's 4-tier (1/2/4/8-symbol coherent) soft-bit metrics,
 * ported from {@code get_fst4_bitmetrics.f90}: per-symbol correlation
 * against the 4 ideal tone waveforms, a hard-decision sync-quality gate,
 * then a divide-and-conquer buildup of coherent multi-symbol
 * correlations (1-symbol pairs combine into 2-symbol, those into
 * 4-symbol, those into the full 8-symbol group) with a max-log soft-bit
 * metric extracted at each tier, gated by a second, bit-level
 * sync-quality check. Public: {@code iwspr}-independent, reused
 * unmodified by {@code com.wsjtz.fst4w} (FST4W).
 */
public final class Fst4BitMetrics {
    private Fst4BitMetrics() {}

    private static final int NN = Fst4Params.NN; // 160
    private static final int[] ISYNCWORD1 = {0, 1, 3, 2, 1, 0, 2, 3};
    private static final int[] ISYNCWORD2 = {2, 3, 1, 0, 3, 2, 0, 1};
    private static final int[] GRAYMAP = {0, 1, 3, 2};
    private static final int[] NS1_PATTERN = {0, 0, 0, 1, 1, 0, 1, 1, 0, 1, 0, 0, 1, 1, 1, 0};
    private static final int[] NS2_PATTERN = {1, 1, 1, 0, 0, 1, 0, 0, 1, 0, 1, 1, 0, 0, 0, 1};
    private static final double SCALEFAC = 2.83;

    public static final class Result {
        public final boolean badSync;
        public final double[][] bitMetrics; // [320][4], null-ish (zeros) if badSync
        public final double[][] s4; // [4][160]
        public final int nSyncQual;

        private Result(boolean badSync, double[][] bitMetrics, double[][] s4, int nSyncQual) {
            this.badSync = badSync;
            this.bitMetrics = bitMetrics;
            this.s4 = s4;
            this.nSyncQual = nSyncQual;
        }

        static Result bad() {
            return new Result(true, null, null, 0);
        }
    }

    /** @param cdRe/cdIm the 160*nss downsampled, frame-aligned complex signal (0-indexed) */
    public static Result compute(double[] cdRe, double[] cdIm, int nss) {
        double twopi = 2 * Math.PI;
        double dphi = twopi / nss;
        double[][] ciRe = new double[4][nss];
        double[][] ciIm = new double[4][nss];
        for (int itone = 0; itone < 4; itone++) {
            double dp = (itone - 1.5) * dphi;
            double phi = 0;
            for (int j = 0; j < nss; j++) {
                ciRe[itone][j] = Math.cos(phi);
                ciIm[itone][j] = Math.sin(phi);
                phi = mod(phi + dp, twopi);
            }
        }

        double[][] csRe = new double[4][NN];
        double[][] csIm = new double[4][NN];
        double[][] s4 = new double[4][NN];
        for (int k = 0; k < NN; k++) {
            int i1 = k * nss;
            for (int itone = 0; itone < 4; itone++) {
                double sumRe = 0, sumIm = 0;
                for (int j = 0; j < nss; j++) {
                    double cRe = cdRe[i1 + j], cIm = cdIm[i1 + j];
                    double rRe = ciRe[itone][j], rIm = -ciIm[itone][j]; // conj
                    sumRe += cRe * rRe - cIm * rIm;
                    sumIm += cRe * rIm + cIm * rRe;
                }
                csRe[itone][k] = sumRe;
                csIm[itone][k] = sumIm;
                double mag2 = sumRe * sumRe + sumIm * sumIm;
                s4[itone][k] = mag2;
            }
        }

        int nsync = 0;
        for (int k = 0; k < 8; k++) {
            nsync += matchesArgmax(s4, k, ISYNCWORD1[k]) ? 1 : 0;
            nsync += matchesArgmax(s4, k + 38, ISYNCWORD2[k]) ? 1 : 0;
            nsync += matchesArgmax(s4, k + 76, ISYNCWORD1[k]) ? 1 : 0;
            nsync += matchesArgmax(s4, k + 114, ISYNCWORD2[k]) ? 1 : 0;
            nsync += matchesArgmax(s4, k + 152, ISYNCWORD1[k]) ? 1 : 0;
        }
        if (nsync < 16) {
            return Result.bad();
        }

        double[][] bitmetrics = new double[2 * NN][4];

        for (int k = 0; k < NN; k += 8) {
            double[][] c1Re = new double[4][8];
            double[][] c1Im = new double[4][8];
            for (int m = 0; m < 8; m++) {
                double[] s2 = new double[4];
                for (int n = 0; n < 4; n++) {
                    int tone = GRAYMAP[n];
                    c1Re[n][m] = csRe[tone][k + m];
                    c1Im[n][m] = csIm[tone][k + m];
                    s2[n] = Math.hypot(c1Re[n][m], c1Im[n][m]);
                }
                int ipt = k * 2 + 2 * m;
                for (int ib = 0; ib <= 1; ib++) {
                    double bm = bitMetricFromMags(s2, 2, 1 - ib);
                    if (ipt + ib < 2 * NN) {
                        bitmetrics[ipt + ib][0] = bm;
                    }
                }
            }

            double[][] c2Re = new double[16][4];
            double[][] c2Im = new double[16][4];
            for (int m = 0; m < 4; m++) {
                double[] s2 = new double[16];
                for (int i = 0; i < 4; i++) {
                    for (int j = 0; j < 4; j++) {
                        int is = i * 4 + j;
                        c2Re[is][m] = c1Re[i][2 * m] - c1Re[j][2 * m + 1];
                        c2Im[is][m] = c1Im[i][2 * m] - c1Im[j][2 * m + 1];
                        s2[is] = Math.hypot(c2Re[is][m], c2Im[is][m]);
                    }
                }
                int ipt = k * 2 + 4 * m;
                for (int ib = 0; ib <= 3; ib++) {
                    double bm = bitMetricFromMags(s2, 4, 3 - ib);
                    if (ipt + ib < 2 * NN) {
                        bitmetrics[ipt + ib][1] = bm;
                    }
                }
            }

            double[][] c4Re = new double[256][2];
            double[][] c4Im = new double[256][2];
            for (int m = 0; m < 2; m++) {
                double[] s2 = new double[256];
                for (int i = 0; i < 16; i++) {
                    for (int j = 0; j < 16; j++) {
                        int is = i * 16 + j;
                        c4Re[is][m] = c2Re[i][2 * m] + c2Re[j][2 * m + 1];
                        c4Im[is][m] = c2Im[i][2 * m] + c2Im[j][2 * m + 1];
                        s2[is] = Math.hypot(c4Re[is][m], c4Im[is][m]);
                    }
                }
                int ipt = k * 2 + 8 * m;
                for (int ib = 0; ib <= 7; ib++) {
                    double bm = bitMetricFromMags(s2, 8, 7 - ib);
                    if (ipt + ib < 2 * NN) {
                        bitmetrics[ipt + ib][2] = bm;
                    }
                }
            }

            double[] s2 = new double[65536];
            for (int i = 0; i < 256; i++) {
                for (int j = 0; j < 256; j++) {
                    int is = i * 256 + j;
                    double re = c4Re[i][0] + c4Re[j][1];
                    double im = c4Im[i][0] + c4Im[j][1];
                    s2[is] = Math.hypot(re, im);
                }
            }
            int ipt = k * 2;
            for (int ib = 0; ib <= 15; ib++) {
                double bm = bitMetricFromMags(s2, 16, 15 - ib);
                if (ipt + ib < 2 * NN) {
                    bitmetrics[ipt + ib][3] = bm;
                }
            }
        }

        int[] hbits = new int[2 * NN];
        for (int i = 0; i < 2 * NN; i++) {
            hbits[i] = bitmetrics[i][0] >= 0 ? 1 : 0;
        }
        int nsyncQual = count(hbits, 0, NS1_PATTERN)
                + count(hbits, 76, NS2_PATTERN)
                + count(hbits, 152, NS1_PATTERN)
                + count(hbits, 228, NS2_PATTERN)
                + count(hbits, 304, NS1_PATTERN);
        if (nsyncQual < 46) {
            return Result.bad();
        }

        for (int tier = 0; tier < 4; tier++) {
            normalize(bitmetrics, tier);
        }
        for (int i = 0; i < 2 * NN; i++) {
            for (int tier = 0; tier < 4; tier++) {
                bitmetrics[i][tier] *= SCALEFAC;
            }
        }

        return new Result(false, bitmetrics, s4, nsyncQual);
    }

    private static boolean matchesArgmax(double[][] s4, int col, int expectedTone) {
        int best = 0;
        double bestVal = s4[0][col];
        for (int t = 1; t < 4; t++) {
            if (s4[t][col] > bestVal) {
                bestVal = s4[t][col];
                best = t;
            }
        }
        return best == expectedTone;
    }

    /** max over values with bit {@code bit} set, minus max over values with it clear. */
    private static double bitMetricFromMags(double[] mags, int numBits, int bit) {
        double max1 = 0;
        double max0 = 0;
        for (int i = 0; i < mags.length; i++) {
            boolean set = ((i >> bit) & 1) == 1;
            if (set) {
                if (mags[i] > max1) {
                    max1 = mags[i];
                }
            } else {
                if (mags[i] > max0) {
                    max0 = mags[i];
                }
            }
        }
        return max1 - max0;
    }

    private static int count(int[] hbits, int offset, int[] pattern) {
        int n = 0;
        for (int i = 0; i < pattern.length; i++) {
            if (hbits[offset + i] == pattern[i]) {
                n++;
            }
        }
        return n;
    }

    /** Ported from {@code normalizebmet}: divide by the std-dev (or rms if variance<=0). */
    private static void normalize(double[][] bitmetrics, int tier) {
        int n = bitmetrics.length;
        double sum = 0, sum2 = 0;
        for (int i = 0; i < n; i++) {
            double v = bitmetrics[i][tier];
            sum += v;
            sum2 += v * v;
        }
        double mean = sum / n;
        double mean2 = sum2 / n;
        double var = mean2 - mean * mean;
        double sigma = var > 0 ? Math.sqrt(var) : Math.sqrt(mean2);
        for (int i = 0; i < n; i++) {
            bitmetrics[i][tier] /= sigma;
        }
    }

    private static double mod(double a, double m) {
        double r = a % m;
        return r < 0 ? r + m : r;
    }
}
