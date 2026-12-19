package com.wsjtz.ft8.decode;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * End-to-end test of the complete phase-3 pipeline: a real 15-second
 * signal buffer in, a decoded message out -- the actual milestone this
 * phase was after. Uses the same synthetic "K1ABC W9XYZ EN37" signal (at
 * 1500 Hz) the real compiled Fortran {@code sync8}/{@code ft8b} were
 * verified against individually; this test doesn't re-verify against
 * Fortran output directly (that's what {@link SyncCandidateSearchTest} and
 * {@link CandidateDecoderTest} do) -- it confirms the pieces work together
 * as a whole, from a raw sample buffer to readable text, entirely in Java.
 */
class Ft8BatchDecoderTest {
    @Test
    void decodesARealSignalFromRawAudioEndToEnd() throws IOException {
        double[] dd = readSignal();

        List<Ft8BatchDecoder.Decode> decodes = Ft8BatchDecoder.decode(dd, 100, 3000, 1.3, 1500, 100);

        assertTrue(decodes.stream().anyMatch(d -> d.message.equals("K1ABC W9XYZ EN37")),
                "expected to find the planted message among: "
                        + decodes.stream().map(d -> d.message).toList());
    }

    private static double[] readSignal() throws IOException {
        byte[] bytes;
        try (InputStream in = Ft8BatchDecoderTest.class.getResourceAsStream("/sync8_signal.bin")) {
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
