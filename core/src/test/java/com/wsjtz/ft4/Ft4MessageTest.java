package com.wsjtz.ft4;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link Ft4Message#tonesFromMessage77} against real compiled
 * {@code get_ft4_tones_from_77bits} output for a synthetic 77-bit message
 * (just test data; the entry point's logic doesn't depend on the message's
 * semantics, only its bits).
 */
class Ft4MessageTest {
    private static final int[] MESSAGE77 =
            parseBits("01110110000001110101000011111011100111101111111000011000011101110001000001000");

    private static final int[] EXPECTED_TONES = {
        0, 1, 3, 2, 0, 2, 2, 0, 1, 1, 3, 1, 2, 1, 3, 1, 1, 0, 2, 2, 0, 3, 2, 3, 1, 2, 1, 0, 1, 3,
        0, 1, 0, 1, 0, 2, 3, 3, 0, 3, 3, 3, 2, 3, 1, 3, 3, 0, 3, 1, 1, 2, 3, 2, 3, 2, 3, 3, 2, 0,
        1, 2, 2, 0, 2, 0, 2, 3, 1, 0, 1, 1, 3, 2, 2, 2, 0, 1, 1, 0, 0, 2, 0, 1, 1, 1, 1, 0, 1, 3,
        1, 1, 1, 0, 3, 0, 1, 3, 0, 3, 2, 0, 1
    };

    @Test
    void regeneratesTheRealChannelTones() {
        int[] tones = Ft4Message.tonesFromMessage77(MESSAGE77);
        assertArrayEquals(EXPECTED_TONES, tones);
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
