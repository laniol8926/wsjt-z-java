package com.wsjtz.ft2;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import org.junit.jupiter.api.Test;

/**
 * Checks {@link Ft2Downsample} against real {@code ft2_downsample}
 * output at the real candidate frequency (1500.0 Hz) for the same
 * synthetic signal as {@link Ft2CandidateSearchTest}.
 */
class Ft2DownsampleTest {
    // Real c2(0..4) from ft2_downsample(iwave, 1500.0, c2).
    private static final double[][] EXPECTED = {
        {-2639.4075, -15881.0312},
        {-137.7241, -14584.5938},
        {9920.7383, -7887.1938},
        {3436.2139, 414.1084},
        {-12811.3594, -5986.1763},
    };

    @Test
    void matchesRealDownsample() throws IOException {
        short[] iwave = Ft2CandidateSearchTest.readRaw();

        double[][] c2 = Ft2Downsample.downsample(iwave, 1500.0);

        for (int i = 0; i < 5; i++) {
            assertEquals(EXPECTED[i][0], c2[0][i], 1.0, "re mismatch at " + i);
            assertEquals(EXPECTED[i][1], c2[1][i], 1.0, "im mismatch at " + i);
        }
    }
}
