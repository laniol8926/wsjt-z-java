package com.wsjtz.fst4;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Round-trip check for {@link Ldpc240_101Decoder} against the real
 * encoded codeword from {@link Ldpc240_101EncoderTest} (itself verified
 * against real compiled {@code encode240_101} output).
 *
 * <p>As with every LDPC decoder test since MSK144, "corrupted" bits here
 * are soft/low-confidence (uncertain), not full-confidence-but-wrong --
 * a handful of bits flipped at the same full confidence as every
 * correct bit is not a realistic channel condition and reliably breaks
 * convergence for a sparse code with no signal that a maximally
 * confident bit might be wrong.
 */
class Ldpc240_101DecoderTest {
    private static final int[] MESSAGE101 = parseBits(
            "01000011111000110110101011100100110100011100001110100101010111011110100001100111101010001000100111000");

    private static final int[] CODEWORD240 = parseBits(
            "010000111110001101101010111001001101000111000011101001010101110111101000011001111010100010001001110000"
                    + "000100001101001001001100110010111011100000011110110110000111110100000000010000000011110010001101111000"
                    + "100111110101111011100001110110001111");

    @Test
    void decodesACleanCodewordExactly() {
        double[] llr = toLlr(CODEWORD240, 10.0);
        int[] apmask = new int[240];
        Ldpc240_101Decoder.Result result = Ldpc240_101Decoder.decode(llr, apmask);
        assertTrue(result.success);
        assertArrayEquals(MESSAGE101, result.message101);
    }

    @Test
    void correctsInjectedErrors() {
        double[] llr = toLlr(CODEWORD240, 10.0);
        int[] weakWrongPositions = {5, 40, 90, 150, 200};
        for (int p : weakWrongPositions) {
            llr[p] = -llr[p] * 0.1;
        }
        int[] apmask = new int[240];
        Ldpc240_101Decoder.Result result = Ldpc240_101Decoder.decode(llr, apmask);
        assertTrue(result.success, "expected a corrected decode");
        assertArrayEquals(MESSAGE101, result.message101);
    }

    @Test
    void reportsFailureWhenUncorrectable() {
        double[] llr = new double[240];
        java.util.Random random = new java.util.Random(42);
        for (int i = 0; i < 240; i++) {
            llr[i] = random.nextGaussian();
        }
        int[] apmask = new int[240];
        Ldpc240_101Decoder.Result result = Ldpc240_101Decoder.decode(llr, apmask);
        assertTrue(!result.success);
    }

    private static double[] toLlr(int[] bits, double magnitude) {
        double[] llr = new double[bits.length];
        for (int i = 0; i < bits.length; i++) {
            llr[i] = bits[i] == 1 ? magnitude : -magnitude;
        }
        return llr;
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
