package com.wsjtz.ft4;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wsjtz.ft8.ldpc.Ldpc174_91Decoder;
import org.junit.jupiter.api.Test;

/**
 * Checks that {@code com.wsjtz.ft8.ldpc.Ldpc174_91Decoder}'s hybrid bp+OSD
 * path -- already verified generically in phase 12 -- also recovers a
 * message under FT4-realistic LLR magnitudes, confirming phase 13's wiring
 * choice (reusing the identical decoder with FT4's own {@code maxOsd}
 * values) is sound.
 *
 * <p>{@code LLR} is a <b>real</b> {@code llra} array extracted (via an
 * instrumented copy of {@code ft4_decode.f90}) from an actual {@code
 * ft4_decode} run that decoded "K1ABC W9XYZ EN37" cleanly, with 3 bit
 * positions (28, 88, 166, 1-indexed) then confidently flipped (same
 * recipe phase 12 established: a pure-noise search never produced a case
 * where bp failed and OSD succeeded, so a few confidently-wrong bits are
 * injected against the otherwise-real, high-confidence background). Fed
 * through the real compiled {@code decode174_91}, this reproducibly makes
 * bp fail ({@code nharderror=-1}) while the hybrid call ({@code
 * maxosd=2,norder=2} -- {@link Ft4CandidateDecoder}'s own values) recovers
 * the original message exactly ({@code nharderror=3}).
 */
class Ft4HybridOsdTest {
    private static final int[] MESSAGE91 = parseBits(
            "0100001111100011011010101110010011010001110000111010010101011101111010000"
                    + "110000000000110111");

    private static final double[] LLR = {
        -3.0544, 3.0358, -2.8978, -2.8978, -2.9402, -2.9680, 2.5490, 2.6734,
        3.0442, 2.9306, 2.6159, -2.5675, -2.4515, -2.4515, 3.0598, 2.9625,
        -2.8944, 3.0655, 2.8526, -2.7973, 3.0629, -3.0489, 3.1576, -3.1765,
        2.8480, 2.5947, 2.7427, 4.0000, -2.7444, 2.7592, -2.8474, -2.7724,
        2.6746, 2.6746, -2.9324, 2.9004, -2.3949, -2.3949, -2.9300, 2.9715,
        2.8309, 2.8763, -2.8835, -2.5968, -2.6504, -2.6504, 2.9656, 2.8897,
        3.1067, -3.1902, 2.9906, -2.9744, -2.8168, 2.7884, -3.1323, 3.0699,
        -3.2262, 3.1811, -2.7125, 2.7144, 2.7770, 2.8776, -3.0554, 3.0554,
        2.9409, 2.9409, 2.9203, -3.0246, 2.9156, -2.9156, -2.7603, -2.8413,
        -2.6711, 2.6972, 2.6437, -2.7109, -2.4797, -2.6912, -3.0605, -3.0186,
        -2.8141, -2.8687, -2.9463, -2.9463, -2.8395, 2.8395, 2.7864, 4.0000,
        2.8914, 2.7951, 3.1281, -3.1227, -2.8853, 2.8695, 2.8395, -2.8395,
        -2.8163, 2.8163, -2.6230, 2.6230, -2.9847, 2.9371, -3.0441, -3.0908,
        2.6968, 2.6896, 3.0181, -2.9835, -2.7780, 2.7780, -2.9814, 2.9601,
        -2.9718, 2.8983, -3.1414, 3.1221, -2.7586, -2.8758, 2.8407, 2.7209,
        -2.8227, 2.8227, -2.7569, -2.7569, -3.0372, 3.1507, -2.9061, -2.9137,
        -2.8054, 2.8054, 2.6076, 2.6076, 2.9126, 2.9126, 2.7898, -2.8167,
        2.9933, -2.9933, 3.1318, 3.1107, -2.8431, 2.8493, -2.5259, -2.5259,
        2.7211, 2.6899, 2.4717, -2.5020, -2.2829, -2.2829, 2.5037, 2.8943,
        2.7173, -2.9050, -2.3499, -2.3499, 2.5037, -2.5271, 2.8279, 2.8279,
        -3.0977, 3.0652, -2.6304, -2.6304, 2.6283, -4.0000, -2.5476, -2.5476,
        -2.9931, 2.9814, -2.7884, 2.7884, -2.6573, -2.7026,
    };

    @Test
    void bpAloneFailsOnThisRealLlr() {
        Ldpc174_91Decoder.Result result = Ldpc174_91Decoder.decode(LLR, new int[174]);
        assertFalse(result.success);
    }

    @Test
    void hybridBpPlusOsdRecoversTheMessage() {
        Ldpc174_91Decoder.Result result = Ldpc174_91Decoder.decode(LLR, new int[174], 2, 2);
        assertTrue(result.success);
        assertEquals(3, result.nHardError);
        assertArrayEquals(MESSAGE91, result.message91);
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
