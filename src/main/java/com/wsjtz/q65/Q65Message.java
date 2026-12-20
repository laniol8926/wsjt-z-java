package com.wsjtz.q65;

import com.wsjtz.ft8.message.Packjt77;

/**
 * Reshapes Q65's 13 six-bit decoded symbols into the 77-bit message
 * {@code packjt77} expects, and unpacks it -- the only new message-layer
 * code this phase needs; {@link Packjt77}/{@code CallsignHashTable} are
 * reused unmodified.
 *
 * <p>Ported from the reshape every real call site uses ({@code
 * q65_dec1}/{@code q65_dec2} in {@code q65.f90}):
 * {@code write(c77,1000) dat4(1:12),dat4(13)/2; format(12b6.6,b5.5)} --
 * symbols 1-12 as 6-bit fields (72 bits) plus symbol 13's integer half
 * (its low bit dropped) as a 5-bit field (5 bits) = 77 bits. That dropped
 * low bit carries no message content; it exists only because 77 bits
 * doesn't divide evenly into 6-bit QRA symbols (78 = 13*6 does).
 */
final class Q65Message {
    private Q65Message() {}

    /** @param message 13 six-bit symbols (0..63), as decoded by {@link Q65Decoder} */
    static Packjt77.UnpackResult unpack(int[] message, Packjt77 packjt77) {
        int[] bits = new int[77];
        int pos = 0;
        for (int sym = 0; sym < 12; sym++) {
            int v = message[sym];
            for (int b = 5; b >= 0; b--) {
                bits[pos++] = (v >> b) & 1;
            }
        }
        int v = message[12] / 2;
        for (int b = 4; b >= 0; b--) {
            bits[pos++] = (v >> b) & 1;
        }
        return packjt77.unpack(bits);
    }
}
