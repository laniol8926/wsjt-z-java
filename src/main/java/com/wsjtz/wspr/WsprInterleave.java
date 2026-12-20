package com.wsjtz.wspr;

/**
 * Port of {@code deinterleave} (from {@code lib/wsprd/wsprd_utils.c}) /
 * {@code inter_wspr.f90}: a bit-reversal permutation of the 162 channel
 * symbols. Implemented here as a direct 8-bit bit-reversal (building the
 * same permutation table {@code inter_wspr.f90} computes explicitly)
 * rather than porting {@code wsprd_utils.c}'s bit-trick one-liner --- same
 * algorithm, clearer Java.
 */
final class WsprInterleave {
    private static final int[] PERM = buildPermutation();

    private WsprInterleave() {}

    private static int[] buildPermutation() {
        int[] perm = new int[WsprParams.NN];
        int k = 0;
        for (int i = 0; i <= 255; i++) {
            int n = 0;
            int ii = i;
            for (int j = 0; j < 8; j++) {
                n = n + n;
                if ((ii & 1) != 0) {
                    n++;
                }
                ii = ii / 2;
            }
            if (n <= 161) {
                perm[k] = n;
                k++;
            }
        }
        return perm;
    }

    /** Deinterleaves {@code sym} in place (162 symbols). */
    static void deinterleave(int[] sym) {
        int[] tmp = new int[WsprParams.NN];
        for (int i = 0; i < WsprParams.NN; i++) {
            tmp[i] = sym[PERM[i]];
        }
        System.arraycopy(tmp, 0, sym, 0, WsprParams.NN);
    }
}
