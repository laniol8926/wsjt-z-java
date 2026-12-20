package com.wsjtz.q65;

/**
 * Extracts one sync candidate's 63 data-symbol energy blocks from the
 * full symbol power spectrum, ported from {@code q65_s1_to_s3} in {@code
 * q65.f90}, followed by birdie removal ({@code q65_bzap}).
 */
final class Q65S1ToS3 {
    private Q65S1ToS3() {}

    private static final int NBZAP = 15;

    /**
     * @param s1 full symbol power spectrum, s1[bin][timestep] (0-indexed)
     * @param i0 target frequency bin (round(nfqso/df))
     * @param ipk frequency offset found by {@link Q65Sync}
     * @param jpk time-lag offset found by {@link Q65Sync} (in dtstep units)
     * @param j0 nominal start-signal time index
     * @param ll nBinsPerSymbol = M*(2+nBinsPerTone)
     * @param modeQ65 tone-spacing multiplier (1,2,4,8,16 for submode A-E)
     * @return energies[symbol * ll + bin], length N_EXT(63) * ll, or null
     *     if the candidate's frequency window falls outside the spectrum
     */
    static float[] convert(float[][] s1, int iz, int jz, int i0, int ipk, int jpk, int j0, int ll, int modeQ65) {
        int i1 = i0 + ipk - 64 + modeQ65;
        int i2 = i1 + ll - 1;
        float[] energies = new float[QraCode.N_EXT * ll];
        if (i1 < 1 || i2 > iz) {
            return null;
        }

        int j = j0 + jpk - 7;
        int n = 0;
        for (int k = 1; k <= 85; k++) {
            j += 8;
            if (isSyncTone(k)) {
                continue;
            }
            n++;
            if (j >= 1 && j <= jz) {
                for (int bin = 0; bin < ll; bin++) {
                    energies[(n - 1) * ll + bin] = s1[i1 - 1 + bin][j - 1];
                }
            }
        }

        bzap(energies, ll);
        return energies;
    }

    private static boolean isSyncTone(int k) {
        for (int s : Q65Sync.ISYNC) {
            if (s == k) {
                return true;
            }
        }
        return false;
    }

    /** Ported from {@code q65_bzap}: flattens any bin that's the per-symbol peak too often. */
    private static void bzap(float[] energies, int ll) {
        int[] hist = new int[ll];
        for (int sym = 0; sym < QraCode.N_EXT; sym++) {
            int peak = 0;
            float peakVal = energies[sym * ll];
            for (int bin = 1; bin < ll; bin++) {
                float v = energies[sym * ll + bin];
                if (v > peakVal) {
                    peakVal = v;
                    peak = bin;
                }
            }
            hist[peak]++;
        }
        int maxHist = 0;
        for (int h : hist) {
            if (h > maxHist) {
                maxHist = h;
            }
        }
        if (maxHist > NBZAP) {
            for (int bin = 0; bin < ll; bin++) {
                if (hist[bin] > NBZAP) {
                    for (int sym = 0; sym < QraCode.N_EXT; sym++) {
                        energies[sym * ll + bin] = 1.0f;
                    }
                }
            }
        }
    }
}
