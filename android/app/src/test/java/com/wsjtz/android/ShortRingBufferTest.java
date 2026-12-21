package com.wsjtz.android;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

class ShortRingBufferTest {
    @Test
    void snapshotPadsWithZerosWhenNotEnoughDataYet() {
        ShortRingBuffer ring = new ShortRingBuffer(1000);
        ring.append(new short[] {1, 2, 3, 4}, 4);

        short[] snapshot = ring.snapshotLast(10);

        assertArrayEquals(new short[] {0, 0, 0, 0, 0, 0, 1, 2, 3, 4}, snapshot);
    }

    @Test
    void snapshotReturnsMostRecentSamplesWhenFull() {
        ShortRingBuffer ring = new ShortRingBuffer(1000);
        short[] data = new short[10];
        for (int i = 0; i < 10; i++) {
            data[i] = (short) i;
        }
        ring.append(data, 10);

        short[] snapshot = ring.snapshotLast(4);

        assertArrayEquals(new short[] {6, 7, 8, 9}, snapshot);
    }

    @Test
    void discardsOldestSamplesBeyondMaxSamples() {
        ShortRingBuffer ring = new ShortRingBuffer(5);
        short[] data = new short[10];
        for (int i = 0; i < 10; i++) {
            data[i] = (short) i;
        }
        ring.append(data, 10);

        short[] snapshot = ring.snapshotLast(5);

        assertArrayEquals(new short[] {5, 6, 7, 8, 9}, snapshot);
    }
}
