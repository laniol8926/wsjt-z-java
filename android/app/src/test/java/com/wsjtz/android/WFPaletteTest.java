package com.wsjtz.android;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

class WFPaletteTest {
    @Test
    void parsesRealAppPalFormat() {
        WFPalette palette = WFPalette.parse("  0;  0;  0\n255;255;255\n");
        assertEquals(Arrays.asList(0x000000, 0xFFFFFF), palette.points());
    }

    @Test
    void ignoresBlankLinesAndMalformedTriplets() {
        WFPalette palette = WFPalette.parse("0;0;0\n\n255;255;255\nnotacolour\n");
        assertEquals(Arrays.asList(0x000000, 0xFFFFFF), palette.points());
    }

    @Test
    void interpolateStartsAtTheFirstControlPointAndEndsVeryCloseToTheLast() {
        // Same "evenly spaced over 256 steps" bucketing as the real app's own
        // WFPalette::interpolate(): the very last step rounds just short of
        // the final control point (254 rather than 255 here) because step
        // 255 falls in the last whole bucket, not past it -- reproduced
        // faithfully rather than "fixed", since that's the real algorithm.
        WFPalette palette = WFPalette.parse("0;0;0\n255;255;255\n");
        int[] lut = palette.interpolate();
        assertEquals(256, lut.length);
        assertEquals(0x000000, lut[0]);
        assertEquals(true, ((lut[255] >> 16) & 0xFF) >= 250);
    }

    @Test
    void interpolateIsMonotonicForATwoPointGreyscaleRamp() {
        WFPalette palette = WFPalette.parse("0;0;0\n255;255;255\n");
        int[] lut = palette.interpolate();
        for (int i = 1; i < lut.length; i++) {
            int prevRed = (lut[i - 1] >> 16) & 0xFF;
            int red = (lut[i] >> 16) & 0xFF;
            assertEquals(true, red >= prevRed);
        }
    }

    @Test
    void interpolatePassesThroughAMiddleControlPoint() {
        // Three evenly-spaced points over 256 steps land the middle one near index 128,
        // same "evenly spaced, interpolate between consecutive points" shape as the
        // real app's WFPalette::interpolate().
        WFPalette palette = WFPalette.parse("0;0;0\n0;255;0\n255;0;0\n");
        int[] lut = palette.interpolate();
        int mid = lut[128];
        int midGreen = (mid >> 8) & 0xFF;
        assertEquals(true, midGreen > 200);
    }

    @Test
    void singleColourIsPaddedToARampFromBlack() {
        WFPalette palette = WFPalette.parse("255;0;0\n");
        assertEquals(Arrays.asList(0x000000, 0xFF0000), palette.points());
    }

    @Test
    void roundTripsThroughPalText() {
        WFPalette palette = WFPalette.parse("10;20;30\n200;100;0\n");
        WFPalette reparsed = WFPalette.parse(palette.toPalText());
        assertEquals(palette.points(), reparsed.points());
    }
}
