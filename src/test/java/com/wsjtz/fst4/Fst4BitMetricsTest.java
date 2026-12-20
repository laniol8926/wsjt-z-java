package com.wsjtz.fst4;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import org.junit.jupiter.api.Test;

/**
 * Checks {@link Fst4BitMetrics} against real {@code
 * get_fst4_bitmetrics} output for the same signal/candidate/sync result
 * as {@link Fst4SyncTest} (isbest=333): real nsync_qual=72, and the
 * first 20 values of each of the 4 coherence-tier bitmetrics columns.
 */
class Fst4BitMetricsTest {
    private static final double[] COL1 = {
        -3.0359, -0.7865, -1.9546, 1.5326, 1.0052, -2.0438, 0.9482, 0.6908, -3.6013, 0.4904,
        -3.2361, -4.0819, 4.9998, 4.5711, 2.7477, -2.7477, -4.2684, 4.2684, 0.4142, -1.6498
    };
    private static final double[] COL2 = {
        -2.7271, -2.2282, -2.2282, 2.8301, 0.8816, -1.6460, 2.8751, 0.6617, -3.7787, 0.3654,
        -3.5591, -3.4553, 3.9489, 4.7231, 2.3334, -3.6786, -3.1493, 3.1493, -1.2142, -1.2142
    };
    private static final double[] COL3 = {
        -2.4586, -3.1504, -2.5262, 2.5262, 1.3122, -1.7973, 2.5357, 0.8671, -3.1408, 0.2521,
        -3.1417, -3.0548, 3.8100, 4.7877, 1.8992, -3.1231, -5.0563, 4.6120, -1.0969, -1.0969
    };
    private static final double[] COL4 = {
        -2.4242, -3.1915, -2.4765, 2.4765, 1.3062, -1.7518, 2.5609, 1.2467, -3.2102, 0.2668,
        -3.1175, -3.0300, 3.7838, 4.7803, 1.8464, -3.0519, -4.9534, 4.5482, -1.1866, -1.1866
    };

    @Test
    void matchesRealBitMetrics() throws IOException {
        short[] iwave = Fst4CandidateSearchTest.readWav();
        double[][] spectrum = Fst4CandidateSearch.bigFft(iwave, 180000);

        double baud = 12000.0 / 720.0;
        double sigbw = 4.0 * baud;
        double[][] c2 = Fst4Downsample.downsample(spectrum[0], spectrum[1], 180000, 18, 1525.0, sigbw);

        int isbest = 333;
        int nss = 40;
        int frameLen = 160 * nss;
        double[] cdRe = new double[frameLen];
        double[] cdIm = new double[frameLen];
        System.arraycopy(c2[0], isbest, cdRe, 0, frameLen);
        System.arraycopy(c2[1], isbest, cdIm, 0, frameLen);

        Fst4BitMetrics.Result result = Fst4BitMetrics.compute(cdRe, cdIm, nss);

        assertFalse(result.badSync);
        assertEquals(72, result.nSyncQual);
        for (int i = 0; i < 20; i++) {
            assertEquals(COL1[i], result.bitMetrics[i][0], 5e-3, "col1[" + i + "]");
            assertEquals(COL2[i], result.bitMetrics[i][1], 5e-3, "col2[" + i + "]");
            assertEquals(COL3[i], result.bitMetrics[i][2], 5e-3, "col3[" + i + "]");
            assertEquals(COL4[i], result.bitMetrics[i][3], 5e-3, "col4[" + i + "]");
        }
    }
}
