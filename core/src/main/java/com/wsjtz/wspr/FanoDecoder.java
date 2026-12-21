package com.wsjtz.wspr;

/**
 * Port of {@code lib/wsprd/fano.c}: Phil Karn's soft-decision Fano
 * sequential decoder for a K=32, rate-1/2 convolutional code (the
 * Layland-Lushbaugh polynomials WSPR uses). A fundamentally different
 * channel-code decoding paradigm from FT8/FT4's LDPC belief propagation --
 * a forward/backward tree search with a path-metric threshold, not an
 * iterative message-passing algorithm.
 *
 * <p>{@code encstate} is kept as a Java {@code long} even though the
 * polynomials are 32-bit: the original uses a (64-bit on Linux)
 * {@code unsigned long}, but since it's always ANDed against a 32-bit
 * polynomial constant first, only the low 32 bits ever matter -- a
 * {@code long} avoids any 32-bit sign-extension pitfalls from porting
 * this directly to Java's signed {@code int} instead.
 */
final class FanoDecoder {
    private static final long POLY1 = 0xf2d05351L;
    private static final long POLY2 = 0xe4613c47L;
    private static final int[] PARTAB = buildPartab();

    private FanoDecoder() {}

    private static int[] buildPartab() {
        int[] tab = new int[256];
        for (int i = 0; i < 256; i++) {
            tab[i] = Integer.bitCount(i) & 1;
        }
        return tab;
    }

    /** The ENCODE macro: generates the rate-1/2 symbol pair for one bit
     * of encoder state, POLY1 in the high bit, POLY2 in the low bit. */
    private static int encode(long encstate) {
        long tmp1 = encstate & POLY1;
        tmp1 ^= tmp1 >>> 16;
        int sym = PARTAB[(int) ((tmp1 ^ (tmp1 >>> 8)) & 0xff)] << 1;
        long tmp2 = encstate & POLY2;
        tmp2 ^= tmp2 >>> 16;
        sym |= PARTAB[(int) ((tmp2 ^ (tmp2 >>> 8)) & 0xff)];
        return sym;
    }

    static final class Result {
        final boolean success;
        final int[] data; // nbits/8 bytes, valid iff success
        final int metric;
        final int cycles;

        Result(boolean success, int[] data, int metric, int cycles) {
            this.success = success;
            this.data = data;
            this.metric = metric;
            this.cycles = cycles;
        }
    }

    private static final class Node {
        long encstate;
        int gamma;
        final int[] metrics = new int[4];
        final int[] tm = new int[2];
        int branch;
    }

    /**
     * @param symbols     raw deinterleaved input symbols, length 2*nbits
     * @param nbits       number of output bits (81 for WSPR: 50 message +
     *                    31 K=32 flush bits)
     * @param mettab      [sent symbol][received soft symbol], from {@link
     *                    FanoMetricTable#build}
     * @param delta       Fano threshold step (60 in the original)
     * @param maxcycles   decoding timeout, in cycles per bit
     */
    static Result decode(int[] symbols, int nbits, int[][] mettab, int delta, long maxcycles) {
        Node[] nodes = new Node[nbits + 1];
        for (int i = 0; i < nodes.length; i++) {
            nodes[i] = new Node();
        }
        int lastnode = nbits - 1;
        int tail = nbits - 31;

        int sp = 0; // index into symbols, advances by 2 per node
        for (int k = 0; k <= lastnode; k++) {
            Node np = nodes[k];
            np.metrics[0] = mettab[0][symbols[sp]] + mettab[0][symbols[sp + 1]];
            np.metrics[1] = mettab[0][symbols[sp]] + mettab[1][symbols[sp + 1]];
            np.metrics[2] = mettab[1][symbols[sp]] + mettab[0][symbols[sp + 1]];
            np.metrics[3] = mettab[1][symbols[sp]] + mettab[1][symbols[sp + 1]];
            sp += 2;
        }

        int npi = 0;
        nodes[npi].encstate = 0;

        int lsym = encode(nodes[npi].encstate);
        int m0 = nodes[npi].metrics[lsym];
        int m1 = nodes[npi].metrics[3 ^ lsym];
        if (m0 > m1) {
            nodes[npi].tm[0] = m0;
            nodes[npi].tm[1] = m1;
        } else {
            nodes[npi].tm[0] = m1;
            nodes[npi].tm[1] = m0;
            nodes[npi].encstate++;
        }
        nodes[npi].branch = 0;

        long maxCyclesTotal = maxcycles * nbits;
        nodes[npi].gamma = 0;
        int t = 0;

        long i = 1;
        for (; i <= maxCyclesTotal; i++) {
            int ngamma = nodes[npi].gamma + nodes[npi].tm[nodes[npi].branch];
            if (ngamma >= t) {
                if (nodes[npi].gamma < t + delta) {
                    while (ngamma >= t + delta) {
                        t += delta;
                    }
                }
                nodes[npi + 1].gamma = ngamma;
                nodes[npi + 1].encstate = nodes[npi].encstate << 1;
                npi++;
                if (npi == lastnode + 1) {
                    break;
                }

                lsym = encode(nodes[npi].encstate);
                if (npi >= tail) {
                    nodes[npi].tm[0] = nodes[npi].metrics[lsym];
                } else {
                    m0 = nodes[npi].metrics[lsym];
                    m1 = nodes[npi].metrics[3 ^ lsym];
                    if (m0 > m1) {
                        nodes[npi].tm[0] = m0;
                        nodes[npi].tm[1] = m1;
                    } else {
                        nodes[npi].tm[0] = m1;
                        nodes[npi].tm[1] = m0;
                        nodes[npi].encstate++;
                    }
                }
                nodes[npi].branch = 0;
                continue;
            }
            // Threshold violated: look backward
            while (true) {
                if (npi == 0 || nodes[npi - 1].gamma < t) {
                    t -= delta;
                    if (nodes[npi].branch != 0) {
                        nodes[npi].branch = 0;
                        nodes[npi].encstate ^= 1;
                    }
                    break;
                }
                npi--;
                if (npi < tail && nodes[npi].branch != 1) {
                    nodes[npi].branch++;
                    nodes[npi].encstate ^= 1;
                    break;
                }
            }
        }

        int metric = nodes[npi].gamma;
        int cycles = (int) (i + 1);

        boolean timedOut = i >= maxCyclesTotal;
        if (timedOut) {
            return new Result(false, null, metric, cycles);
        }

        int nbytes = nbits >> 3;
        int[] data = new int[nbytes];
        int ni = 7;
        for (int b = 0; b < nbytes; b++) {
            data[b] = (int) (nodes[ni].encstate & 0xff);
            ni += 8;
        }
        return new Result(true, data, metric, cycles);
    }
}
