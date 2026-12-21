package com.wsjtz.ft8.decode;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * Verifies {@link FineSync} against real golden vectors captured by
 * compiling and running WSJT-Z's actual {@code sync8d}/{@code twkfreq1}
 * (via gfortran) on the same downsampled signal
 * {@link DownsampleTest} produces.
 */
class FineSyncTest {
    @Test
    void syncPowerMatchesTheRealImplementation() throws IOException {
        double[] dd = readSignal();
        Downsample downsample = new Downsample();
        double[][] cd0 = downsample.downsample(dd, true, 1500.0);

        FineSync fineSync = new FineSync();
        try (InputStream in = FineSyncTest.class.getResourceAsStream("/sync8d_golden.txt")) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            for (String line : text.split("\n")) {
                if (line.isBlank()) {
                    continue;
                }
                String[] parts = line.trim().split("\\s+");
                int idt = Integer.parseInt(parts[0]);
                double expected = Double.parseDouble(parts[1]);
                double actual = fineSync.syncPower(cd0[0], cd0[1], idt, null, null, false);
                assertEquals(expected, actual, Math.abs(expected) * 0.01 + 1.0, "sync at idt=" + idt);
            }
        }
    }

    @Test
    void twkfreq1MatchesTheRealImplementation() throws IOException {
        double[] dd = readSignal();
        Downsample downsample = new Downsample();
        double[][] cd0 = downsample.downsample(dd, true, 1500.0);

        double[] a = {-0.7, 0, 0, 0, 0};
        double[][] shifted = FineSync.twkfreq1(cd0[0], cd0[1], 200.0, a);

        try (InputStream in = FineSyncTest.class.getResourceAsStream("/twkfreq1_golden.txt")) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            for (String line : text.split("\n")) {
                if (line.isBlank()) {
                    continue;
                }
                String[] parts = line.trim().split("\\s+");
                int i = Integer.parseInt(parts[0]);
                double expRe = Double.parseDouble(parts[1]);
                double expIm = Double.parseDouble(parts[2]);
                assertEquals(expRe, shifted[0][i], 1.0, "re[" + i + "]");
                assertEquals(expIm, shifted[1][i], 1.0, "im[" + i + "]");
            }
        }
    }

    private static double[] readSignal() throws IOException {
        byte[] bytes;
        try (InputStream in = FineSyncTest.class.getResourceAsStream("/sync8_signal.bin")) {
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
