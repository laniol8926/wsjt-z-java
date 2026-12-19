package com.wsjtz.ft8.ldpc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Verifies the Java LDPC(174,91) encoder/decoder against real golden vectors
 * captured by compiling and running WSJT-Z's actual Fortran
 * encode174_91/decode174_91 (via gfortran, linked against the real
 * generator/parity tables) -- not hand-derived expected values. See
 * docs note in the fixture file header for how it was generated.
 */
class Ldpc174_91RoundTripTest {

    private static final int[] MESSAGE77;
    private static final int[] CODEWORD;
    private static final int[] MESSAGE91_EXPECTED;
    private static final int[] MESSAGE77_B;
    private static final int[] CODEWORD_B;
    private static final int[] MESSAGE91_EXPECTED_B;

    static {
        List<String> lines = readFixtureLines();
        MESSAGE77 = parseBits(lines.get(1));
        CODEWORD = parseBits(lines.get(3));
        MESSAGE91_EXPECTED = parseBits(lines.get(11));
        MESSAGE77_B = parseBits(lines.get(26));
        CODEWORD_B = parseBits(lines.get(28));
        MESSAGE91_EXPECTED_B = parseBits(lines.get(33));
    }

    @Test
    void encoderReproducesTheRealCodewordBitForBit() {
        int[] codeword = Ldpc174_91Encoder.encode(MESSAGE77);
        assertArrayEquals(CODEWORD, codeword);
    }

    @Test
    void cleanChannelDecodesExactlyLikeTheRealDecoder() {
        double[] llr = llrFromCodeword(CODEWORD, 4.0);
        Ldpc174_91Decoder.Result result = Ldpc174_91Decoder.decode(llr, new int[174]);

        assertTrue(result.success);
        assertEquals(0, result.nHardError);
        assertArrayEquals(MESSAGE91_EXPECTED, result.message91);
        assertArrayEquals(CODEWORD, result.codeword);
    }

    @Test
    void eightBitErrorsStillDecodeCorrectly() {
        double[] llr = llrFromCodeword(CODEWORD, 4.0);
        for (int i = 0; i < 174; i += 22) {
            llr[i] = -llr[i];
        }
        Ldpc174_91Decoder.Result result = Ldpc174_91Decoder.decode(llr, new int[174]);

        assertTrue(result.success);
        assertEquals(8, result.nHardError);
        assertArrayEquals(MESSAGE91_EXPECTED, result.message91);
        assertArrayEquals(CODEWORD, result.codeword);
    }

    @Test
    void heavyCorruptionCorrectlyFailsRatherThanGuessingWrong() {
        double[] llr = llrFromCodeword(CODEWORD, 0.3);
        for (int i = 0; i < 174; i += 2) {
            llr[i] = -llr[i];
        }
        Ldpc174_91Decoder.Result result = Ldpc174_91Decoder.decode(llr, new int[174]);

        assertFalse(result.success);
        assertEquals(-1, result.nHardError);
    }

    @Test
    void secondIndependentMessageRoundTripsCorrectly() {
        int[] codeword = Ldpc174_91Encoder.encode(MESSAGE77_B);
        assertArrayEquals(CODEWORD_B, codeword);

        double[] llr = llrFromCodeword(CODEWORD_B, 3.5);
        for (int i = 4; i < 174; i += 17) {
            llr[i] = -llr[i];
        }
        Ldpc174_91Decoder.Result result = Ldpc174_91Decoder.decode(llr, new int[174]);

        assertTrue(result.success);
        assertEquals(10, result.nHardError);
        assertArrayEquals(MESSAGE91_EXPECTED_B, result.message91);
        assertArrayEquals(CODEWORD_B, result.codeword);
    }

    private static double[] llrFromCodeword(int[] codeword, double scale) {
        double[] llr = new double[codeword.length];
        for (int i = 0; i < codeword.length; i++) {
            llr[i] = scale * (2.0 * codeword[i] - 1.0);
        }
        return llr;
    }

    private static int[] parseBits(String line) {
        int[] bits = new int[line.length()];
        for (int i = 0; i < line.length(); i++) {
            bits[i] = line.charAt(i) - '0';
        }
        return bits;
    }

    private static List<String> readFixtureLines() {
        try (InputStream in = Ldpc174_91RoundTripTest.class
                .getResourceAsStream("/ldpc174_91_golden.txt")) {
            if (in == null) {
                throw new IllegalStateException("missing test resource ldpc174_91_golden.txt");
            }
            return java.util.Arrays.asList(
                    new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
