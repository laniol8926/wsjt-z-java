package com.wsjtz.q65;

/**
 * Non-binary belief-propagation decoder for the QRA(15,65) code over
 * GF(64), ported from {@code qra_extrinsic}/{@code qra_mapdecode} in
 * {@code qracodes.c}. Unlike every binary LDPC decoder ported so far
 * (FT8/FT4's (174,91), MSK144's (128,90)), messages here are full
 * probability distributions over the 64-symbol alphabet, and check-node
 * combination is done as a convolution over GF(64), computed efficiently
 * via the Fast Walsh-Hadamard Transform ({@link Fwht64}): for a check
 * x1+x2+x3=0, Prob(x1) is proportional to IWHT(WHT(Prob(x2)) *
 * WHT(Prob(x3))).
 *
 * <p>The code graph has {@link QraCode#V} "intrinsic" edges (message
 * indices 0..V-1, one per codeword symbol, holding that symbol's raw
 * channel probability) plus {@link QraCode#C}-V real check-node edges.
 * {@code V2CMSG(nv)} for nv&lt;V doubles as the running "extrinsic"
 * belief for variable nv (the product of every incoming check message
 * except its own intrinsic one) -- exactly what {@link #pex} ends up
 * holding once iteration stops.
 */
final class QraExtrinsicDecoder {
    private QraExtrinsicDecoder() {}

    static final int M = QraCode.M; // 64

    /** Result of {@link #decode}. */
    static final class Result {
        final float[] pex; // extrinsic probabilities, size V*M
        final int iterations; // >=0: converged at this iteration; -1: no convergence

        Result(float[] pex, int iterations) {
            this.pex = pex;
            this.iterations = iterations;
        }
    }

    /**
     * Runs the message-passing algorithm.
     *
     * @param pix intrinsic probabilities, size {@link QraCode#V} * M (one
     *     length-M probability distribution per codeword symbol)
     * @param maxIterations maximum number of iterations
     */
    static Result decode(float[] pix, int maxIterations) {
        int v = QraCode.V;
        int c = QraCode.C;
        float[] v2c = new float[QraCode.NMSG * M];
        float[] c2v = new float[QraCode.NMSG * M];
        float[] msgout = new float[M];

        // message initialization
        System.arraycopy(pix, 0, c2v, 0, v * M);
        for (int nv = 0; nv < v; nv++) {
            int ndeg = QraCode.VDEG[nv];
            int msgbase = nv * QraCode.MAXVDEG;
            for (int k = 1; k < ndeg; k++) {
                int imsg = QraCode.V2CMIDX[msgbase + k];
                System.arraycopy(pix, nv * M, v2c, imsg * M, M);
            }
        }

        int rc = -1;
        for (int nit = 0; nit < maxIterations; nit++) {
            // c->v step: for each real check node (nc = V..C-1)
            for (int nc = v; nc < c; nc++) {
                int ndeg = QraCode.CDEG[nc];
                int msgbase = nc * QraCode.MAXCDEG;

                for (int k = 0; k < ndeg; k++) {
                    int imsg = QraCode.C2VMIDX[msgbase + k];
                    Fwht64.transform(v2c, imsg * M);
                }

                for (int k = 0; k < ndeg; k++) {
                    uniformInto(msgout);
                    for (int kk = 0; kk < ndeg; kk++) {
                        if (kk != k) {
                            int imsg = QraCode.C2VMIDX[msgbase + kk];
                            imul(msgout, v2c, imsg * M);
                        }
                    }
                    msgout[0] += 1e-7f; // bias against underflow, per qracodes.c
                    Fwht64.transform(msgout);

                    int imsgOut = QraCode.C2VMIDX[msgbase + k];
                    int wmsg = QraCode.MSGW[imsgOut];
                    if (wmsg == 0) {
                        System.arraycopy(msgout, 0, c2v, imsgOut * M, M);
                    } else {
                        bwdPerm(c2v, imsgOut * M, msgout, wmsg);
                    }
                }
            }

            // v->c step
            for (int nv = 0; nv < v; nv++) {
                int ndeg = QraCode.VDEG[nv];
                int msgbase = nv * QraCode.MAXVDEG;

                for (int k = 0; k < ndeg; k++) {
                    uniformInto(msgout);
                    for (int kk = 0; kk < ndeg; kk++) {
                        if (kk != k) {
                            int imsg = QraCode.V2CMIDX[msgbase + kk];
                            imul(msgout, c2v, imsg * M);
                        }
                    }
                    normalize(msgout);

                    int imsgOut = QraCode.V2CMIDX[msgbase + k];
                    int wmsg = QraCode.MSGW[imsgOut];
                    if (wmsg == 0) {
                        System.arraycopy(msgout, 0, v2c, imsgOut * M, M);
                    } else {
                        fwdPerm(v2c, imsgOut * M, msgout, wmsg);
                    }
                }
            }

            // convergence check
            float totex = 0;
            for (int nv = 0; nv < v; nv++) {
                totex += max(v2c, nv * M);
            }
            if (totex > v - 0.01) {
                rc = nit;
                break;
            }
        }

        float[] pex = new float[v * M];
        System.arraycopy(v2c, 0, pex, 0, v * M);
        return new Result(pex, rc);
    }

    /** Maximum a posteriori decoding of the {@link QraCode#K} info symbols. */
    static int[] mapDecode(float[] pex, float[] pix) {
        int[] xdec = new int[QraCode.K];
        float[] pmap = new float[M];
        for (int k = 0; k < QraCode.K; k++) {
            int best = 0;
            float bestVal = -1;
            for (int j = 0; j < M; j++) {
                float val = pex[k * M + j] * pix[k * M + j];
                pmap[j] = val;
                if (val >= bestVal) {
                    bestVal = val;
                    best = j;
                }
            }
            xdec[k] = best;
        }
        return xdec;
    }

    private static void uniformInto(float[] dst) {
        float u = 1f / M;
        for (int i = 0; i < M; i++) {
            dst[i] = u;
        }
    }

    private static void imul(float[] dst, float[] src, int srcOffset) {
        for (int i = 0; i < M; i++) {
            dst[i] *= src[srcOffset + i];
        }
    }

    private static void normalize(float[] a) {
        float sum = 0;
        for (int i = 0; i < M; i++) {
            sum += a[i];
        }
        if (sum <= 0) {
            uniformInto(a);
            return;
        }
        float inv = 1f / sum;
        for (int i = 0; i < M; i++) {
            a[i] *= inv;
        }
    }

    private static float max(float[] a, int offset) {
        float m = 0;
        for (int i = 0; i < M; i++) {
            if (a[offset + i] >= m) {
                m = a[offset + i];
            }
        }
        return m;
    }

    /** dst[perm[k]] = src[k], per pd_bwdperm in pdmath.c. */
    private static void bwdPerm(float[] dst, int dstOffset, float[] src, int wmsg) {
        int permOffset = wmsg * M;
        for (int k = 0; k < M; k++) {
            dst[dstOffset + QraCode.PMAT[permOffset + k]] = src[k];
        }
    }

    /** dst[k] = src[perm[k]], per pd_fwdperm in pdmath.c. */
    private static void fwdPerm(float[] dst, int dstOffset, float[] src, int wmsg) {
        int permOffset = wmsg * M;
        for (int k = 0; k < M; k++) {
            dst[dstOffset + k] = src[QraCode.PMAT[permOffset + k]];
        }
    }
}
