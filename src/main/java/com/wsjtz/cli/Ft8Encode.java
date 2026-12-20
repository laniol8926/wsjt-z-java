package com.wsjtz.cli;

import com.wsjtz.ft8.ldpc.Ldpc174_91Encoder;
import com.wsjtz.ft8.message.Packjt77;

/**
 * Standalone CLI driver mirroring WSJT-Z's real {@code ft8code} example
 * program -- packs a message, LDPC(174,91)-encodes it, and prints the
 * same fields {@code ft8code} does (source-encoded 77 bits, 14-bit CRC,
 * 83 parity bits, and the 79 channel symbols/tones) for comparing this
 * project's encode path against the real compiled {@code ft8code}
 * binary. Not part of the ported application itself -- a verification
 * tool only, reusing {@link Packjt77#pack} and {@link Ldpc174_91Encoder
 * #encode} directly, plus the same Costas/Gray tone mapping {@code
 * CandidateDecoder}'s own {@code toneFromMessage} uses for its
 * post-decode SNR estimate.
 *
 * <p>Usage: {@code ft8encode "message"}
 */
public final class Ft8Encode {
    private static final int[] ICOS7 = {3, 1, 4, 0, 6, 5, 2};
    private static final int[] GRAYMAP = {0, 1, 3, 2, 5, 6, 4, 7};
    private static final int NN = 79;

    private Ft8Encode() {}

    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: ft8encode \"message\"");
            System.exit(2);
        }

        Packjt77 codec = new Packjt77();
        Packjt77.PackResult packed = codec.pack(args[0]);

        System.out.println("i3.n3: " + packed.i3 + "." + packed.n3);
        System.out.println();
        System.out.println("Source-encoded message, 77 bits:");
        System.out.println(bitsToString(packed.bits));
        System.out.println();

        int[] codeword = Ldpc174_91Encoder.encode(packed.bits);

        int[] crc14 = new int[14];
        System.arraycopy(codeword, 77, crc14, 0, 14);
        System.out.println("14-bit CRC:");
        System.out.println(bitsToString(crc14));
        System.out.println();

        int[] parity83 = new int[83];
        System.arraycopy(codeword, 91, parity83, 0, 83);
        System.out.println("83 Parity bits:");
        System.out.println(bitsToString(parity83));
        System.out.println();

        int[] itone = toneFromCodeword(codeword);
        System.out.println("Channel symbols (" + NN + " tones):");
        StringBuilder sb = new StringBuilder();
        for (int t : itone) {
            sb.append(t);
        }
        System.out.println(sb);
    }

    private static int[] toneFromCodeword(int[] codeword) {
        int[] itone = new int[NN];
        for (int i = 0; i < 7; i++) {
            itone[i] = ICOS7[i];
            itone[36 + i] = ICOS7[i];
            itone[NN - 7 + i] = ICOS7[i];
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

    private static String bitsToString(int[] bits) {
        StringBuilder sb = new StringBuilder();
        for (int b : bits) {
            sb.append(b);
        }
        return sb.toString();
    }
}
