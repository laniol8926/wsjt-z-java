package com.wsjtz.ft4;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

/**
 * Verifies {@link CandidateSearch4} (the {@code getcandidates4} port)
 * against real compiled Fortran output, run on the same synthetic signal
 * used by {@link Ft4BatchDecoderTest}. The real run found two candidates:
 * the planted signal near 1499.5 Hz with an enormous peak value (the
 * synthetic signal has essentially no noise floor, so the baseline-
 * normalized peak blows up -- expected, not a bug) and a much weaker
 * spurious candidate near 2665.9 Hz. Frequencies are well-conditioned and
 * checked closely; the huge peak value is only checked for relative
 * ordering (its exact magnitude is extremely sensitive to tiny float32-
 * vs-double differences in a near-zero baseline denominator, the same
 * single/double precision pitfall documented elsewhere in this project).
 */
class CandidateSearch4Test {
    @Test
    void matchesRealGetcandidates4Output() throws IOException {
        double[] dd = readSignal();

        CandidateSearch4.Result result = CandidateSearch4.search(dd, 300, 3000, 1.2, 1500, 100);

        assertEquals(2, result.candidates.length);
        assertEquals(1499.510, result.candidates[0].freqHz, 0.5);
        assertEquals(2665.873, result.candidates[1].freqHz, 0.5);
        assertTrue(result.candidates[0].peak > 1.0e6, "planted candidate's peak should be huge: "
                + result.candidates[0].peak);
        assertTrue(result.candidates[1].peak > 1.0 && result.candidates[1].peak < 10.0,
                "spurious candidate's peak should be modest: " + result.candidates[1].peak);
    }

    private static double[] readSignal() throws IOException {
        byte[] bytes;
        try (InputStream in = CandidateSearch4Test.class.getResourceAsStream("/ft4_signal.bin")) {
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
