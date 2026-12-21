package com.wsjtz.ft8.ldpc;

import com.wsjtz.crc.Crc14;

/**
 * Port of WSJT-Z's {@code lib/ft8/encode174_91.f90}: adds a 14-bit CRC to a
 * 77-bit message and returns the full 174-bit codeword (91 message+CRC bits
 * followed by 83 LDPC parity bits).
 *
 * <p>The original computes its CRC via a boost-based C++ routine
 * ({@code crc14.cpp}); this port uses {@link Crc14} instead (the pure
 * Fortran {@code get_crc14} algorithm), verified during this port to produce
 * the identical 14-bit value for the same message against the real compiled
 * original.
 */
public final class Ldpc174_91Encoder {
    private static final int[][] GEN = buildGeneratorMatrix();

    private Ldpc174_91Encoder() {}

    public static int[] encode(int[] message77) {
        if (message77.length != 77) {
            throw new IllegalArgumentException("message77 must be exactly 77 bits");
        }
        int crc = Crc14.computeFor77BitMessage(message77);
        int[] message = new int[91];
        System.arraycopy(message77, 0, message, 0, 77);
        for (int b = 0; b < 14; b++) {
            message[77 + b] = (crc >> (13 - b)) & 1;
        }

        return encodeNoCrc(message);
    }

    /**
     * Port of WSJT-Z's {@code lib/ft8/encode174_91_nocrc.f90}: a 91-bit
     * message (already including its 14-bit CRC, or an arbitrary 91-bit
     * vector -- {@code osd174_91.f90} calls this on unit vectors to build
     * its generator matrix) straight to a 174-bit codeword, with no CRC
     * computation step. Uses the same generator table as {@link #encode}.
     */
    public static int[] encodeNoCrc(int[] message) {
        if (message.length != 91) {
            throw new IllegalArgumentException("message must be exactly 91 bits");
        }
        int[] codeword = new int[174];
        System.arraycopy(message, 0, codeword, 0, 91);
        for (int i = 0; i < 83; i++) {
            int sum = 0;
            for (int j = 0; j < 91; j++) {
                sum += message[j] * GEN[i][j];
            }
            codeword[91 + i] = sum % 2;
        }
        return codeword;
    }

    /**
     * Expands the 83 x 23-hex-digit generator rows into an 83x91 bit matrix,
     * exactly as encode174_91.f90's one-time initialization does: each hex
     * digit contributes its top-4 bits MSB-first, except the 23rd (last)
     * digit of each row, which only contributes its top 3 bits (22*4+3=91).
     */
    private static int[][] buildGeneratorMatrix() {
        String[] hexRows = Ldpc174_91Tables.GENERATOR_HEX;
        int[][] gen = new int[83][91];
        for (int row = 0; row < 83; row++) {
            String hex = hexRows[row];
            for (int j = 1; j <= 23; j++) {
                int istr = Character.digit(hex.charAt(j - 1), 16);
                int ibmax = (j == 23) ? 3 : 4;
                for (int jj = 1; jj <= ibmax; jj++) {
                    int icol = (j - 1) * 4 + jj; // 1-indexed, 1..91
                    int bit = 4 - jj;
                    if (((istr >> bit) & 1) != 0) {
                        gen[row][icol - 1] = 1;
                    }
                }
            }
        }
        return gen;
    }
}
