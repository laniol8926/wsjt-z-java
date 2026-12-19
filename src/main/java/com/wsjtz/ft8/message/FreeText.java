package com.wsjtz.ft8.message;

import java.math.BigInteger;

/**
 * Port of WSJT-Z's {@code packtext77}/{@code unpacktext77} (the free-text
 * message fallback): a 13-character message, from a 42-symbol alphabet,
 * packed as a single base-42 value into 71 bits.
 *
 * <p>Uses {@link BigInteger} rather than porting the original's byte-array
 * multi-precision arithmetic ({@code mp_short_mult}/{@code add}/{@code div})
 * -- mathematically the same base-42 positional encoding (42^13 fits
 * comfortably within 71 bits), just computed a simpler way in a language
 * with arbitrary-precision integers built in.
 */
final class FreeText {
    private static final String ALPHABET = " 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ+-./?";
    private static final BigInteger BASE = BigInteger.valueOf(42);

    private FreeText() {}

    /** Encodes up to 13 characters of free text into 71 bits. */
    static int[] pack(String text) {
        String truncated = text.length() > 13 ? text.substring(0, 13) : text;
        String rightAligned = padLeft(truncated, 13);

        BigInteger value = BigInteger.ZERO;
        for (int i = 0; i < 13; i++) {
            int j = ALPHABET.indexOf(rightAligned.charAt(i));
            if (j < 0) {
                j = 0;
            }
            value = value.multiply(BASE).add(BigInteger.valueOf(j));
        }

        int[] bits = new int[71];
        for (int i = 0; i < 71; i++) {
            bits[70 - i] = value.testBit(i) ? 1 : 0;
        }
        return bits;
    }

    /** Decodes 71 bits back into free text, left-trimmed. */
    static String unpack(int[] bits71) {
        BigInteger value = BigInteger.ZERO;
        for (int i = 0; i < 71; i++) {
            value = value.shiftLeft(1);
            if (bits71[i] != 0) {
                value = value.or(BigInteger.ONE);
            }
        }

        char[] result = new char[13];
        for (int i = 12; i >= 0; i--) {
            BigInteger[] divRem = value.divideAndRemainder(BASE);
            result[i] = ALPHABET.charAt(divRem[1].intValue());
            value = divRem[0];
        }

        String s = new String(result);
        int firstNonBlank = 0;
        while (firstNonBlank < s.length() && s.charAt(firstNonBlank) == ' ') {
            firstNonBlank++;
        }
        return s.substring(firstNonBlank);
    }

    private static String padLeft(String s, int width) {
        if (s.length() >= width) {
            return s;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < width; i++) {
            sb.append(' ');
        }
        sb.append(s);
        return sb.toString();
    }
}
