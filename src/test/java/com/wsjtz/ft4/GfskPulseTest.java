package com.wsjtz.ft4;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link GfskPulse#pulse} against real compiled {@code gfsk_pulse}
 * output (which calls gfortran's intrinsic {@code erf}) at a representative
 * sample of points across the full 1728-entry pulse table {@code
 * gen_ft4wave.f90} builds ({@code nsps=576}), tolerating the Abramowitz-
 * Stegun approximation's ~1.5e-7 max error.
 */
class GfskPulseTest {
    private static final int NSPS = 576;

    @Test
    void matchesRealGfskPulseAcrossTheTable() {
        assertPulse(1, 0.000000000);
        assertPulse(100, 0.000000000);
        assertPulse(300, 0.000149459);
        assertPulse(500, 0.159681439);
        assertPulse(700, 0.947884023);
        assertPulse(850, 0.999796689);
        assertPulse(864, 0.999839008);
        assertPulse(900, 0.999508619);
        assertPulse(1100, 0.752164006);
        assertPulse(1300, 0.026242912);
        assertPulse(1600, 0.000000000);
        assertPulse(1728, 0.000000000);
    }

    private static void assertPulse(int i, double expected) {
        double tt = (i - 1.5 * NSPS) / NSPS;
        assertEquals(expected, GfskPulse.pulse(1.0, tt), 2e-7, "index " + i);
    }
}
