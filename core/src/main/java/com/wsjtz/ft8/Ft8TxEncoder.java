package com.wsjtz.ft8;

import com.wsjtz.ft8.ldpc.Ldpc174_91Encoder;
import com.wsjtz.ft8.message.Packjt77;

/**
 * Public FT8 Tx entry point: message text in, synthesized audio out. Packs
 * via {@link Packjt77}, LDPC(174,91)-encodes via {@link Ldpc174_91Encoder},
 * maps to the 79 channel tones (same Costas/Gray mapping {@code
 * com.wsjtz.cli.Ft8Encode} verified against the real compiled {@code
 * ft8code} tool), then synthesizes the GFSK Tx waveform via {@link
 * Ft8Wave}.
 */
public final class Ft8TxEncoder {
    public static final int NSYM = 79;
    public static final int NSPS = 1920;
    public static final double BT = 2.0;
    public static final double FSAMPLE_HZ = 12000.0;
    public static final double TX_DURATION_SECONDS = NSYM * NSPS / FSAMPLE_HZ;

    private static final int[] ICOS7 = {3, 1, 4, 0, 6, 5, 2};
    private static final int[] GRAYMAP = {0, 1, 3, 2, 5, 6, 4, 7};

    private Ft8TxEncoder() {}

    /** Packs {@code message} and returns its 79 channel tones (0-7). */
    public static int[] tonesForMessage(String message) {
        Packjt77.PackResult packed = new Packjt77().pack(message);
        int[] codeword = Ldpc174_91Encoder.encode(packed.bits);
        return toneFromCodeword(codeword);
    }

    /** Synthesizes the real-valued (mono) GFSK Tx waveform for a tone sequence, offset to audio frequency {@code f0Hz}. */
    public static double[] synthesizeWave(int[] itone, double f0Hz) {
        return Ft8Wave.synthesize(itone, NSPS, BT, FSAMPLE_HZ, f0Hz);
    }

    public static int[] toneFromCodeword(int[] codeword) {
        int[] itone = new int[NSYM];
        for (int i = 0; i < 7; i++) {
            itone[i] = ICOS7[i];
            itone[36 + i] = ICOS7[i];
            itone[NSYM - 7 + i] = ICOS7[i];
        }
        int k = 7;
        for (int j = 1; j <= 58; j++) {
            int i = 3 * j - 2; // 1-indexed codeword bit position
            k = k + 1;
            if (j == 30) {
                k = k + 7;
            }
            int indx = codeword[i - 1] * 4 + codeword[i] * 2 + codeword[i + 1];
            itone[k - 1] = GRAYMAP[indx];
        }
        return itone;
    }
}
