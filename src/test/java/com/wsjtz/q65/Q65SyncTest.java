package com.wsjtz.q65;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

/**
 * Checks {@link Q65Sync} against the real decoder's sync result for the
 * same Q65-60A test signal as {@link Q65SymbolSpectrumTest}: a real
 * minimal-{@code q65_dec0} driver (built against unmodified {@code
 * q65.f90}, with {@code max_drift=0}, {@code ncw=0}, {@code npasses=0}
 * matching this project's scope) reports xdt=-0.150, f0=1500.000 for
 * this signal.
 */
class Q65SyncTest {
    @Test
    void findsTheRealSyncCandidate() throws IOException {
        short[] iwave = readWav();

        double df = 12000.0 / 7200.0;
        int iz = (int) (5000.0 / df);
        double txt = 85.0 * 7200.0 / 12000.0;
        int jz = (int) ((txt + 2.0) * 12000.0 / (7200 / 8));

        float[][] s1 = Q65SymbolSpectrum.compute(iwave, 7200, iz, jz, 7200 / 8, 1);

        double df0 = 12000.0 / 7200.0;
        int i0 = (int) Math.round(1500.0 / df0);
        int ll = 64 * (2 + 1); // mode_q65=1 (submode A)
        Q65Baseline.normalize(s1, iz, jz, i0, ll);

        double dtstep = 7200.0 / (8 * 12000.0);
        int j0 = (int) (1.0 / dtstep);
        int lag1 = (int) (-1.0 / dtstep);
        int lag2 = (int) (1.0 / dtstep + 0.9999);

        Q65Sync.Candidate candidate =
                Q65Sync.findBest(s1, iz, jz, 1500, 100, 200, 4000, df, dtstep, j0, lag1, lag2);

        assertEquals(1500.0, candidate.f0, 1e-6);
        assertEquals(-0.150, candidate.xdt, 0.01);
    }

    private static short[] readWav() throws IOException {
        byte[] bytes;
        try (InputStream in = Q65SyncTest.class.getResourceAsStream("/q65_signal.wav")) {
            bytes = in.readAllBytes();
        }
        int headerSize = 44;
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int n = (bytes.length - headerSize) / 2;
        short[] dd = new short[n];
        for (int i = 0; i < n; i++) {
            dd[i] = buf.getShort(headerSize + i * 2);
        }
        return dd;
    }
}
