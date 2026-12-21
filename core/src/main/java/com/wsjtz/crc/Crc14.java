package com.wsjtz.crc;

/**
 * Port of WSJT-Z's {@code lib/ft8/get_crc14.f90} -- a pure bit-serial CRC14
 * long division. The polynomial and shift-register recurrence are ported
 * 1:1; the layout used by {@link #computeFor77BitMessage} and
 * {@link #checkMessageWithCrc} (77 message bits + 5 zero-padding bits + 14
 * CRC bits = 96 total) was verified bit-for-bit against the real compiled
 * Fortran encoder (which computes its CRC via a different, boost-based C++
 * routine) during this port -- both produce the identical 14-bit value for
 * the same message, confirming this is the correct, consistent layout.
 */
public final class Crc14 {
    private static final int[] POLY = {1, 1, 0, 0, 1, 1, 1, 0, 1, 0, 1, 0, 1, 1, 1};

    private Crc14() {}

    /**
     * Direct port of {@code get_crc14.f90}. {@code mc} holds {@code len} bits
     * (each 0 or 1), 0-indexed here (the original Fortran is 1-indexed).
     * Returns the 14-bit remainder, MSB-first.
     */
    public static int crc(int[] mc, int len) {
        int[] r = new int[15];
        System.arraycopy(mc, 0, r, 0, 15);
        for (int i = 0; i <= len - 15; i++) {
            r[14] = mc[i + 14];
            if (r[0] == 1) {
                for (int k = 0; k < 15; k++) {
                    r[k] = (r[k] + POLY[k]) & 1;
                }
            }
            int[] shifted = new int[15];
            for (int k = 0; k < 15; k++) {
                shifted[k] = r[(k + 1) % 15];
            }
            r = shifted;
        }
        int value = 0;
        for (int k = 0; k < 14; k++) {
            value = (value << 1) | r[k];
        }
        return value;
    }

    /**
     * Computes the CRC14 to store as the trailing 14 bits of a 91-bit
     * message+CRC block, for a 77-bit message.
     */
    public static int computeFor77BitMessage(int[] message77) {
        int[] m96 = new int[96];
        System.arraycopy(message77, 0, m96, 0, 77);
        return crc(m96, 96);
    }

    /**
     * Returns true if a 91-bit message+CRC block (positions 0..76 = message,
     * 77..90 = CRC) is internally consistent.
     */
    public static boolean checkMessageWithCrc(int[] message91) {
        int[] m96 = new int[96];
        System.arraycopy(message91, 0, m96, 0, 77);
        System.arraycopy(message91, 77, m96, 82, 14);
        return crc(m96, 96) == 0;
    }
}
