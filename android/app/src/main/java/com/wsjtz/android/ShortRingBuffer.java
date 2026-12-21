package com.wsjtz.android;

/**
 * Thread-safe circular buffer of 16-bit PCM samples, newest data at the
 * end, bounded to maxSamples. No android.* dependency -- plain-JVM
 * testable, same shape as the Python port's _RingBuffer in live_capture.py.
 */
final class ShortRingBuffer {
    private short[] buf = new short[0];
    private final int maxSamples;

    ShortRingBuffer(int maxSamples) {
        this.maxSamples = maxSamples;
    }

    synchronized void append(short[] data, int length) {
        short[] combined = new short[buf.length + length];
        System.arraycopy(buf, 0, combined, 0, buf.length);
        System.arraycopy(data, 0, combined, buf.length, length);
        int overflow = combined.length - maxSamples;
        if (overflow > 0) {
            buf = new short[combined.length - overflow];
            System.arraycopy(combined, overflow, buf, 0, buf.length);
        } else {
            buf = combined;
        }
    }

    /** The most recent n samples, zero-padded at the front if not enough data yet. */
    synchronized short[] snapshotLast(int n) {
        short[] result = new short[n];
        int have = buf.length;
        if (have >= n) {
            System.arraycopy(buf, have - n, result, 0, n);
        } else {
            System.arraycopy(buf, 0, result, n - have, have);
        }
        return result;
    }
}
