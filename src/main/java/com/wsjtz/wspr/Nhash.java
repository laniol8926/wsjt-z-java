package com.wsjtz.wspr;

import java.nio.charset.StandardCharsets;

/**
 * Port of {@code lib/wsprd/nhash.c}: Bob Jenkins' public-domain
 * {@code hashlittle} (lookup3), used for WSPR's Type-3 hashed-callsign
 * messages. The original has three code paths depending on the input
 * pointer's memory alignment (4-byte-aligned, 2-byte-aligned, or
 * byte-at-a-time) -- all three are guaranteed by Jenkins' design to
 * produce the <em>same</em> hash for the same bytes (alignment only
 * affects speed, not the result), so this port implements only the
 * byte-at-a-time path, which is alignment-independent and matches the
 * real program's output for any input.
 */
final class Nhash {
    private Nhash() {}

    static int hash(byte[] key, int initval) {
        int length = key.length;
        int a;
        int b;
        int c;
        a = b = c = 0xdeadbeef + length + initval;

        int k = 0;
        while (length > 12) {
            a += (key[k] & 0xff) | ((key[k + 1] & 0xff) << 8) | ((key[k + 2] & 0xff) << 16)
                    | ((key[k + 3] & 0xff) << 24);
            b += (key[k + 4] & 0xff) | ((key[k + 5] & 0xff) << 8) | ((key[k + 6] & 0xff) << 16)
                    | ((key[k + 7] & 0xff) << 24);
            c += (key[k + 8] & 0xff) | ((key[k + 9] & 0xff) << 8) | ((key[k + 10] & 0xff) << 16)
                    | ((key[k + 11] & 0xff) << 24);
            int[] mixed = mix(a, b, c);
            a = mixed[0];
            b = mixed[1];
            c = mixed[2];
            length -= 12;
            k += 12;
        }

        switch (length) {
            case 12:
                c += (key[k + 11] & 0xff) << 24;
                // fall through
            case 11:
                c += (key[k + 10] & 0xff) << 16;
                // fall through
            case 10:
                c += (key[k + 9] & 0xff) << 8;
                // fall through
            case 9:
                c += key[k + 8] & 0xff;
                // fall through
            case 8:
                b += (key[k + 7] & 0xff) << 24;
                // fall through
            case 7:
                b += (key[k + 6] & 0xff) << 16;
                // fall through
            case 6:
                b += (key[k + 5] & 0xff) << 8;
                // fall through
            case 5:
                b += key[k + 4] & 0xff;
                // fall through
            case 4:
                a += (key[k + 3] & 0xff) << 24;
                // fall through
            case 3:
                a += (key[k + 2] & 0xff) << 16;
                // fall through
            case 2:
                a += (key[k + 1] & 0xff) << 8;
                // fall through
            case 1:
                a += key[k] & 0xff;
                break;
            case 0:
                return c & 32767;
            default:
                break;
        }

        int[] result = fin(a, b, c);
        return result[2] & 32767;
    }

    static int hash(String key, int initval) {
        return hash(key.getBytes(StandardCharsets.US_ASCII), initval);
    }

    private static int rot(int x, int k) {
        return (x << k) | (x >>> (32 - k));
    }

    private static int[] mix(int a, int b, int c) {
        a -= c;
        a ^= rot(c, 4);
        c += b;
        b -= a;
        b ^= rot(a, 6);
        a += c;
        c -= b;
        c ^= rot(b, 8);
        b += a;
        a -= c;
        a ^= rot(c, 16);
        c += b;
        b -= a;
        b ^= rot(a, 19);
        a += c;
        c -= b;
        c ^= rot(b, 4);
        b += a;
        return new int[] {a, b, c};
    }

    private static int[] fin(int a, int b, int c) {
        c ^= b;
        c -= rot(b, 14);
        a ^= c;
        a -= rot(c, 11);
        b ^= a;
        b -= rot(a, 25);
        c ^= b;
        c -= rot(b, 16);
        a ^= c;
        a -= rot(c, 4);
        b ^= a;
        b -= rot(a, 14);
        c ^= b;
        c -= rot(b, 24);
        return new int[] {a, b, c};
    }
}
