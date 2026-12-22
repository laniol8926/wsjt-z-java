package com.wsjtz.ft4;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Structural checks for {@link Ft4TxEncoder}: Costas anchor placement and synthesized-wave shape. */
class Ft4TxEncoderTest {
    @Test
    void tonesForMessagePlacesCostasAnchorsCorrectly() {
        int[] tones = Ft4TxEncoder.tonesForMessage("CQ K1ABC EN37");

        assertEquals(103, tones.length);
        assertArrayEquals(new int[] {0, 1, 3, 2}, slice(tones, 0, 4));
        assertArrayEquals(new int[] {1, 0, 2, 3}, slice(tones, 33, 37));
        assertArrayEquals(new int[] {2, 3, 1, 0}, slice(tones, 66, 70));
        assertArrayEquals(new int[] {3, 2, 0, 1}, slice(tones, 99, 103));
        for (int tone : tones) {
            assertTrue(tone >= 0 && tone <= 3, "tone out of range: " + tone);
        }
    }

    @Test
    void synthesizedWaveHasExpectedDurationAndIsBounded() {
        int[] tones = Ft4TxEncoder.tonesForMessage("CQ K1ABC EN37");
        double[] wave = Ft4TxEncoder.synthesizeWave(tones, 1500.0);

        assertEquals((Ft4TxEncoder.NSYM + 2) * Ft4TxEncoder.NSPS, wave.length);
        for (double sample : wave) {
            assertTrue(sample >= -1.0 && sample <= 1.0, "sample out of [-1,1]: " + sample);
        }
    }

    private static int[] slice(int[] arr, int from, int to) {
        int[] result = new int[to - from];
        System.arraycopy(arr, from, result, 0, to - from);
        return result;
    }
}
