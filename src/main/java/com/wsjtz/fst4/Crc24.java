package com.wsjtz.fst4;

/**
 * 24-bit CRC shared by FST4's (240,101) code and FST4W's (240,74) code,
 * ported from {@code get_crc24.f90}: a 25-stage LFSR-style polynomial
 * division (generator polynomial 0x100065b), identical in spirit to
 * every prior phase's bit-shift-register CRC. Public: {@code
 * com.wsjtz.fst4w} calls this with {@code len=74} directly, the same
 * subroutine the original calls with {@code len=101} for FST4 and
 * {@code len=74} for FST4W.
 */
public final class Crc24 {
    private Crc24() {}

    // polynomial for 24-bit CRC 0x100065b, 25 bits (leading 1 implicit in the LFSR structure)
    private static final int[] P = {
        1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 0, 0, 1, 0, 1, 1, 0, 1, 1
    };

    /**
     * @param mc {@code len} bits (0/1), 1-indexed semantics preserved
     *     directly: to compute a fresh CRC over a message, the trailing
     *     24 bits (positions {@code len-24..len-1}) should be zero
     *     before the call; to verify a received message+CRC, pass it as
     *     received -- the result is 0 iff consistent.
     */
    public static int compute(int[] mc, int len) {
        int[] r = new int[25];
        System.arraycopy(mc, 0, r, 0, 25);

        for (int i = 0; i <= len - 25; i++) {
            r[24] = mc[i + 24];
            if (r[0] == 1) {
                for (int k = 0; k < 25; k++) {
                    r[k] = (r[k] + P[k]) & 1;
                }
            }
            // circular left shift by 1
            int first = r[0];
            System.arraycopy(r, 1, r, 0, 24);
            r[24] = first;
        }

        int ncrc = 0;
        for (int k = 0; k < 24; k++) {
            ncrc = (ncrc << 1) | r[k];
        }
        return ncrc;
    }
}
