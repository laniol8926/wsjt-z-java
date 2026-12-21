package com.wsjtz.q65;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Checks {@link FastFadingIntrinsics} against real {@code
 * q65_intrinsics_fastfading} output: a {@code q65_roundtrip.f90} run (built
 * against the unmodified {@code q65.c}/{@code qracodes.c} source) encoded
 * "K1ABC W9XYZ EN37" at submode A, added a fixed-seed Gaussian noise floor
 * plus a signal peak of 5x the noise RMS to every symbol's true tone, and
 * dumped both the 63x192 input energies ({@code S3}) and the real
 * computed 63x64 intrinsic probabilities ({@code S3PROB}).
 */
class FastFadingIntrinsicsTest {
    @Test
    void matchesRealFastFadingIntrinsics() throws IOException {
        float[] energies = new float[63 * 192];
        float[] expectedProb = new float[63 * 64];
        try (InputStream in =
                        FastFadingIntrinsicsTest.class.getResourceAsStream(
                                "/q65_fastfading_golden.txt");
                BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("E ")) {
                    List<String> parts = tokens(line);
                    int sym = Integer.parseInt(parts.get(1)) - 1;
                    for (int i = 0; i < 192; i++) {
                        energies[sym * 192 + i] = Float.parseFloat(parts.get(2 + i));
                    }
                } else if (line.startsWith("P ")) {
                    List<String> parts = tokens(line);
                    int sym = Integer.parseInt(parts.get(1)) - 1;
                    for (int i = 0; i < 64; i++) {
                        expectedProb[sym * 64 + i] = Float.parseFloat(parts.get(2 + i));
                    }
                }
            }
        }

        float[] actual = FastFadingIntrinsics.compute(energies, 0, 1.0).pix;

        for (int i = 0; i < actual.length; i++) {
            assertEquals(expectedProb[i], actual[i], 2e-4, "mismatch at index " + i);
        }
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
