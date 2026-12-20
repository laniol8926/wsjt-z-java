package com.wsjtz.msk144;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link Ldpc128_90Decoder#decodeWithOsd} against the same real
 * signal {@link Osd128_90Test} verifies at the {@code Osd128_90} level
 * alone: plain {@link Ldpc128_90Decoder#decode} fails on this LLR vector
 * exactly as the real {@code bpdecode128_90} does, and the hybrid call
 * recovers the message via OSD -- the same {@code bpdecode128_90}-then-
 * {@code osd128_90} sequence {@code ldpcsim128_90.f90} uses (the only real
 * precedent for this combination, since neither MSK144's nor FT2's own
 * real decode path ever reaches OSD -- see the class doc comment on
 * {@link Ldpc128_90Decoder}).
 */
class Ldpc128_90HybridDecodeTest {
    private static final int[] MESSAGE77 = parseBits(
            "10101011001110111010011100000011100101101101010010111011111011011101110000111");

    private static final double[] LLR = {
        1.6931, -1.7748, 1.7447, -1.6004, 1.2855, -1.9390, 1.8308, 1.6675,
        -1.5284, -1.6616, 1.6013, 1.7395, 1.3266, -1.5766, 1.4184, 1.3202,
        1.4319, -1.6015, 1.9024, -1.4499, -1.4381, 1.6868, 1.3694, 1.5678,
        -1.4956, -1.4782, 3.0000, -1.4160, -1.2685, -1.3376, 1.9222, 1.4571,
        1.6798, -1.7842, -1.3973, 1.4283, -1.2376, 1.8218, 1.8092, -1.4204,
        1.6484, 1.7089, -1.4697, 1.6604, -1.5991, 1.7477, -1.1697, -1.5100,
        1.4794, -1.5855, 1.8278, 1.7250, 1.4120, -1.4246, 1.8026, 1.5957,
        1.5994, 1.4465, 1.5019, -1.5988, 1.5523, 1.5449, -1.5567, 1.5080,
        1.6531, 1.7926, -1.7562, 1.8206, 1.9248, 1.7352, -1.4495, -1.8726,
        -1.5270, -1.8612, 1.8366, 1.6671, 1.3958, -1.7778, 1.4143, 1.7033,
        -1.5981, 1.6232, -1.5406, -1.8360, -1.3646, 1.3838, -1.3646, -1.9193,
        -1.7274, 1.7466, -1.5914, 1.2526, 2.0114, -1.4547, 1.4830, 1.8951,
        -1.5954, -1.4420, -1.7340, 1.4198, -1.1280, -1.4897, 1.6104, -1.6816,
        -1.2890, 1.7239, -1.7008, -1.5619, 1.5806, 1.6872, -1.3993, -1.9263,
        -1.9800, 1.4316, -1.8052, 1.4651, 1.3671, 1.6127, -2.0297, 3.0000,
        -1.7984, 1.9579, -1.4270, -1.8644, -1.8580, -1.5379, 1.5499, 1.2824,
    };

    @Test
    void bpAloneFailsOnThisSignal() {
        Ldpc128_90Decoder.Result result = Ldpc128_90Decoder.decode(LLR, new int[128], 30);
        assertFalse(result.success);
    }

    @Test
    void hybridBpPlusOsdRecoversTheMessage() {
        Ldpc128_90Decoder.Result result = Ldpc128_90Decoder.decodeWithOsd(LLR, new int[128], 30);
        assertTrue(result.success);
        assertEquals(2, result.nHardError);
        assertArrayEquals(MESSAGE77, result.message77);
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
