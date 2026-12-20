package com.wsjtz.wspr;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link OsdWspr} directly against a real compiled {@code osdwspr}
 * call. {@code SS} is a real {@code fsymbs} array captured (via an
 * instrumented copy of {@code wsprd.c}) from an actual {@code wsprd -o 4}
 * run on a real {@code wsprsim}-generated "K1ABC FN42 37" signal at
 * SNR=-30dB, realization 6 of 20 -- the one case (of 100 trials swept
 * across SNR=-26..-30) where the real Fano decoder fails but OSD at
 * {@code ndeep=4} succeeds. Of 5 OSD attempts the real decoder made across
 * its frequency/time jitter retry loop, this is the exact {@code fsymbs}
 * for the one that actually succeeded, confirmed end-to-end against a
 * real {@code wsprd -o 4} run recovering "K1ABC FN42 37".
 */
class OsdWsprTest {
    private static final double[] SS = {
        44.0, 43.0, -35.0, 41.0, 71.0, 29.0, 14.0, 10.0, 26.0,
        -102.0, 8.0, -16.0, 59.0, 55.0, 11.0, 40.0, -61.0, 19.0,
        -48.0, -4.0, 16.0, 22.0, -79.0, -14.0, -13.0, -3.0, -23.0,
        36.0, 43.0, 52.0, -2.0, -2.0, -23.0, -23.0, 40.0, -15.0,
        -9.0, -14.0, 59.0, 24.0, 76.0, -3.0, -33.0, -19.0, 119.0,
        77.0, -7.0, -23.0, 59.0, 16.0, 38.0, -20.0, -97.0, -29.0,
        3.0, 70.0, 1.0, -53.0, 39.0, 60.0, 27.0, -51.0, -27.0,
        78.0, 51.0, 52.0, 66.0, 30.0, 33.0, 66.0, 106.0, 43.0,
        -33.0, 37.0, 57.0, -62.0, 49.0, -21.0, 25.0, 13.0, 24.0,
        8.0, -29.0, -38.0, 7.0, -1.0, -31.0, 16.0, -128.0, -31.0,
        -56.0, 69.0, 9.0, -4.0, -24.0, 55.0, -110.0, 19.0, 25.0,
        24.0, 54.0, 35.0, 45.0, -19.0, -88.0, -106.0, -10.0, -39.0,
        29.0, 53.0, 54.0, 94.0, 14.0, 56.0, 39.0, 76.0, 55.0,
        -56.0, 60.0, -40.0, 29.0, -26.0, -76.0, -26.0, 48.0, 119.0,
        -20.0, -14.0, 27.0, 70.0, 0.0, 5.0, -79.0, -47.0, 7.0,
        -78.0, 71.0, -34.0, 63.0, 6.0, -74.0, -46.0, 32.0, 31.0,
        -69.0, 63.0, -68.0, -11.0, 109.0, -15.0, -16.0, -114.0, 8.0,
        -53.0, 31.0, 105.0, -54.0, 1.0, 13.0, 36.0, 49.0, 99.0,
    };

    private static final int[] EXPECTED_CODEWORD = parseBits(
            "11101111100011100100110101010100101010111000110110110001111110011111"
                    + "1110111010101101010100010001011110000001111111011010100011001111011"
                    + "011010101010110001101001111");

    @Test
    void matchesRealOsdwsprOutput() {
        OsdWspr.Result result = OsdWspr.decode(SS, new int[162], 4);
        assertEquals(34, result.nHardError);
        assertEquals(7.48818779, result.dmin, 0.01);
        assertArrayEquals(EXPECTED_CODEWORD, result.codeword);
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
