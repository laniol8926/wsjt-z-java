package com.wsjtz.jt65;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class Interleave65Test {
    @Test
    void interleaveThenDeinterleaveRoundTrips() {
        int[] original = new int[63];
        for (int i = 0; i < 63; i++) {
            original[i] = i;
        }
        int[] d = original.clone();
        Interleave65.interleave63(d, 1);
        Interleave65.interleave63(d, -1);
        assertArrayEquals(original, d);
    }

    @Test
    void grayCodeRoundTrips() {
        for (int n = 0; n < 64; n++) {
            assertEquals(n, Interleave65.igray(Interleave65.igray(n, 1), -1));
        }
    }

    @Test
    void grayCodeKnownValues() {
        assertEquals(0, Interleave65.igray(0, 1));
        assertEquals(1, Interleave65.igray(1, 1));
        assertEquals(3, Interleave65.igray(2, 1));
        assertEquals(2, Interleave65.igray(3, 1));
    }
}
