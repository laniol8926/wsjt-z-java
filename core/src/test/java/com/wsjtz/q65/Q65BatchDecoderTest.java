package com.wsjtz.q65;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * End-to-end test of the complete phase-8 (Q65) pipeline: a real signal
 * buffer in, a decoded message out. Uses a real Q65-60A (submode A, T/R
 * = 60s) signal for "K1ABC W9XYZ EN37" at 1500 Hz, SNR=-10dB, generated
 * by compiling and running the real WSJT-Z {@code q65sim} -- the same
 * signal {@code Q65SymbolSpectrumTest}/{@code Q65SyncTest} check
 * intermediate stages against, with the real compiled decode path (a
 * minimal driver calling {@code q65_dec0} with this project's exact
 * scope: {@code ncw=0}, {@code npasses=0}, {@code max_drift=0}) finding
 * "K1ABC W9XYZ EN37" at DT=-0.150, freq=1500.000 Hz -- the target this
 * test reproduces entirely in Java.
 */
class Q65BatchDecoderTest {
    @Test
    void decodesARealSignalFromRawAudioEndToEnd() throws IOException {
        double[] dd = readWav();

        List<Q65BatchDecoder.Decode> decodes = Q65BatchDecoder.decode(dd, 60, 0, 1500, 100);

        assertFalse(decodes.isEmpty(), "expected a decode");
        Q65BatchDecoder.Decode decode = decodes.get(0);
        assertEquals("K1ABC W9XYZ EN37", decode.message);
        assertEquals(1500.0, decode.freqHz, 1e-6);
        assertEquals(-0.150, decode.dtSeconds, 0.01);
    }

    private static double[] readWav() throws IOException {
        byte[] bytes;
        try (InputStream in = Q65BatchDecoderTest.class.getResourceAsStream("/q65_signal.wav")) {
            bytes = in.readAllBytes();
        }
        int headerSize = 44;
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int n = (bytes.length - headerSize) / 2;
        double[] dd = new double[n];
        for (int i = 0; i < n; i++) {
            dd[i] = buf.getShort(headerSize + i * 2);
        }
        return dd;
    }
}
