package com.wsjtz.jt65;

/**
 * Port of {@code lib/interleave63.f90} (a 7x9 transpose of the 63 data
 * symbols) and {@code lib/graycode.f90}/{@code lib/graycode65.f90}/
 * {@code lib/igray.c} (standard Gray code: {@code n^(n>>1)} to encode,
 * and the iterative XOR-fold to decode).
 */
final class Interleave65 {
    private Interleave65() {}

    /** @param idir +1 to interleave, -1 to de-interleave.
     * Note: the original's {@code d1(0:6,0:8)}/{@code d2(0:8,0:6)} are
     * Fortran column-major arrays reinterpreted as flat 63-element
     * buffers via {@code move()} between the transpose steps; the flat
     * index arithmetic below ({@code i + j*7} / {@code j + i*9}) encodes
     * that column-major layout directly. */
    static void interleave63(int[] d1, int idir) {
        int[] d2 = new int[63];
        if (idir >= 0) {
            for (int i = 0; i <= 6; i++) {
                for (int j = 0; j <= 8; j++) {
                    d2[j + i * 9] = d1[i + j * 7];
                }
            }
            System.arraycopy(d2, 0, d1, 0, 63);
        } else {
            System.arraycopy(d1, 0, d2, 0, 63);
            for (int i = 0; i <= 6; i++) {
                for (int j = 0; j <= 8; j++) {
                    d1[i + j * 7] = d2[j + i * 9];
                }
            }
        }
    }

    static int igray(int n, int idir) {
        if (idir > 0) {
            return n ^ (n >> 1);
        }
        int result = n;
        int sh = 1;
        int nn = result >> sh;
        while (nn > 0) {
            result ^= nn;
            sh <<= 1;
            nn = result >> sh;
        }
        return result;
    }

    static void graycode(int[] ia, int idir, int[] ib) {
        for (int i = 0; i < ia.length; i++) {
            ib[i] = igray(ia[i], idir);
        }
    }

    /** In-place Gray code (graycode65.f90's convention: same array in/out). */
    static void graycode65(int[] dat, int idir) {
        for (int i = 0; i < dat.length; i++) {
            dat[i] = igray(dat[i], idir);
        }
    }
}
