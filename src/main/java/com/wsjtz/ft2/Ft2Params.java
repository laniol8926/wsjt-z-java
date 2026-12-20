package com.wsjtz.ft2;

/** Constants from {@code lib/ft2/ft2_params.f90}. */
final class Ft2Params {
    private Ft2Params() {}

    static final int KK = 90; // information bits (77 + CRC13)
    static final int ND = 128; // data symbols
    static final int NS = 16; // sync symbols
    static final int NN = NS + ND; // total channel symbols (144)
    static final int NSPS = 160; // samples per symbol at 12000 Sa/s
    static final int NZ = NSPS * NN; // samples in a full 1.92s waveform (23040)
    static final int NMAX = 30000; // samples in iwave (2.5*12000)
    static final int NFFT1 = 400;
    static final int NH1 = NFFT1 / 2;
    static final int NSTEP = NSPS / 4;
    static final int NHSYM = NMAX / NSTEP - 3;
    static final int NDOWN = 16;
}
