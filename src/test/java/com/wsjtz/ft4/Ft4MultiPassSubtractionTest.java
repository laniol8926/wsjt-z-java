package com.wsjtz.ft4;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Capstone for phase 13's multi-pass/subtraction restructuring: two real
 * FT4 signals ("K1ABC W9XYZ EN37" at dt=0.1s and "K1ABC W9XYZ RR73" at
 * dt=0.45s), both at 1500 Hz, planted in one buffer. Confirmed directly
 * against a real {@code ft4_decode} run (instrumented to print which
 * {@code isp} pass found each decode) that the second message is found
 * <b>only</b> in {@code isp=2} -- {@code getcandidates4} reports one
 * ~1500 Hz candidate in pass 1, {@link Ft4CandidateDecoder} decodes
 * whichever of the two signals its 3-segment DT search locks onto first
 * and subtracts it via {@link SubtractFt4}, and only then does a second
 * pass's candidate search (on the now-one-signal-reduced buffer) find and
 * decode the other one. Without the phase-13 restructuring (a single
 * pass, no subtraction), only one of the two messages would ever be
 * recovered from this buffer.
 */
class Ft4MultiPassSubtractionTest {
    private static final int[] ITONE1 = {
        0, 1, 3, 2, 1, 0, 0, 2, 2, 3, 0, 2, 1, 3, 3, 3, 2, 3, 1, 0, 2, 1, 0, 1, 2, 0, 0, 2, 3, 3,
        1, 1, 1, 1, 0, 2, 3, 1, 2, 1, 2, 3, 3, 0, 1, 3, 0, 0, 0, 0, 1, 3, 2, 3, 1, 3, 1, 1, 1, 0,
        2, 3, 1, 1, 1, 1, 2, 3, 1, 0, 0, 2, 1, 0, 1, 0, 1, 2, 2, 3, 3, 2, 1, 0, 2, 3, 0, 2, 3, 0,
        3, 2, 1, 0, 2, 0, 1, 1, 0, 3, 2, 0, 1
    };
    private static final int[] ITONE2 = {
        0, 1, 3, 2, 1, 0, 0, 2, 2, 3, 0, 2, 1, 3, 3, 3, 2, 3, 1, 0, 2, 1, 0, 1, 2, 0, 0, 2, 3, 3,
        1, 1, 1, 1, 0, 2, 3, 0, 3, 3, 0, 3, 0, 2, 1, 3, 1, 2, 2, 2, 3, 2, 1, 2, 0, 1, 3, 0, 1, 2,
        3, 2, 1, 1, 1, 1, 2, 3, 1, 0, 2, 3, 3, 1, 0, 0, 3, 3, 0, 3, 2, 2, 2, 2, 3, 1, 0, 3, 2, 0,
        3, 1, 1, 2, 3, 1, 0, 2, 1, 3, 2, 0, 1
    };

    @Test
    void recoversBothOverlappingSignalsAcrossTwoPasses() {
        double[] dd = new double[Ft4Params.NMAX];
        plant(dd, ITONE1, 1500.0, 7200);
        plant(dd, ITONE2, 1500.0, 11400);

        List<Ft4BatchDecoder.Decode> decodes = Ft4BatchDecoder.decode(dd, 300, 3000, 1.2, 1500, 100);

        assertEquals(2, decodes.size());
        List<String> messages = decodes.stream().map(d -> d.message).toList();
        assertTrue(messages.contains("K1ABC W9XYZ EN37"), messages.toString());
        assertTrue(messages.contains("K1ABC W9XYZ RR73"), messages.toString());
    }

    private static void plant(double[] dd, int[] itone, double f0, int istart) {
        double[][] wave = Ft4Wave.genFt4Wave(itone, Ft4Params.NSPS, 12000.0, f0);
        for (int i = 0; i < wave[1].length; i++) {
            int pos = istart + i;
            if (pos >= 0 && pos < dd.length) {
                dd[pos] += wave[1][i] * 1000.0;
            }
        }
    }
}
