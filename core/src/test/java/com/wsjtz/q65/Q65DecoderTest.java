package com.wsjtz.q65;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * End-to-end check of {@link Q65Decoder} (depuncture -> BP -> CRC-12 ->
 * re-encode -> Es/No) against the same real golden vector as {@link
 * FastFadingIntrinsicsTest}: "K1ABC W9XYZ EN37" at submode A with a
 * fixed-seed noisy signal (peak 5x the noise RMS), for which real
 * {@code q65_dec} reports irc=1, esnodb=13.0786 dB, and the exact
 * original message.
 */
class Q65DecoderTest {
    private static final int[] EXPECTED_MESSAGE = {2, 27, 55, 35, 20, 6, 5, 9, 55, 0, 33, 22, 18};

    @Test
    void decodesTheRealNoisySignalLikeTheOriginal() throws IOException {
        float[] energies = loadEnergies();

        FastFadingIntrinsics.Result ff = FastFadingIntrinsics.compute(energies, 0, 1.0);
        Q65Decoder.Result result = Q65Decoder.decode(ff.pix, 40);

        assertTrue(result.success);
        assertArrayEquals(EXPECTED_MESSAGE, result.message);

        double esnodb = Q65Decoder.esNodB(energies, result.codeword, ff.context);
        assertEquals(12.9697, esnodb, 0.01);
    }

    private static float[] loadEnergies() throws IOException {
        float[] energies = new float[63 * 192];
        try (InputStream in =
                        Q65DecoderTest.class.getResourceAsStream("/q65_fastfading_golden.txt");
                BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("E ")) {
                    List<String> parts = tokens(line);
                    int sym = Integer.parseInt(parts.get(1)) - 1;
                    for (int i = 0; i < 192; i++) {
                        energies[sym * 192 + i] = Float.parseFloat(parts.get(2 + i));
                    }
                }
            }
        }
        return energies;
    }

    private static List<String> tokens(String line) {
        List<String> out = new ArrayList<>();
        for (String s : line.trim().split("\\s+")) {
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }
}
