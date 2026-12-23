package com.wsjtz.android;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Uses a fresh {@code new WaterfallData()} rather than {@code WaterfallData.get()} so each test gets its own history/accumulators instead of sharing the process-wide singleton. */
class WaterfallDataTest {
    @Test
    void latestRowReflectsTheMostRecentlyPushedRow() {
        WaterfallData data = new WaterfallData();
        data.pushRow(new double[]{1, 2, 3});
        data.pushRow(new double[]{4, 5, 6});
        assertEquals(6.0, data.latestRow()[2]);
        assertEquals(2, data.filledRows());
    }

    @Test
    void nAvgCommitsOneRowOnlyAfterNPushes() {
        WaterfallData data = new WaterfallData();
        data.setNAvg(3);
        data.pushRow(new double[]{0});
        data.pushRow(new double[]{3});
        assertEquals(0, data.filledRows()); // still waiting on the 3rd push
        data.pushRow(new double[]{9});
        assertEquals(1, data.filledRows());
        assertEquals(4.0, data.latestRow()[0]); // (0+3+9)/3
    }

    @Test
    void cumulativeRowTracksThePerBinMaximum() {
        WaterfallData data = new WaterfallData();
        data.pushRow(new double[]{1, 9});
        data.pushRow(new double[]{5, 2});
        assertEquals(5.0, data.cumulativeRow()[0]);
        assertEquals(9.0, data.cumulativeRow()[1]);
    }

    @Test
    void linearAvgRowIsTheRunningMean() {
        WaterfallData data = new WaterfallData();
        data.pushRow(new double[]{2});
        data.pushRow(new double[]{4});
        data.pushRow(new double[]{9});
        assertEquals(5.0, data.linearAvgRow()[0]); // (2+4+9)/3
    }

    @Test
    void referenceRowFreezesAtCaptureTime() {
        WaterfallData data = new WaterfallData();
        data.pushRow(new double[]{1});
        data.captureReference();
        data.pushRow(new double[]{99});
        assertEquals(1.0, data.referenceRow()[0]);
    }

    @Test
    void clearHistoryResetsRowsAndEveryAccumulator() {
        WaterfallData data = new WaterfallData();
        data.pushRow(new double[]{1, 2});
        data.pushRow(new double[]{3, 4});
        data.captureReference();
        data.clearHistory();
        assertEquals(0, data.filledRows());
        assertEquals(0.0, data.cumulativeRow()[0]); // latestRow() falls back to an all-zero row once history is empty
        assertEquals(0.0, data.linearAvgRow()[0]);
        assertEquals(0.0, data.referenceRow()[0]);
    }

    @Test
    void replayIntoVisitsEveryRowOldestFirst() {
        WaterfallData data = new WaterfallData();
        data.pushRow(new double[]{1});
        data.pushRow(new double[]{2});
        data.pushRow(new double[]{3});
        StringBuilder order = new StringBuilder();
        data.replayInto(row -> order.append((int) row[0]));
        assertEquals("123", order.toString());
    }
}
