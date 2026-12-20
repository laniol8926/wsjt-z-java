package com.wsjtz.fst4;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link Ldpc240_101Encoder} and {@link Crc24} against real
 * {@code encode240_101}/{@code get_crc24} output for the message
 * "K1ABC W9XYZ EN37" (pack77'd, rvec-whitened, CRC-24 appended).
 */
class Ldpc240_101EncoderTest {
    private static final int[] MESSAGE101 = parseBits(
            "01000011111000110110101011100100110100011100001110100101010111011110100001100111101010001000100111000");

    private static final int[] CODEWORD240 = parseBits(
            "010000111110001101101010111001001101000111000011101001010101110111101000011001111010100010001001110000"
                    + "000100001101001001001100110010111011100000011110110110000111110100000000010000000011110010001101111000"
                    + "100111110101111011100001110110001111");

    @Test
    void encodesTheGoldenCodewordExactly() {
        int[] codeword = Ldpc240_101Encoder.encode(MESSAGE101);
        assertArrayEquals(CODEWORD240, codeword);
    }

    @Test
    void crc24IsZeroOverAValidMessagePlusCrc() {
        assertEquals(0, Crc24.compute(MESSAGE101, 101));
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
