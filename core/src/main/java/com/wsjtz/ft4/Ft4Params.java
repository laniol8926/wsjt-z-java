package com.wsjtz.ft4;

/** Port of WSJT-Z's {@code lib/ft4/ft4_params.f90}: the FT4 constants. */
public final class Ft4Params {
    private Ft4Params() {}

    public static final int KK = 91; // information bits (77 + CRC14)
    public static final int ND = 87; // data symbols
    public static final int NS = 16; // sync symbols
    public static final int NN = NS + ND; // sync and data symbols (103)
    public static final int NN2 = NS + ND + 2; // total channel symbols (105)
    public static final int NSPS = 576; // samples per symbol at 12000 S/s
    public static final int NZ = NSPS * NN; // sync and data samples (59328)
    public static final int NZ2 = NSPS * NN2; // total samples in shaped waveform (60480)
    public static final int NMAX = 21 * 3456; // samples in iwave (72576)
    public static final int NFFT1 = 2304;
    public static final int NH1 = NFFT1 / 2;
    public static final int NSTEP = NSPS; // coarse time-sync step size
    public static final int NHSYM = (NMAX - NFFT1) / NSTEP; // number of symbol spectra
    public static final int NDOWN = 18; // downsample factor
}
