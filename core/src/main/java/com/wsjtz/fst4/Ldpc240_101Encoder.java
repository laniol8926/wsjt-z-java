package com.wsjtz.fst4;

/**
 * Systematic encoder for the (240,101) LDPC code, ported from {@code
 * encode240_101.f90}. Not a TX feature here: {@link Fst4CandidateDecoder}
 * re-encodes the decoded message to regenerate the expected channel
 * tones for the post-decode SNR estimate, the same load-bearing-but-
 * not-TX role {@code QraEncoder} played for Q65's Es/No estimate.
 */
final class Ldpc240_101Encoder {
    private Ldpc240_101Encoder() {}

    private static final int[][] GEN = unpackGenerator();

    /** @param message 101 bits (0/1) @return 240-bit codeword (systematic: bits 0..100 = message) */
    static int[] encode(int[] message) {
        int[] codeword = new int[Ldpc240_101Tables.N];
        System.arraycopy(message, 0, codeword, 0, Ldpc240_101Tables.K);

        for (int i = 0; i < Ldpc240_101Tables.M; i++) {
            int sum = 0;
            for (int j = 0; j < Ldpc240_101Tables.K; j++) {
                sum += message[j] * GEN[i][j];
            }
            codeword[Ldpc240_101Tables.K + i] = sum & 1;
        }
        return codeword;
    }

    private static int[][] unpackGenerator() {
        int m = Ldpc240_101Tables.M;
        int k = Ldpc240_101Tables.K;
        int[][] gen = new int[m][k];
        for (int i = 0; i < m; i++) {
            String row = Ldpc240_101Tables.GEN_HEX[i];
            for (int j = 0; j < 26; j++) {
                int nibble = Integer.parseInt(row.substring(j, j + 1), 16);
                int ibmax = j == 25 ? 1 : 4;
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
