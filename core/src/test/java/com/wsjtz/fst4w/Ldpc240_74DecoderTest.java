package com.wsjtz.fst4w;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Round-trip check for {@link Ldpc240_74Decoder} against the real
 * encoded codeword from {@link Ldpc240_74EncoderTest} (itself verified
 * against real compiled {@code encode240_74} output).
 *
 * <p>As with every LDPC decoder test since MSK144, "corrupted" bits here
 * are soft/low-confidence (uncertain), not full-confidence-but-wrong.
 */
class Ldpc240_74DecoderTest {
    private static final int[] MESSAGE74 = parseBits(
            "00001001101111011110001101010100001010110010101100011001010100100011000101");

    private static final int[] CODEWORD240 = parseBits(
            "000010011011110111100011010101000010101100101011000110010101001000110001010011011001100101001000"
                    + "110110111100110111011010110110111011000011001101111010000100000010000011011111001101001010011011"
                    + "001110100001001100001001011000001000011011101010");

    @Test
    void decodesACleanCodewordExactly() {
        double[] llr = toLlr(CODEWORD240, 10.0);
        int[] apmask = new int[240];
        Ldpc240_74Decoder.Result result = Ldpc240_74Decoder.decode(llr, apmask);
        assertTrue(result.success);
        assertArrayEquals(MESSAGE74, result.message74);
    }

    @Test
    void correctsInjectedErrors() {
        double[] llr = toLlr(CODEWORD240, 10.0);
        int[] weakWrongPositions = {5, 40, 90, 150, 200};
        for (int p : weakWrongPositions) {
            llr[p] = -llr[p] * 0.1;
        }
        int[] apmask = new int[240];
        Ldpc240_74Decoder.Result result = Ldpc240_74Decoder.decode(llr, apmask);
        assertTrue(result.success, "expected a corrected decode");
        assertArrayEquals(MESSAGE74, result.message74);
    }

    @Test
    void reportsFailureWhenUncorrectable() {
        double[] llr = new double[240];
        java.util.Random random = new java.util.Random(42);
        for (int i = 0; i < 240; i++) {
            llr[i] = random.nextGaussian();
        }
        int[] apmask = new int[240];
        Ldpc240_74Decoder.Result result = Ldpc240_74Decoder.decode(llr, apmask);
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
