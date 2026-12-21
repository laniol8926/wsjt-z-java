package com.wsjtz.q65;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Round-trip check for {@link QraExtrinsicDecoder} against the real
 * encoded codeword from {@link QraEncoderTest} (itself verified against
 * real compiled {@code qra_encode} output). Builds clean/corrupted
 * intrinsic probability distributions directly (bypassing the
 * fading-intrinsics computation, which {@link FastFadingIntrinsicsTest}
 * covers separately) so this test isolates the non-binary BP decoder
 * itself.
 *
 * <p>As with the MSK144 LDPC(128,90) decoder test, "corrupted" symbols
 * here are soft/low-confidence (uncertain), not full-confidence-but-wrong
 * -- confirmed against real {@code qra_extrinsic} behavior: even a single
 * symbol flipped at the *same* full confidence as every correct symbol
 * reliably breaks convergence for this code (the real decoder has no
 * signal that a maximally-confident symbol might be wrong), which is not
 * a realistic channel condition.
 */
class QraExtrinsicDecoderTest {
    private static final int[] X = {2, 27, 55, 35, 20, 6, 5, 9, 55, 0, 33, 22, 18};
    private static final int[] CODEWORD63 = {
        2, 27, 55, 35, 20, 6, 5, 9, 55, 0, 33, 22, 18, 42, 63, 28, 8, 23, 17, 17, 8, 38, 37, 22,
        31, 17, 23, 45, 45, 59, 31, 9, 40, 63, 57, 56, 57, 43, 21, 7, 54, 45, 59, 12, 12, 3, 6, 3,
        40, 8, 10, 46, 24, 24, 26, 6, 44, 18, 4, 51, 7, 50, 19
    };

    private static int[] raw65() {
        int[] crc = QraEncoder.crc12(X, X.length);
        int[] raw = new int[QraCode.N];
        System.arraycopy(CODEWORD63, 0, raw, 0, 13);
        raw[13] = crc[0];
        raw[14] = crc[1];
        System.arraycopy(CODEWORD63, 13, raw, 15, 50);
        return raw;
    }

    private static float[] peakedIntrinsics(int[] raw, double peak, int... wrongPositions) {
        int m = QraCode.M;
        float[] pix = new float[QraCode.V * m];
        double floor = (1 - peak) / (m - 1);
        for (int sym = 0; sym < QraCode.V; sym++) {
            for (int j = 0; j < m; j++) {
                pix[sym * m + j] = (float) floor;
            }
            pix[sym * m + raw[sym]] = (float) peak;
        }
        for (int pos : wrongPositions) {
            int correct = raw[pos];
            int wrong = (correct + 1) % m;
            pix[pos * m + correct] = (float) floor;
            pix[pos * m + wrong] = (float) peak;
        }
        return pix;
    }

    @Test
    void decodesACleanCodewordExactly() {
        int[] raw = raw65();
        float[] pix = peakedIntrinsics(raw, 0.999);

        QraExtrinsicDecoder.Result result = QraExtrinsicDecoder.decode(pix, 40);
        assertTrue(result.iterations >= 0, "expected convergence");

        int[] xdec = QraExtrinsicDecoder.mapDecode(result.pex, pix);
        int[] expected = new int[QraCode.K];
        System.arraycopy(raw, 0, expected, 0, QraCode.K);
        assertArrayEquals(expected, xdec);
    }

    @Test
    void correctsAFewLowConfidenceErrors() {
        int[] raw = raw65();
        // A handful of data-symbol positions (not the CRC symbols, which
        // carry no direct channel evidence) made weakly, wrongly peaked.
        float[] pix = peakedIntrinsics(raw, 0.6, 2, 20, 40, 60);

        QraExtrinsicDecoder.Result result = QraExtrinsicDecoder.decode(pix, 40);
        assertTrue(result.iterations >= 0, "expected a corrected decode");

        int[] xdec = QraExtrinsicDecoder.mapDecode(result.pex, pix);
        int[] expected = new int[QraCode.K];
        System.arraycopy(raw, 0, expected, 0, QraCode.K);
        assertArrayEquals(expected, xdec);
    }

    @Test
    void reportsNoConvergenceOnNoise() {
        int m = QraCode.M;
        float[] pix = new float[QraCode.V * m];
        java.util.Random random = new java.util.Random(7);
        for (int sym = 0; sym < QraCode.V; sym++) {
            float sum = 0;
            for (int j = 0; j < m; j++) {
                float v = (float) Math.abs(random.nextGaussian()) + 0.01f;
                pix[sym * m + j] = v;
                sum += v;
            }
            for (int j = 0; j < m; j++) {
                pix[sym * m + j] /= sum;
            }
        }

        QraExtrinsicDecoder.Result result = QraExtrinsicDecoder.decode(pix, 40);
        assertTrue(result.iterations < 0, "expected no convergence on pure noise");
    }
}
