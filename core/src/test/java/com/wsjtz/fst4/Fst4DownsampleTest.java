package com.wsjtz.fst4;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import org.junit.jupiter.api.Test;

/**
 * Checks {@link Fst4Downsample} against real {@code fst4_downsample}
 * output at the real candidate frequency (1525.0 Hz) for the same
 * synthetic signal as {@link Fst4CandidateSearchTest}.
 */
class Fst4DownsampleTest {
    // Real c2(0..4) from fst4_downsample(c_bigfft, 180000, 18, 1525.0, sigbw, c2).
    private static final double[][] EXPECTED = {
        {123.983078, 40.983429},
        {109.809204, 43.434860},
        {90.692947, 35.925117},
        {68.805984, 19.355545},
        {46.220673, -4.430550},
    };

    @Test
    void matchesRealDownsample() throws IOException {
        short[] iwave = Fst4CandidateSearchTest.readWav();
        double[][] spectrum = Fst4CandidateSearch.bigFft(iwave, 180000);

        double baud = 12000.0 / 720.0;
        double sigbw = 4.0 * baud;
        double[][] c2 = Fst4Downsample.downsample(spectrum[0], spectrum[1], 180000, 18, 1525.0, sigbw);

        for (int i = 0; i < 5; i++) {
            assertEquals(EXPECTED[i][0], c2[0][i], 1e-2, "re mismatch at " + i);
            assertEquals(EXPECTED[i][1], c2[1][i], 1e-2, "im mismatch at " + i);
        }
    }
}
