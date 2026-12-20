package com.wsjtz.ft4;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link Ft4Wave#genFt4Wave} against real compiled {@code
 * gen_ft4wave} output (103 tones, fs=12000, f0=1500) at the start, middle,
 * and end of the 60480-sample waveform -- covering the ramp-up, steady
 * modulation, and ramp-down regions.
 *
 * <p>The phase accumulates incrementally sample-by-sample over the whole
 * waveform; the original does this in single precision, this port in
 * double, so by ~30000 samples in the two have diverged by a small but
 * real phase difference (confirmed not a logic error: {@link
 * GfskPulseTest} already matches the underlying pulse table to ~1.5e-7,
 * and the start/end samples here -- few accumulated steps -- match far
 * more tightly). The middle assertions use a looser tolerance to account
 * for this expected drift; it doesn't matter for {@link SubtractFt4}'s
 * purpose (approximate cancellation, not bit-exact reconstruction).
 */
class Ft4WaveTest {
    private static final int[] ITONE = {
        0, 1, 3, 2, 0, 2, 2, 0, 1, 1, 3, 1, 2, 1, 3, 1, 1, 0, 2, 2, 0, 3, 2, 3, 1, 2, 1, 0, 1, 3,
        0, 1, 0, 1, 0, 2, 3, 3, 0, 3, 3, 3, 2, 3, 1, 3, 3, 0, 3, 1, 1, 2, 3, 2, 3, 2, 3, 3, 2, 0,
        1, 2, 2, 0, 2, 0, 2, 3, 1, 0, 1, 1, 3, 2, 2, 2, 0, 1, 1, 0, 0, 2, 0, 1, 1, 1, 1, 0, 1, 3,
        1, 1, 1, 0, 3, 0, 1, 3, 0, 3, 2, 0, 1
    };

    @Test
    void matchesRealWaveformAtStartMiddleAndEnd() {
        double[][] wave = Ft4Wave.genFt4Wave(ITONE, 576, 12000.0, 1500.0);
        assertEquals(60480, wave[0].length);

        assertSample(wave, 0, 0.00000000, 0.00000000, 1e-5);
        assertSample(wave, 1, 0.00000527, 0.00000527, 1e-5);
        assertSample(wave, 9, 0.00042587, 0.00042587, 1e-5);
        assertSample(wave, 19, -0.00189669, 0.00189669, 1e-5);

        assertSample(wave, 30229, -0.84923720, -0.52801150, 2e-4);
        assertSample(wave, 30239, 0.69930041, -0.71482790, 2e-4);
        assertSample(wave, 30249, 0.54652399, 0.83744341, 2e-4);

        assertSample(wave, 60460, -0.00297183, 0.00000008, 1e-5);
        assertSample(wave, 60469, -0.00063612, -0.00063608, 1e-5);
        assertSample(wave, 60479, 0.00000527, -0.00000527, 1e-5);
    }

    private static void assertSample(double[][] wave, int index, double re, double im, double tol) {
        assertEquals(re, wave[0][index], tol, "re[" + index + "]");
        assertEquals(im, wave[1][index], tol, "im[" + index + "]");
    }
}
