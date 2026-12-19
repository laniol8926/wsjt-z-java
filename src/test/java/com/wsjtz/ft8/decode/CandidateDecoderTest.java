package com.wsjtz.ft8.decode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wsjtz.ft8.message.CallsignHashTable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * Verifies {@link CandidateDecoder} -- this phase's central milestone --
 * against a real golden vector captured by compiling and running WSJT-Z's
 * actual {@code ft8b} (via gfortran) on a synthetic "K1ABC W9XYZ EN37"
 * signal at 1500 Hz. The real decoder recovered the exact message with
 * zero hard errors; this test confirms the Java port does too.
 */
class CandidateDecoderTest {
    @Test
    void decodesTheGenuineSignalMatchingTheRealImplementation() throws IOException {
        double[] dd = readSignal();

        CandidateDecoder decoder = new CandidateDecoder();
        CandidateDecoder.Result result =
                decoder.decode(dd, 1500.0, 0.34, 1.0, 1, new CallsignHashTable(), true);

        assertTrue(result.success, "expected a successful decode");
        assertEquals("K1ABC W9XYZ EN37", result.message);
        assertEquals(0, result.nHardErrors);
    }

    private static double[] readSignal() throws IOException {
        byte[] bytes;
        try (InputStream in = CandidateDecoderTest.class.getResourceAsStream("/sync8_signal.bin")) {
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
