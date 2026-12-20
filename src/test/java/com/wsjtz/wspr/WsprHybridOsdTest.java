package com.wsjtz.wspr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * End-to-end check of the OSD fallback wiring {@link WsprCandidateDecoder}
 * now uses: real Fano decode fails on a real (deinterleaved) symbol array,
 * {@link OsdWspr} corrects it, and re-running Fano on the corrected
 * codeword (expressed as saturated symbols, exactly as {@code wsprd.c}
 * does) recovers the message -- the same real captured case {@link
 * OsdWsprTest} verifies at the {@code OsdWspr} level alone, carried one
 * step further through the real re-decode/unpack path.
 */
class WsprHybridOsdTest {
    private static final double[] FSYMBS = {
        44.0, 43.0, -35.0, 41.0, 71.0, 29.0, 14.0, 10.0, 26.0,
        -102.0, 8.0, -16.0, 59.0, 55.0, 11.0, 40.0, -61.0, 19.0,
        -48.0, -4.0, 16.0, 22.0, -79.0, -14.0, -13.0, -3.0, -23.0,
        36.0, 43.0, 52.0, -2.0, -2.0, -23.0, -23.0, 40.0, -15.0,
        -9.0, -14.0, 59.0, 24.0, 76.0, -3.0, -33.0, -19.0, 119.0,
        77.0, -7.0, -23.0, 59.0, 16.0, 38.0, -20.0, -97.0, -29.0,
        3.0, 70.0, 1.0, -53.0, 39.0, 60.0, 27.0, -51.0, -27.0,
        78.0, 51.0, 52.0, 66.0, 30.0, 33.0, 66.0, 106.0, 43.0,
        -33.0, 37.0, 57.0, -62.0, 49.0, -21.0, 25.0, 13.0, 24.0,
        8.0, -29.0, -38.0, 7.0, -1.0, -31.0, 16.0, -128.0, -31.0,
        -56.0, 69.0, 9.0, -4.0, -24.0, 55.0, -110.0, 19.0, 25.0,
        24.0, 54.0, 35.0, 45.0, -19.0, -88.0, -106.0, -10.0, -39.0,
        29.0, 53.0, 54.0, 94.0, 14.0, 56.0, 39.0, 76.0, 55.0,
        -56.0, 60.0, -40.0, 29.0, -26.0, -76.0, -26.0, 48.0, 119.0,
        -20.0, -14.0, 27.0, 70.0, 0.0, 5.0, -79.0, -47.0, 7.0,
        -78.0, 71.0, -34.0, 63.0, 6.0, -74.0, -46.0, 32.0, 31.0,
        -69.0, 63.0, -68.0, -11.0, 109.0, -15.0, -16.0, -114.0, 8.0,
        -53.0, 31.0, 105.0, -54.0, 1.0, 13.0, 36.0, 49.0, 99.0,
    };

    private static final int[][] METTAB = FanoMetricTable.build(0.45);
    private static final int DELTA = 60;
    private static final long MAXCYCLES = 10000;

    @Test
    void fanoAloneFailsOnThisRealSignal() {
        int[] symbols = new int[162];
        for (int i = 0; i < 162; i++) {
            symbols[i] = (int) Math.round(FSYMBS[i] + 128.0);
        }
        FanoDecoder.Result fano = FanoDecoder.decode(symbols, 81, METTAB, DELTA, MAXCYCLES);
        assertFalse(fano.success);
    }

    @Test
    void osdFallbackThenRefanoRecoversTheMessage() {
        OsdWspr.Result osd = OsdWspr.decode(FSYMBS, new int[162], 4);
        int[] correctedSymbols = new int[162];
        for (int i = 0; i < 162; i++) {
            correctedSymbols[i] = 255 * osd.codeword[i];
        }
        FanoDecoder.Result fano = FanoDecoder.decode(correctedSymbols, 81, METTAB, DELTA, MAXCYCLES);
        assertTrue(fano.success);

        WsprMessage.Unpacked unpacked = WsprMessage.unpack(fano.data, new WsprHashTable());
        assertTrue(unpacked.success);
        assertEquals("K1ABC FN42 37", unpacked.callLocPow);
    }
}
