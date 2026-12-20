package com.wsjtz.fst4;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import org.junit.jupiter.api.Test;

/**
 * Checks {@link Fst4Sync} against real {@code fst4_sync_search} output
 * for the same signal/candidate as {@link Fst4DownsampleTest}: real
 * sbest=717.17, fcbest=0.0, isbest=333.
 */
class Fst4SyncTest {
    @Test
    void matchesRealSyncSearch() throws IOException {
        short[] iwave = Fst4CandidateSearchTest.readWav();
        double[][] spectrum = Fst4CandidateSearch.bigFft(iwave, 180000);

        double baud = 12000.0 / 720.0;
        double sigbw = 4.0 * baud;
        double[][] c2 = Fst4Downsample.downsample(spectrum[0], spectrum[1], 180000, 18, 1525.0, sigbw);

        double fs2 = 12000.0 / 18.0;
        Fst4Sync.Result result = Fst4Sync.search(c2[0], c2[1], fs2, 40);

        assertEquals(717.170654, result.sync, 1.0);
        assertEquals(0.0, result.fcBest, 1e-6);
        assertEquals(333, result.isBest);
    }
}
