package com.wsjtz.fst4;

import com.wsjtz.ft8.message.Packjt77;

/**
 * FST4's message layer: the fixed 77-bit {@code rvec} XOR whitening
 * applied before CRC-24/LDPC encoding (and undone on decode) -- the
 * same kind of whitening step already ported for FT4 (a separate,
 * independently-transcribed constant; nothing else is shared between
 * the two modes' message layers) -- plus tone regeneration for the
 * post-decode SNR estimate (ported from the shared logic in {@code
 * genfst4.f90}'s main body and its {@code get_fst4_tones_from_bits}
 * entry point).
 */
final class Fst4Message {
    private Fst4Message() {}

    private static final int[] RVEC = {
        0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 1, 1, 1, 1, 0, 1, 0, 0, 0, 1, 0, 0, 1, 1, 0, 1, 1, 0,
        1, 0, 0, 1, 0, 1, 1, 0, 0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 0, 0, 1, 1, 1, 1, 0, 0, 1, 0, 1,
        0, 1, 0, 1, 0, 1, 1, 0, 1, 1, 1, 1, 1, 0, 0, 0, 1, 0, 1
    };

    private static final int[] ISYNCWORD1 = {0, 1, 3, 2, 1, 0, 2, 3};
    private static final int[] ISYNCWORD2 = {2, 3, 1, 0, 3, 2, 0, 1};
    private static final int[] GRAYMAP = {0, 1, 3, 2};

    /** @param message101 101 decoded bits (77 whitened message bits + 24-bit CRC) */
    static Packjt77.UnpackResult unpack(int[] message101, Packjt77 packjt77) {
        int[] bits77 = new int[77];
        for (int i = 0; i < 77; i++) {
            bits77[i] = message101[i] ^ RVEC[i];
        }
        return packjt77.unpack(bits77);
    }

    /** @param message101 101 decoded bits @return the full 160-symbol tone sequence (0..3) */
    static int[] tonesFromMessage101(int[] message101) {
        int[] codeword = Ldpc240_101Encoder.encode(message101);
        int[] itmp = new int[120];
        for (int i = 0; i < 120; i++) {
            int is = codeword[2 * i + 1] + 2 * codeword[2 * i];
            itmp[i] = GRAYMAP[is];
        }

        int[] itone = new int[160];
        System.arraycopy(ISYNCWORD1, 0, itone, 0, 8);
        System.arraycopy(itmp, 0, itone, 8, 30);
        System.arraycopy(ISYNCWORD2, 0, itone, 38, 8);
        System.arraycopy(itmp, 30, itone, 46, 30);
        System.arraycopy(ISYNCWORD1, 0, itone, 76, 8);
        System.arraycopy(itmp, 60, itone, 84, 30);
        System.arraycopy(ISYNCWORD2, 0, itone, 114, 8);
        System.arraycopy(itmp, 90, itone, 122, 30);
        System.arraycopy(ISYNCWORD1, 0, itone, 152, 8);
        return itone;
    }
}
