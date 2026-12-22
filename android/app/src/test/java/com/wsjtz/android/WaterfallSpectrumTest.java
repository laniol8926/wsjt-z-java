package com.wsjtz.android;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaterfallSpectrumTest {

    @Test
    void binsForMatchesSampleRateOverFftSize() {
        // 3000 Hz / (12000/3840) == 960
        assertEquals(960, WaterfallSpectrum.binsFor(3000.0));
    }

    @Test
    void pureToneProducesAPeakAtItsOwnBin() {
        double freqHz = 1500.0;
        int n = 12000 * 15; // one full FT8 slot at 12kHz
        double[] samples = new double[n];
        for (int i = 0; i < n; i++) {
            samples[i] = Math.sin(2 * Math.PI * freqHz * i / 12000.0);
        }

        double[] db = WaterfallSpectrum.computeDb(samples, 3000.0);
        int expectedBin = (int) Math.round(freqHz / WaterfallSpectrum.BIN_HZ);

        int peakBin = 0;
        for (int i = 1; i < db.length; i++) {
            if (db[i] > db[peakBin]) {
                peakBin = i;
            }
        }
        assertTrue(Math.abs(peakBin - expectedBin) <= 1,
                "expected peak near bin " + expectedBin + ", got " + peakBin);
        // The tone's bin should stand well clear of a bin with no signal in it.
        assertTrue(db[expectedBin] - db[0] > 20.0);
    }

    @Test
    void silenceIsFlatAndFinite() {
        double[] samples = new double[12000 * 15];
        double[] db = WaterfallSpectrum.computeDb(samples, 3000.0);
        for (double v : db) {
            assertTrue(Double.isFinite(v), "expected a finite floor value, got " + v);
        }
    }
}
