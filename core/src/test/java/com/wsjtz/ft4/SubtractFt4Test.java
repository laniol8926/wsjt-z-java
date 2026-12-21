package com.wsjtz.ft4;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link SubtractFt4#subtract} against a real compiled {@code
 * subtractft4} call: a synthetic buffer with a real "K1ABC W9XYZ EN37"
 * FT4 signal planted at f0=1500 Hz, xdt=0.3s, subtracted using the real
 * decoder's own (slightly imperfect, as it always is) parameter estimate
 * for this signal (freq=1499.653, dt=0.3475 -- straight from a real {@code
 * ft4_decode} run), leaving a real partial residual rather than exact
 * cancellation -- expected, since the candidate's estimated frequency/time
 * don't exactly match the planted signal's.
 */
class SubtractFt4Test {
    private static final int[] ITONE = {
        0, 1, 3, 2, 1, 0, 0, 2, 2, 3, 0, 2, 1, 3, 3, 3, 2, 3, 1, 0, 2, 1, 0, 1, 2, 0, 0, 2, 3, 3,
        1, 1, 1, 1, 0, 2, 3, 1, 2, 1, 2, 3, 3, 0, 1, 3, 0, 0, 0, 0, 1, 3, 2, 3, 1, 3, 1, 1, 1, 0,
        2, 3, 1, 1, 1, 1, 2, 3, 1, 0, 0, 2, 1, 0, 1, 0, 1, 2, 2, 3, 3, 2, 1, 0, 2, 3, 0, 2, 3, 0,
        3, 2, 1, 0, 2, 0, 1, 1, 0, 3, 2, 0, 1
    };

    @Test
    void residualMatchesRealSubtractft4() {
        double[] dd = plantSignal();

        assertEquals(862.197876, dd[39599], 1.0, "before subtraction (near peak)");

        SubtractFt4.subtract(dd, ITONE, 1499.653, 0.3475);

        assertEquals(0.0, dd[0], 1e-6);
        assertEquals(0.0, dd[29], 1e-6);

        assertEquals(44.374779, dd[9594], 2.0, "around istart");
        assertEquals(-78.070442, dd[9599], 2.0, "around istart");
        assertEquals(-1.410485, dd[9624], 2.0, "around istart");

        assertEquals(-445.293945, dd[39589], 20.0, "around peak");
        assertEquals(438.519958, dd[39599], 20.0, "around peak");
        assertEquals(253.392334, dd[39609], 20.0, "around peak");

        assertEquals(0.0, dd[70080], 1e-6, "after frame end");
        assertEquals(0.0, dd[70099], 1e-6, "after frame end");
    }

    private static double[] plantSignal() {
        double[][] wave = Ft4Wave.genFt4Wave(ITONE, Ft4Params.NSPS, 12000.0, 1500.0);
        double[] dd = new double[Ft4Params.NMAX];
        int istart = 9600;
        for (int i = 0; i < wave[1].length; i++) {
            int pos = istart + i; // 0-indexed; matches Fortran's 1-indexed dd(istart+ii), ii=i+1
            if (pos >= 0 && pos < Ft4Params.NMAX) {
                dd[pos] = wave[1][i] * 1000.0;
            }
        }
        return dd;
    }
}
