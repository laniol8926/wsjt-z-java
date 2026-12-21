package com.wsjtz.android;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SlotTimingTest {
    @Test
    void periodSecondsForKnownModes() {
        assertEquals(15.0, SlotTiming.periodSecondsForMode("FT8"));
        assertEquals(7.5, SlotTiming.periodSecondsForMode("FT4"));
    }

    @Test
    void periodSecondsRejectsUnknownMode() {
        assertThrows(IllegalArgumentException.class, () -> SlotTiming.periodSecondsForMode("FT2"));
    }

    @Test
    void nextSlotBoundaryRoundsUpToTheNextMultiple() {
        assertEquals(0L, SlotTiming.nextSlotBoundaryMillis(0, 15.0));
        assertEquals(15_000L, SlotTiming.nextSlotBoundaryMillis(1_000, 15.0));
        assertEquals(15_000L, SlotTiming.nextSlotBoundaryMillis(14_999, 15.0));
        assertEquals(15_000L, SlotTiming.nextSlotBoundaryMillis(15_000, 15.0));
        assertEquals(105_000L, SlotTiming.nextSlotBoundaryMillis(100_000, 7.5));
    }

    @Test
    void samplesForPeriodMatchesSampleRate() {
        assertEquals(15 * 12000, SlotTiming.samplesForPeriod(15.0));
        assertEquals((int) (7.5 * 12000), SlotTiming.samplesForPeriod(7.5));
    }
}
