package com.wsjtz.ft8.decode;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Verifies {@link Downsample} against real golden vectors captured by
 * compiling and running WSJT-Z's actual {@code ft8_downsample} (via
 * gfortran) on the same signal buffer {@link SyncCandidateSearchTest} uses
 * -- confirming both the initial (cache-populating) call and a second call
 * with a different frequency that reuses the cached full-buffer FFT.
 */
class DownsampleTest {
    private static final double TOLERANCE = 1.0; // values range up to ~4000

    @Test
    void firstCallMatchesTheRealImplementation() throws IOException {
        double[] dd = readSignal();
        Downsample downsample = new Downsample();
        double[][] c1 = downsample.downsample(dd, true, 1500.0);
        assertFixtureMatches("/downsample_golden.txt", c1);
    }

    @Test
    void secondCallWithCachedFftMatchesTheRealImplementation() throws IOException {
        double[] dd = readSignal();
        Downsample downsample = new Downsample();
        downsample.downsample(dd, true, 1500.0); // populate the cache, as the fixture does
        double[][] c1 = downsample.downsample(dd, false, 1503.0);
        assertFixtureMatches("/downsample_golden_2.txt", c1);
    }

    private static void assertFixtureMatches(String resource, double[][] c1) throws IOException {
        List<int[]> indices = new ArrayList<>();
        List<double[]> expected = new ArrayList<>();
        try (InputStream in = DownsampleTest.class.getResourceAsStream(resource)) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            for (String line : text.split("\n")) {
                if (line.isBlank()) {
                    continue;
                }
                String[] parts = line.trim().split("\\s+");
                indices.add(new int[] {Integer.parseInt(parts[0])});
                expected.add(new double[] {Double.parseDouble(parts[1]), Double.parseDouble(parts[2])});
            }
        }
        for (int row = 0; row < indices.size(); row++) {
            int i = indices.get(row)[0];
            double[] exp = expected.get(row);
            assertEquals(exp[0], c1[0][i], TOLERANCE, "re[" + i + "]");
            assertEquals(exp[1], c1[1][i], TOLERANCE, "im[" + i + "]");
        }
    }

    private static double[] readSignal() throws IOException {
        byte[] bytes;
        try (InputStream in = DownsampleTest.class.getResourceAsStream("/sync8_signal.bin")) {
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
}
