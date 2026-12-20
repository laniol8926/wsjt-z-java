package com.wsjtz.fst4;

/**
 * Constants from {@code fst4_params.f90} plus this phase's chosen
 * {@code ntrperiod=15}-specific derived values from {@code
 * fst4_decode.f90}. Public: {@code com.wsjtz.fst4w} (FST4W, FST4's
 * WSPR-like sibling mode) reuses these -- and the DSP classes they
 * parameterize -- unmodified, since only the LDPC code and message
 * format differ between the two modes.
 */
public final class Fst4Params {
    private Fst4Params() {}

    public static final int KK = 77; // information bits (before CRC24)
    public static final int ND = 120; // data symbols
    public static final int NS = 40; // sync symbols (five 8-symbol Costas arrays)
    public static final int NN = NS + ND; // total channel symbols (160)

    // ntrperiod=15-specific (this phase's single fixed configuration).
    public static final int NSPS = 720;
    public static final int NMAX = 15 * 12000;
    public static final int NDOWN = 18;
    public static final int NFFT1 = (NMAX / NDOWN) * NDOWN; // 180000, exact for ntrperiod=15
    public static final int NFFT2 = NFFT1 / NDOWN; // 10000
    public static final int NSS = NSPS / NDOWN; // 40
    public static final double MINSYNC = 1.15;
    public static final double FS = 12000.0;
    public static final double FS2 = FS / NDOWN;
    public static final double BAUD = FS / NSPS;
    public static final double SIGBW = 4.0 * BAUD;
}
