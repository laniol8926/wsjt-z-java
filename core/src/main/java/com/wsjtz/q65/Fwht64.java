package com.wsjtz.q65;

/**
 * Fast Walsh-Hadamard Transform, fixed at size 64 (the only size this
 * project needs, since Q65's QRA code is always over GF(64)). Used by
 * {@link QraExtrinsicDecoder} to convolve probability distributions over
 * GF(64) in O(M log M) instead of O(M^2) -- see {@code npfwht.c} in the
 * WSJT-Z source, whose per-size unrolled butterfly networks this
 * generalizes into one size-64 implementation (verified to behave
 * identically rather than transcribed line-by-line).
 */
final class Fwht64 {
    private Fwht64() {}

    static final int SIZE = 64;

    /** In-place Walsh-Hadamard transform of a length-64 array. */
    static void transform(float[] a) {
        transform(a, 0);
    }

    /** In-place Walsh-Hadamard transform of the length-64 window at {@code offset}. */
    static void transform(float[] a, int offset) {
        for (int len = 1; len < SIZE; len <<= 1) {
            for (int i = 0; i < SIZE; i += len << 1) {
                for (int j = offset + i; j < offset + i + len; j++) {
                    float u = a[j];
                    float v = a[j + len];
                    a[j] = u + v;
                    a[j + len] = u - v;
                }
            }
        }
    }
}
