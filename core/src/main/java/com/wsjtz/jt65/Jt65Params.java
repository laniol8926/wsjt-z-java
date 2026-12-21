package com.wsjtz.jt65;

/** JT65 constants, from {@code lib/jt65_mod.f90}, {@code lib/jt65_decode.f90},
 * and the literal 126-bit pseudo-random sync pattern defined in
 * {@code lib/setup65.f90}/{@code lib/ccf2.f90}. */
final class Jt65Params {
    private Jt65Params() {}

    static final int NFFT = 8192;
    static final int NSZ = 3413; // NFFT*5000/12000, symbol-spectrum frequency bins
    static final int NSYM = 126; // sync+data channel symbols (63 data, 63 sync/ref)
    static final int ND = 63; // data symbols after removing sync/ref interleave
    static final double DF = 12000.0 / NFFT; // 1.465 Hz

    /** The 126-bit pseudo-random sync pattern (1=sync/reference symbol,
     * 0=data symbol). Odd positions carry data; see {@code setup65.f90}. */
    static final int[] NPRC = {
        1, 0, 0, 1, 1, 0, 0, 0, 1, 1, 1, 1, 1, 1, 0, 1, 0, 1, 0, 0,
        0, 1, 0, 1, 1, 0, 0, 1, 0, 0, 0, 1, 1, 1, 0, 0, 1, 1, 1, 1,
        0, 1, 1, 0, 1, 1, 1, 1, 0, 0, 0, 1, 1, 0, 1, 0, 1, 0, 1, 1,
        0, 0, 1, 1, 0, 1, 0, 1, 0, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1,
        1, 0, 0, 0, 0, 0, 0, 0, 1, 1, 0, 1, 0, 0, 1, 0, 1, 1, 0, 1,
        0, 1, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 1, 1,
        1, 1, 1, 1, 1, 1
    };

    /** {@code pr(i) = 2*nprc(i)-1}: the sync pattern as +/-1, 1-indexed-style
     * (index 0 unused), as used directly by {@code xcor.f90}. */
    static final double[] PR = buildPr();

    private static double[] buildPr() {
        double[] pr = new double[NSYM + 1];
        for (int i = 1; i <= NSYM; i++) {
            pr[i] = 2 * NPRC[i - 1] - 1;
        }
        return pr;
    }

    /** {@code mdat}/{@code mdat2} from {@code lib/setup65.f90}: the 1-indexed
     * symbol positions (1..126) of the 63 data symbols, in order -- {@code
     * MDAT} where {@code nprc==0}, {@code MDAT2} the complementary set
     * ({@code nprc==1}), used when the sync correlation's polarity is
     * flipped. 1-indexed-style, index 0 unused. ({@code mref}/{@code
     * mref2}, the coherent reference-symbol positions setup65 also
     * computes, aren't used by anything in this phase's scope.) */
    static final int[] MDAT = buildDataPositions(0);
    static final int[] MDAT2 = buildDataPositions(1);

    private static int[] buildDataPositions(int wantValue) {
        int[] mdat = new int[ND + 1];
        int k = 0;
        for (int i = 1; i <= NSYM; i++) {
            if (NPRC[i - 1] == wantValue) {
                k++;
                mdat[k] = i;
            }
        }
        return mdat;
    }
}
