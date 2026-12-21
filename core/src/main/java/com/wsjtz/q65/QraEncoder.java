package com.wsjtz.q65;

/**
 * GF(64) Repeat-and-Accumulate encoder for the QRA(15,65) code (grouping
 * factor a=1 only -- the only path this code uses), ported from
 * {@code qra_encode} in {@code qracodes.c}, plus the CRC-12 used to
 * protect/verify the message (ported from {@code _q65_crc12} in
 * {@code q65.c}).
 *
 * <p>Not a TX feature: {@link Q65Decoder} re-encodes the decoded message
 * after a successful decode to reconstruct the full codeword, which
 * {@code q65_esnodb_fastfading} needs to estimate the result's SNR.
 */
final class QraEncoder {
    private QraEncoder() {}

    /**
     * Encodes a full K=15 raw-symbol vector (13 message symbols + 2 CRC-12
     * symbols) into the raw N=65 codeword (systematic symbols followed by
     * 50 check symbols). Mirrors {@code qra_encode}'s {@code a==1} branch.
     */
    static int[] encode(int[] x) {
        int[] y = new int[QraCode.N];
        System.arraycopy(x, 0, y, 0, QraCode.K);

        int chk = 0;
        for (int k = 0; k < QraCode.NC; k++) {
            int t = x[QraCode.ACC_INPUT_IDX[k]];
            if (t != 0) {
                int e = (QraCode.GFLOG[t] + QraCode.ACC_INPUT_WLOG[k]) % (QraCode.M - 1);
                t = QraCode.GFEXP[e];
                chk ^= t;
            }
            y[QraCode.K + k] = chk;
        }
        return y;
    }

    // CRC-12 generator polynomial x^12+x^11+x^3+x^2+x+1 (0xF01, MSB=a0 LSB=a11).
    private static final int CRC12_GEN_POL = 0xF01;

    /**
     * Computes the 12-bit CRC over {@code sz} six-bit symbols, MSB-first
     * per symbol, bit-at-a-time (non-reflected), exactly as
     * {@code _q65_crc12}. Returns the two 6-bit halves: result[0] = low 6
     * bits, result[1] = high 6 bits of the 12-bit register.
     */
    static int[] crc12(int[] x, int sz) {
        int sr = 0;
        for (int k = 0; k < sz; k++) {
            int t = x[k];
            for (int j = 0; j < 6; j++) {
                if (((t ^ sr) & 1) != 0) {
                    sr = (sr >>> 1) ^ CRC12_GEN_POL;
                } else {
                    sr = sr >>> 1;
                }
                t >>= 1;
            }
        }
        return new int[] {sr & 0x3F, sr >>> 6};
    }
}
