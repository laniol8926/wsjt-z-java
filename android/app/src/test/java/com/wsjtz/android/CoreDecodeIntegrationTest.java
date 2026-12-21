package com.wsjtz.android;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wsjtz.ft8.decode.Ft8BatchDecoder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

/**
 * Proves the Android module's dependency on :core resolves and that an
 * in-process decode -- the exact call SlotCaptureEngine's
 * decodeAndDispatch makes, no subprocess, no WAV file -- finds the real
 * "K1ABC W9XYZ EN37" message in the project's shared sync8_signal.bin
 * fixture. Runs as a plain JVM test, no emulator/device needed.
 */
class CoreDecodeIntegrationTest {
    @Test
    void inProcessDecodeFindsThePlantedMessage() throws IOException {
        double[] samples = readFloatSignal("/sync8_signal.bin");

        List<Ft8BatchDecoder.Decode> decodes = Ft8BatchDecoder.decode(samples, 100, 3000, 1.3, 1500, 100);

        assertTrue(
                decodes.stream().anyMatch(d -> d.message.equals("K1ABC W9XYZ EN37")),
                "expected the planted message among: "
                        + decodes.stream().map(d -> d.message).collect(Collectors.toList()));
    }

    private static double[] readFloatSignal(String resource) throws IOException {
        byte[] bytes;
        try (InputStream in = CoreDecodeIntegrationTest.class.getResourceAsStream(resource)) {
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
