package com.wsjtz.ft4;

import com.wsjtz.ft8.ldpc.Ldpc174_91Encoder;

/**
 * Port of WSJT-Z's {@code gen_ft4wave.f90}'s {@code
 * get_ft4_tones_from_77bits} entry point: regenerates the 103 channel
 * tones a message would have been sent as, needed by {@link SubtractFt4}
 * to synthesize the reference waveform to subtract. Re-applies the {@code
 * rvec} XOR whitening ({@link Ft4CandidateDecoder}'s {@code RVEC} already
 * undoes it once after a successful decode; this reverses that, exactly as
 * the original's entry point does on the caller's already-unscrambled
 * bits) and reuses {@link Ldpc174_91Encoder#encode} directly -- the same
 * (174,91) LDPC code FT8 uses.
 */
final class Ft4Message {
    private static final int ND = 87;
    private static final int[] ICOS4A = {0, 1, 3, 2};
    private static final int[] ICOS4B = {1, 0, 2, 3};
    private static final int[] ICOS4C = {2, 3, 1, 0};
    private static final int[] ICOS4D = {3, 2, 0, 1};
    private static final int[] GRAYMAP = {0, 1, 3, 2};

    private Ft4Message() {}

    static int[] tonesFromMessage77(int[] message77Unscrambled) {
        int[] msgbits = new int[77];
        for (int i = 0; i < 77; i++) {
            msgbits[i] = (message77Unscrambled[i] + Ft4CandidateDecoder.RVEC[i]) % 2;
        }

        int[] codeword = Ldpc174_91Encoder.encode(msgbits);

        int[] itmp = new int[ND];
        for (int i = 1; i <= ND; i++) {
            int is = codeword[2 * i - 1] + 2 * codeword[2 * i - 2];
            itmp[i - 1] = GRAYMAP[is];
        }

        int[] tone = new int[103];
        System.arraycopy(ICOS4A, 0, tone, 0, 4);
        System.arraycopy(itmp, 0, tone, 4, 29);
        System.arraycopy(ICOS4B, 0, tone, 33, 4);
        System.arraycopy(itmp, 29, tone, 37, 29);
        System.arraycopy(ICOS4C, 0, tone, 66, 4);
        System.arraycopy(itmp, 58, tone, 70, 29);
        System.arraycopy(ICOS4D, 0, tone, 99, 4);
        return tone;
    }
}
