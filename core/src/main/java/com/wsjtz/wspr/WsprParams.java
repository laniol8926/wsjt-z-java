package com.wsjtz.wspr;

/** WSPR constants, from {@code lib/wsprd/wspr_params.f90} and the literal
 * {@code pr3} sync vector defined at the top of {@code lib/wsprd/wsprd.c}. */
public final class WsprParams {
    private WsprParams() {}

    public static final int NN = 162; // channel symbols
    public static final double FS = 375.0; // downsampled sample rate, Sa/s
    public static final double DT = 1.0 / FS;
    public static final int SPSYM = 256; // samples/symbol at FS
    public static final double DF = FS / SPSYM; // tone spacing, Hz

    /** Bin spacing of the 512-point candidate-search spectrum (distinct
     * from {@link #DF}: a different FFT, over the whole buffer, not one
     * symbol -- matches {@code wsprd.c}'s own separate {@code df} in
     * {@code main()}, {@code 375.0/256.0/2}). Used by both the candidate
     * search and the coarse (freq, time, drift) search that follows it,
     * which reuses the candidate search's spectrum directly. */
    public static final double SPECTRUM_DF = FS / 512.0;

    /** The fixed sync vector, one bit per channel symbol. */
    public static final int[] PR3 = {
        1, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 1, 1, 1, 0, 0, 0, 1, 0,
        0, 1, 0, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1,
        0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 0, 1, 1, 0, 1, 0, 0, 0, 1,
        1, 0, 1, 0, 0, 0, 0, 1, 1, 0, 1, 0, 1, 0, 1, 0, 1, 0, 0, 1,
        0, 0, 1, 0, 1, 1, 0, 0, 0, 1, 1, 0, 1, 0, 1, 0, 0, 0, 1, 0,
        0, 0, 0, 0, 1, 0, 0, 1, 0, 0, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1,
        0, 1, 0, 0, 0, 1, 1, 1, 0, 0, 0, 0, 0, 1, 0, 1, 0, 0, 1, 1,
        0, 0, 0, 0, 0, 0, 0, 1, 1, 0, 1, 0, 1, 1, 0, 0, 0, 1, 1, 0,
        0, 0
    };
}
