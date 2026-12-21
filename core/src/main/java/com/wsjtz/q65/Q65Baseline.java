package com.wsjtz.q65;

import com.wsjtz.ft8.decode.SpectrumBaseline;

/**
 * Baseline-normalizes and fast-AGC-clips the symbol power spectrum
 * before sync search, ported from the normalization block in {@code
 * q65_dec0} (in {@code q65.f90}, right after {@code q65_symspec}).
 *
 * <p>Note: the original's percentile sample count is {@code
 * ii2-ii1+1*jz}, which by Fortran operator precedence is {@code
 * (ii2-ii1) + jz}, not {@code (ii2-ii1+1)*jz} (the full slice size) --
 * almost certainly an unintended quirk in the original, but reproduced
 * exactly here since it affects which samples the percentile actually
 * sees and so the exact baseline value.
 */
final class Q65Baseline {
    private Q65Baseline() {}

    /** Normalizes {@code s1} in place. */
    static void normalize(float[][] s1, int iz, int jz, int i0, int ll) {
        int ii1 = Math.max(1, i0 - 64);
        int ii2 = i0 - 65 + ll;
        int count = (ii2 - ii1) + jz;

        double[] slice = new double[count];
        int idx = 0;
        outer:
        for (int j = 1; j <= jz && idx < count; j++) {
            for (int i = ii1; i <= ii2; i++) {
                if (idx >= count) {
                    break outer;
                }
                slice[idx++] = s1[i - 1][j - 1];
            }
        }
        double base = SpectrumBaseline.percentile(slice, 45);

        for (int i = 0; i < iz; i++) {
            for (int j = 0; j < jz; j++) {
                s1[i][j] /= base;
            }
        }

        double s1max = 20.0;
        for (int j = 1; j <= jz; j++) {
            double smax = 0;
            for (int i = ii1; i <= ii2; i++) {
                if (s1[i - 1][j - 1] > smax) {
                    smax = s1[i - 1][j - 1];
                }
            }
            if (smax > s1max) {
                double scale = s1max / smax;
                for (int i = ii1; i <= ii2; i++) {
                    s1[i - 1][j - 1] *= scale;
                }
            }
        }
    }
}
