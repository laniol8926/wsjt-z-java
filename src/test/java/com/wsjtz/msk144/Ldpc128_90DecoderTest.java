package com.wsjtz.msk144;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Round-trip check for {@link Ldpc128_90Decoder} against a real codeword:
 * {@code pack77("K1ABC W9XYZ EN37")} then {@code encode_128_90}, run via
 * a small standalone Fortran program (the same golden-vector approach as
 * every other phase), giving a genuine 128-bit LDPC codeword to decode
 * from -- not synthesized by hand, since this project ports no LDPC(128,90)
 * encoder (decode-only scope; see the project README).
 */
class Ldpc128_90DecoderTest {
    // pack77("K1ABC W9XYZ EN37") -> 77 message bits, then encode_128_90.
    private static final int[] CODEWORD = parseBits(
            "00001001101111011110001101010000011000010100100111011100000010000101011001001"
                    + "010100101100001111101010011001111110100101110110000");

    @Test
    void decodesACleanCodewordExactly() {
        double[] llr = toLlr(CODEWORD, 10.0);
        int[] apmask = new int[128];
        Ldpc128_90Decoder.Result result = Ldpc128_90Decoder.decode(llr, apmask, 10);
        assertTrue(result.success);
        assertEqualsMessage(CODEWORD, result.message77);
    }

    @Test
    void correctsInjectedErrors() {
        // Soft-decision decoding corrects bits that are merely *uncertain*
        // in the received LLRs, not ones flipped at the same full
        // confidence as every correct bit (that's a much harder, unrealistic
        // problem for a sparse code with only 38 parity checks) -- so the
        // "errors" here are a handful of low-confidence (weak, wrong-signed)
        // LLRs, exactly what real demodulator noise produces.
        double[] llr = toLlr(CODEWORD, 10.0);
        int[] weakWrongPositions = {3, 40, 90};
        for (int p : weakWrongPositions) {
            llr[p] = -llr[p] * 0.1;
        }
        int[] apmask = new int[128];
        Ldpc128_90Decoder.Result result = Ldpc128_90Decoder.decode(llr, apmask, 10);
        assertTrue(result.success, "expected a corrected decode");
        assertEqualsMessage(CODEWORD, result.message77);
    }

    @Test
    void reportsFailureWhenUncorrectable() {
        double[] llr = new double[128];
        java.util.Random random = new java.util.Random(42);
        for (int i = 0; i < 128; i++) {
            llr[i] = random.nextGaussian();
        }
        int[] apmask = new int[128];
        Ldpc128_90Decoder.Result result = Ldpc128_90Decoder.decode(llr, apmask, 10);
        assertTrue(!result.success);
    }

    private static void assertEqualsMessage(int[] codeword, int[] message77) {
        int[] expected = new int[77];
        System.arraycopy(codeword, 0, expected, 0, 77);
        assertArrayEquals(expected, message77);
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
