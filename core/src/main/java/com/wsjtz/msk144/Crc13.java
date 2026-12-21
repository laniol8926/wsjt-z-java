package com.wsjtz.msk144;

/**
 * Port of {@code lib/crc13.cpp}'s {@code boost::augmented_crc<13,
 * 0x15D7>}, used by {@code lib/ft8/chkcrc13a.f90} to check MSK144's
 * (128,90) LDPC codeword. Unlike FT8's CRC14 (which has both a boost
 * C++ implementation and an independent pure-Fortran one to cross-check
 * against), no pure-Fortran CRC13 exists in the original source -- this
 * is ported directly from the standard "augmented" CRC definition
 * (MSB-first, non-reflected, the message conceptually extended with
 * 13 zero bits before polynomial division) and verified against real
 * compiled {@code crc13.cpp} output via golden vectors.
 */
final class Crc13 {
    private static final int WIDTH = 13;
    private static final int POLY = 0x15D7;
    private static final int MASK = (1 << WIDTH) - 1;

    private Crc13() {}

    /**
     * @param data bytes, MSB-first within each byte.
     *
     * <p>Despite the "augmented" name, boost's actual implementation
     * (for a width not a multiple of 8, as 13 isn't) is purely
     * byte-wise, with no extra bit-level zero-padding step beyond the
     * given bytes themselves -- confirmed directly against real
     * compiled {@code crc13.cpp} output: a naive bit-at-a-time CRC that
     * additionally appended 13 zero bits (a reasonable first guess at
     * "augmented") did not match, and removing that extra step did.
     */
    static int compute(byte[] data) {
        int reg = 0;
        for (byte b : data) {
            for (int bitPos = 7; bitPos >= 0; bitPos--) {
                int bit = (b >> bitPos) & 1;
                reg = step(reg, bit);
            }
        }
        return reg;
    }

    private static int step(int reg, int bit) {
        int msb = (reg >>> (WIDTH - 1)) & 1;
        int next = ((reg << 1) | bit) & MASK;
        if (msb == 1) {
            next ^= POLY;
        }
        return next;
    }

    /** @param message77 the 77-bit message (0/1 values), computes the
     *  13-bit CRC with the CRC field itself (and byte-boundary padding
     *  up to 96 bits) treated as zero, matching {@code chkcrc13a.f90}'s
     *  own packing exactly. */
    static int computeForMessage77(int[] message77) {
        byte[] bytes = new byte[12]; // 96 bits: 77 message + 19 zero bits
        for (int i = 0; i < 77; i++) {
            if (message77[i] != 0) {
                bytes[i / 8] |= (byte) (1 << (7 - (i % 8)));
            }
        }
        return compute(bytes);
    }
}
