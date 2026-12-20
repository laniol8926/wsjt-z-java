package com.wsjtz.fst4w;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link Fst4wMessage} against the real channel symbols {@code
 * fst4sim}/{@code genfst4} generated for "K1ABC EN37 37" (160 tones,
 * printed directly by the real {@code genfst4} with {@code wspr_hint=T}),
 * and the real unpack result.
 */
class Fst4wMessageTest {
    private static final int[] MESSAGE74 = parseBits(
            "00001001101111011110001101010100001010110010101100011001010100100011000101");

    private static final int[] EXPECTED_TONES = {
        0, 1, 3, 2, 1, 0, 2, 3, 0, 0, 3, 1, 3, 2, 2, 1, 2, 3, 0, 2, 1, 1, 1, 0, 0, 3, 3, 2, 0,
        3, 3, 2, 0, 1, 3, 1, 1, 1, 2, 3, 1, 0, 3, 2, 0, 1, 0, 3, 0, 2, 0, 1, 1, 0, 2, 1, 3, 1,
        3, 1, 1, 0, 3, 0, 2, 1, 3, 2, 2, 0, 2, 1, 2, 1, 3, 3, 0, 1, 3, 2, 1, 0, 2, 3, 2, 1, 3,
        2, 3, 2, 0, 0, 2, 0, 2, 1, 2, 3, 3, 0, 1, 0, 0, 0, 3, 0, 0, 2, 1, 2, 2, 0, 2, 1, 2, 3,
        1, 0, 3, 2, 0, 1, 0, 3, 3, 1, 3, 2, 0, 2, 3, 3, 0, 1, 0, 2, 0, 0, 3, 1, 1, 3, 0, 0, 3,
        0, 1, 3, 2, 3, 3, 3, 0, 1, 3, 2, 1, 0, 2, 3
    };

    @Test
    void regeneratesTheRealChannelSymbols() {
        int[] tones = Fst4wMessage.tonesFromMessage74(MESSAGE74);
        assertArrayEquals(EXPECTED_TONES, tones);
    }

    @Test
    void unpacksToTheOriginalMessage() {
        Fst4wMessage.UnpackResult result = Fst4wMessage.unpack(MESSAGE74);
        assertTrue(result.success);
        assertEquals("K1ABC EN37 37", result.message);
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
