package com.wsjtz.ft8.decode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * Verifies {@link SyncCandidateSearch} against a real golden vector
 * captured by compiling and running WSJT-Z's actual {@code sync8} (plus
 * {@code genft8}/{@code gen_ft8wave} to synthesize a clean test signal --
 * "K1ABC W9XYZ EN37" at 1500 Hz, DT=0.3s, no noise) with gfortran.
 *
 * <p>The exact 180000-sample signal buffer the real Fortran generated is
 * included as a binary fixture, so this test doesn't need a Java port of
 * the TX waveform generator just to produce a test signal -- the same
 * approach this project will use for the eventual batch-decoder tests
 * (feed in a real/synthetic signal buffer, check what comes out).
 *
 * <p>With no noise added, the overwhelming majority of the real decoder's
 * 71 returned candidates are spectral-leakage artifacts with weak sync
 * values (1.3-10) -- this test focuses on the one that matters: the
 * genuine planted signal, which the real decoder found with sync=883,
 * far above everything else.
 */
class SyncCandidateSearchTest {
    @Test
    void findsTheGenuineSignalWithTheRightFrequencyAndTiming() throws IOException {
        double[] dd = readSignal();

        SyncCandidateSearch.Result result = SyncCandidateSearch.search(dd, 100, 3000, 1.3, 1500, 100);

        assertTrue(result.candidates.length > 0, "expected at least one candidate");
        SyncCandidateSearch.Candidate top = result.candidates[0];

        assertEquals(1500.0, top.freqHz, 1.0, "frequency");
        assertEquals(0.34, top.dtSeconds, 0.05, "dt");
        assertTrue(top.sync > 100, "expected the genuine signal's sync (~883) to dwarf noise-floor candidates (1-10), got " + top.sync);
    }

    @Test
    void candidateCountMatchesTheRealDecodersOrderOfMagnitude() throws IOException {
        double[] dd = readSignal();
        SyncCandidateSearch.Result result = SyncCandidateSearch.search(dd, 100, 3000, 1.3, 1500, 100);

        int expectedNcand = readExpectedNcand();
        // Weak noise-floor candidates are individually precision-sensitive
        // (same reasoning as SpectrumBaselineTest), so this checks the count
        // is in the same ballpark rather than demanding an exact match.
        assertTrue(Math.abs(result.candidates.length - expectedNcand) <= 15,
                "expected roughly " + expectedNcand + " candidates, got " + result.candidates.length);
    }

    private static double[] readSignal() throws IOException {
        byte[] bytes;
        try (InputStream in = SyncCandidateSearchTest.class.getResourceAsStream("/sync8_signal.bin")) {
            bytes = in.readAllBytes();
        }
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int n = bytes.length / 4;
        double[] dd = new double[n];
        for (int i = 0; i < n; i++) {
            dd[i] = buf.getFloat(i * 4);
        }
        return dd;
    }

    private static int readExpectedNcand() throws IOException {
        try (InputStream in = SyncCandidateSearchTest.class.getResourceAsStream("/sync8_golden.txt")) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            String firstLine = text.split("\n")[0];
            return Integer.parseInt(firstLine.substring(firstLine.indexOf('=') + 1));
        }
    }
}
