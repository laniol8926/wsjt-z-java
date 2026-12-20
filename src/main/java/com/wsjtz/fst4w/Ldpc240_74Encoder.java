package com.wsjtz.fst4w;

/**
 * Systematic encoder for FST4W's (240,74) LDPC code, ported from {@code
 * encode240_74.f90}. Structurally identical to {@code
 * com.wsjtz.fst4.Ldpc240_101Encoder} (19-hex-char generator rows, 2 bits
 * from the last hex digit instead of 1, since 74 = 18*4+2). Not a TX
 * feature here: {@link Fst4wCandidateDecoder} re-encodes the decoded
 * message to regenerate the expected channel tones for the post-decode
 * SNR estimate, the same load-bearing-but-not-TX role played in phase 10.
 */
final class Ldpc240_74Encoder {
    private Ldpc240_74Encoder() {}

    private static final int[][] GEN = unpackGenerator();

    /** @param message 74 bits (0/1) @return 240-bit codeword (systematic: bits 0..73 = message) */
    static int[] encode(int[] message) {
        int[] codeword = new int[Ldpc240_74Tables.N];
        System.arraycopy(message, 0, codeword, 0, Ldpc240_74Tables.K);

        for (int i = 0; i < Ldpc240_74Tables.M; i++) {
            int sum = 0;
            for (int j = 0; j < Ldpc240_74Tables.K; j++) {
                sum += message[j] * GEN[i][j];
            }
            codeword[Ldpc240_74Tables.K + i] = sum & 1;
        }
        return codeword;
    }

    private static int[][] unpackGenerator() {
        int m = Ldpc240_74Tables.M;
        int k = Ldpc240_74Tables.K;
        int[][] gen = new int[m][k];
        for (int i = 0; i < m; i++) {
            String row = Ldpc240_74Tables.GEN_HEX[i];
            for (int j = 0; j < 19; j++) {
                int nibble = Integer.parseInt(row.substring(j, j + 1), 16);
                int ibmax = j == 18 ? 2 : 4;
                for (int jj = 1; jj <= ibmax; jj++) {
                    int icol = j * 4 + jj; // 1-indexed column, matching the original
                    if (((nibble >> (4 - jj)) & 1) != 0) {
                        gen[i][icol - 1] = 1;
                    }
                }
            }
        }
        return gen;
    }
}
