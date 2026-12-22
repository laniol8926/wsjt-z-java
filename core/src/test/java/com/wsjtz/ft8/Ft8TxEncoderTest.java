package com.wsjtz.ft8;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link Ft8TxEncoder#tonesForMessage} against the real compiled
 * {@code ft8code} tool's own output for "CQ K1ABC EN37" (ran directly:
 * {@code ~/Downloads/wsjt-z-ai5ii/build/ft8code "CQ K1ABC EN37"} -> 79
 * channel tones "3140652 00000000100547670460513432742 3140652
 * 66317266414226077723111647126 3140652"), and sanity-checks {@link
 * Ft8TxEncoder#synthesizeWave}'s output shape.
 */
class Ft8TxEncoderTest {
    @Test
    void tonesForMessageMatchesRealFt8code() {
        String expected = "3140652" + "00000000100547670460513432742" + "3140652"
                + "66317266414226077723111647126" + "3140652";
        int[] expectedTones = new int[expected.length()];
        for (int i = 0; i < expected.length(); i++) {
            expectedTones[i] = expected.charAt(i) - '0';
        }

        int[] actual = Ft8TxEncoder.tonesForMessage("CQ K1ABC EN37");

        assertArrayEquals(expectedTones, actual);
    }

    @Test
    void synthesizedWaveHasExpectedDurationAndIsBounded() {
        int[] tones = Ft8TxEncoder.tonesForMessage("CQ K1ABC EN37");
        double[] wave = Ft8TxEncoder.synthesizeWave(tones, 1500.0);

        assertEquals(Ft8TxEncoder.NSYM * Ft8TxEncoder.NSPS, wave.length);
        for (double sample : wave) {
            assertTrue(sample >= -1.0 && sample <= 1.0, "sample out of [-1,1]: " + sample);
        }
        // Ramp-in: first sample should be near zero (envelope starts at 0).
        assertTrue(Math.abs(wave[0]) < 0.05, "expected near-zero ramp-in, got " + wave[0]);
    }
}
