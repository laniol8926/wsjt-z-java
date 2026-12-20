package com.wsjtz.fst4;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wsjtz.ft8.message.Packjt77;
import org.junit.jupiter.api.Test;

/**
 * Checks {@link Fst4Message} against the real channel symbols {@code
 * fst4sim} generated for "K1ABC W9XYZ EN37" (160 tones, printed
 * directly by the real {@code genfst4}), and the real unpack round
 * trip.
 */
class Fst4MessageTest {
    private static final int[] MESSAGE101 = parseBits(
            "01000011111000110110101011100100110100011100001110100101010111011110100001100111101010001000100111000");

    private static final int[] EXPECTED_TONES = {
        0, 1, 3, 2, 1, 0, 2, 3, 1, 0, 0, 2, 2, 3, 0, 2, 1, 3, 3, 3, 2, 3, 1, 0, 2, 1, 0, 1, 2, 0,
        0, 2, 3, 3, 1, 1, 1, 1, 2, 3, 1, 0, 3, 2, 0, 1, 2, 1, 2, 3, 3, 0, 1, 3, 1, 2, 3, 3, 3, 0,
        3, 0, 3, 1, 2, 0, 0, 0, 1, 0, 0, 2, 1, 0, 3, 1, 0, 1, 3, 2, 1, 0, 2, 3, 0, 2, 0, 2, 0, 3,
        2, 3, 2, 3, 0, 0, 1, 2, 3, 2, 1, 3, 0, 1, 2, 2, 1, 0, 0, 0, 0, 1, 0, 0, 2, 3, 1, 0, 3, 2,
        0, 1, 0, 0, 2, 2, 0, 3, 0, 2, 1, 2, 3, 0, 3, 1, 2, 2, 1, 1, 2, 3, 2, 3, 0, 1, 2, 1, 3, 0,
        2, 2, 0, 1, 3, 2, 1, 0, 2, 3
    };

    @Test
    void regeneratesTheRealChannelSymbols() {
        int[] tones = Fst4Message.tonesFromMessage101(MESSAGE101);
        assertArrayEquals(EXPECTED_TONES, tones);
    }

    @Test
    void unpacksToTheOriginalMessage() {
        Packjt77.UnpackResult result = Fst4Message.unpack(MESSAGE101, new Packjt77());
        assertTrue(result.success);
        assertEquals("K1ABC W9XYZ EN37", result.message);
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
