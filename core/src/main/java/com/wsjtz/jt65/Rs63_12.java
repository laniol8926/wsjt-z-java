package com.wsjtz.jt65;

/**
 * Port of Phil Karn's generic Reed-Solomon codec ({@code lib/init_rs.c},
 * {@code lib/encode_rs.c}, {@code lib/decode_rs.c}, configured via {@code
 * lib/int.h}), fixed to JT65's own parameters: GF(64) (6-bit symbols),
 * generator polynomial 0x43, first consecutive root 3, primitive element
 * step 1, 51 roots (parity symbols) -- a (63,12) code, matching {@code
 * lib/wrapkarn.c}'s {@code init_rs_int(6,0x43,3,1,51,0)}. Pad is always 0
 * for this use, so it's dropped from the port entirely.
 *
 * <p>Berlekamp-Massey error/erasure locator search, Chien search for
 * roots, and Forney's algorithm for error magnitudes -- the standard
 * textbook RS decoder, ported index-for-index from the C source (the
 * variable names below match it directly for traceability).
 */
final class Rs63_12 {
    private static final int MM = 6;
    private static final int NN = 63; // (1<<MM)-1
    private static final int GFPOLY = 0x43;
    private static final int FCR = 3;
    private static final int PRIM = 1;
    private static final int NROOTS = 51;
    private static final int A0 = NN;
    static final int NDATA = NN - NROOTS; // 12

    private final int[] alphaTo = new int[NN + 1];
    private final int[] indexOf = new int[NN + 1];
    private final int[] genpoly = new int[NROOTS + 1];
    private final int iprim;

    Rs63_12() {
        indexOf[0] = A0;
        alphaTo[A0] = 0;
        int sr = 1;
        for (int i = 0; i < NN; i++) {
            indexOf[sr] = i;
            alphaTo[i] = sr;
            sr <<= 1;
            if ((sr & (1 << MM)) != 0) {
                sr ^= GFPOLY;
            }
            sr &= NN;
        }
        if (sr != 1) {
            throw new IllegalStateException("gfpoly is not primitive");
        }

        int ip;
        for (ip = 1; (ip % PRIM) != 0; ip += NN) {
            // find prim-th root of 1
        }
        iprim = ip / PRIM;

        genpoly[0] = 1;
        int root = FCR * PRIM;
        for (int i = 0; i < NROOTS; i++, root += PRIM) {
            genpoly[i + 1] = 1;
            for (int j = i; j > 0; j--) {
                if (genpoly[j] != 0) {
                    genpoly[j] = genpoly[j - 1] ^ alphaTo[modnn(indexOf[genpoly[j]] + root)];
                } else {
                    genpoly[j] = genpoly[j - 1];
                }
            }
            genpoly[0] = alphaTo[modnn(indexOf[genpoly[0]] + root)];
        }
        for (int i = 0; i <= NROOTS; i++) {
            genpoly[i] = indexOf[genpoly[i]];
        }
    }

    private static int modnn(int xIn) {
        int x = xIn;
        while (x >= NN) {
            x -= NN;
            x = (x >> MM) + (x & NN);
        }
        return x;
    }

    /** @param data 12 symbols, @return 51 parity symbols */
    int[] encode(int[] data) {
        int[] bb = new int[NROOTS];
        for (int i = 0; i < NDATA; i++) {
            int feedback = indexOf[data[i] ^ bb[0]];
            if (feedback != A0) {
                for (int j = 1; j < NROOTS; j++) {
                    bb[j] ^= alphaTo[modnn(feedback + genpoly[NROOTS - j])];
                }
            }
            System.arraycopy(bb, 1, bb, 0, NROOTS - 1);
            bb[NROOTS - 1] = (feedback != A0) ? alphaTo[modnn(feedback + genpoly[0])] : 0;
        }
        return bb;
    }

    static final class Result {
        final int nErr; // -1 if uncorrectable
        final int[] data; // corrected codeword (63 symbols), valid iff nErr >= 0
        final int[] erasPos; // error/erasure locations found, length nErr

        Result(int nErr, int[] data, int[] erasPos) {
            this.nErr = nErr;
            this.data = data;
            this.erasPos = erasPos;
        }
    }

    /** @param dataIn 63 received symbols
     *  @param erasPosIn erasure locations (length noEras)
     *  @param noEras number of erasures */
    Result decode(int[] dataIn, int[] erasPosIn, int noEras) {
        int[] data = dataIn.clone();
        int[] s = new int[NROOTS];
        int[] lambda = new int[NROOTS + 1];
        int[] b = new int[NROOTS + 1];
        int[] t = new int[NROOTS + 1];
        int[] omega = new int[NROOTS + 1];
        int[] root = new int[NROOTS];
        int[] reg = new int[NROOTS + 1];
        int[] loc = new int[NROOTS];

        for (int i = 0; i < NROOTS; i++) {
            s[i] = data[0];
        }
        for (int j = 1; j < NN; j++) {
            for (int i = 0; i < NROOTS; i++) {
                if (s[i] == 0) {
                    s[i] = data[j];
                } else {
                    s[i] = data[j] ^ alphaTo[modnn(indexOf[s[i]] + (FCR + i) * PRIM)];
                }
            }
        }

        int synError = 0;
        for (int i = 0; i < NROOTS; i++) {
            synError |= s[i];
            s[i] = indexOf[s[i]];
        }

        if (synError == 0) {
            return new Result(0, data, new int[0]);
        }

        java.util.Arrays.fill(lambda, 1, NROOTS + 1, 0);
        lambda[0] = 1;

        if (noEras > 0) {
            lambda[1] = alphaTo[modnn(PRIM * (NN - 1 - erasPosIn[0]))];
            for (int i = 1; i < noEras; i++) {
                int u = modnn(PRIM * (NN - 1 - erasPosIn[i]));
                for (int j = i + 1; j > 0; j--) {
                    int tmp = indexOf[lambda[j - 1]];
                    if (tmp != A0) {
                        lambda[j] ^= alphaTo[modnn(u + tmp)];
                    }
                }
            }
        }
        for (int i = 0; i < NROOTS + 1; i++) {
            b[i] = indexOf[lambda[i]];
        }

        int r = noEras;
        int el = noEras;
        while (++r <= NROOTS) {
            int discrR = 0;
            for (int i = 0; i < r; i++) {
                if (lambda[i] != 0 && s[r - i - 1] != A0) {
                    discrR ^= alphaTo[modnn(indexOf[lambda[i]] + s[r - i - 1])];
                }
            }
            discrR = indexOf[discrR];
            if (discrR == A0) {
                System.arraycopy(b, 0, b, 1, NROOTS);
                b[0] = A0;
            } else {
                t[0] = lambda[0];
                for (int i = 0; i < NROOTS; i++) {
                    t[i + 1] = (b[i] != A0) ? lambda[i + 1] ^ alphaTo[modnn(discrR + b[i])] : lambda[i + 1];
                }
                if (2 * el <= r + noEras - 1) {
                    el = r + noEras - el;
                    for (int i = 0; i <= NROOTS; i++) {
                        b[i] = (lambda[i] == 0) ? A0 : modnn(indexOf[lambda[i]] - discrR + NN);
                    }
                } else {
                    System.arraycopy(b, 0, b, 1, NROOTS);
                    b[0] = A0;
                }
                System.arraycopy(t, 0, lambda, 0, NROOTS + 1);
            }
        }

        int degLambda = 0;
        for (int i = 0; i < NROOTS + 1; i++) {
            lambda[i] = indexOf[lambda[i]];
            if (lambda[i] != A0) {
                degLambda = i;
            }
        }
        System.arraycopy(lambda, 1, reg, 1, NROOTS);
        int count = 0;
        int k = iprim - 1;
        for (int i = 1; i <= NN; i++, k = modnn(k + iprim)) {
            int q = 1;
            for (int j = degLambda; j > 0; j--) {
                if (reg[j] != A0) {
                    reg[j] = modnn(reg[j] + j);
                    q ^= alphaTo[reg[j]];
                }
            }
            if (q != 0) {
                continue;
            }
            root[count] = i;
            loc[count] = k;
            if (++count == degLambda) {
                break;
            }
        }
        if (degLambda != count) {
            return new Result(-1, null, null);
        }

        int degOmega = degLambda - 1;
        for (int i = 0; i <= degOmega; i++) {
            int tmp = 0;
            for (int j = i; j >= 0; j--) {
                if (s[i - j] != A0 && lambda[j] != A0) {
                    tmp ^= alphaTo[modnn(s[i - j] + lambda[j])];
                }
            }
            omega[i] = indexOf[tmp];
        }

        for (int j = count - 1; j >= 0; j--) {
            int num1 = 0;
            for (int i = degOmega; i >= 0; i--) {
                if (omega[i] != A0) {
                    num1 ^= alphaTo[modnn(omega[i] + i * root[j])];
                }
            }
            int num2 = alphaTo[modnn(root[j] * (FCR - 1) + NN)];
            int den = 0;
            int iStart = Math.min(degLambda, NROOTS - 1) & ~1;
            for (int i = iStart; i >= 0; i -= 2) {
                if (lambda[i + 1] != A0) {
                    den ^= alphaTo[modnn(lambda[i + 1] + i * root[j])];
                }
            }
            if (num1 != 0) {
                data[loc[j]] ^= alphaTo[modnn(indexOf[num1] + indexOf[num2] + NN - indexOf[den])];
            }
        }

        int[] erasPos = new int[count];
        System.arraycopy(loc, 0, erasPos, 0, count);
        return new Result(count, data, erasPos);
    }
}
