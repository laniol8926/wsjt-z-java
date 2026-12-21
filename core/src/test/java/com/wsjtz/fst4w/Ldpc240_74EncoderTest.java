package com.wsjtz.fst4w;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.wsjtz.fst4.Crc24;
import org.junit.jupiter.api.Test;

/**
 * Checks {@link Ldpc240_74Encoder} and {@code com.wsjtz.fst4.Crc24}
 * against real {@code encode240_74}/{@code get_crc24} output for the
 * WSPR Type 1 message "K1ABC EN37 37" (50 bits + 24-bit CRC = 74 bits).
 */
class Ldpc240_74EncoderTest {
    private static final int[] MESSAGE74 = parseBits(
            "00001001101111011110001101010100001010110010101100011001010100100011000101");

    private static final int[] CODEWORD240 = parseBits(
            "000010011011110111100011010101000010101100101011000110010101001000110001010011011001100101001000"
                    + "110110111100110111011010110110111011000011001101111010000100000010000011011111001101001010011011"
                    + "001110100001001100001001011000001000011011101010");

    @Test
    void encodesTheGoldenCodewordExactly() {
        int[] codeword = Ldpc240_74Encoder.encode(MESSAGE74);
        assertArrayEquals(CODEWORD240, codeword);
    }

    @Test
    void crc24IsZeroOverAValidMessagePlusCrc() {
        assertEquals(0, Crc24.compute(MESSAGE74, 74));
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
