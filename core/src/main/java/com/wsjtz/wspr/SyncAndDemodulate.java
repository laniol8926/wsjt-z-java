package com.wsjtz.wspr;

/**
 * Port of {@code sync_and_demodulate} from {@code lib/wsprd/wsprd.c}:
 * brute-force time-domain coherent correlation of a candidate (frequency,
 * time lag, drift) against the 4 FSK tones, over all 162 symbols. Unlike
 * FT8/FT4's per-symbol FFT demodulation, WSPR's decoder does this as a
 * direct sum of 256 cos/sin-weighted samples per tone per symbol.
 *
 * <p>Three modes, matching the original exactly:
 * <ul>
 *   <li>0: no frequency or drift search, find the best time lag.
 *   <li>1: no time lag or drift search, find the best frequency.
 *   <li>2: no frequency or time lag search, compute final soft-decision
 *       symbols at the given frequency/lag/drift.
 * </ul>
 */
final class SyncAndDemodulate {
    private static final double PI = Math.PI;
    private static final double DF15 = WsprParams.DF * 1.5;
    private static final double DF05 = WsprParams.DF * 0.5;

    private SyncAndDemodulate() {}

    static final class Result {
        final float sync;
        final float f1;
        final int shift1;
        final int[] symbols; // only populated for mode 2

        Result(float sync, float f1, int shift1, int[] symbols) {
            this.sync = sync;
            this.f1 = f1;
            this.shift1 = shift1;
            this.symbols = symbols;
        }
    }

    static Result run(float[] id, float[] qd, int np, float f1In, int ifminIn, int ifmaxIn, float fstepIn,
            int shift1In, int lagminIn, int lagmaxIn, int lagstepIn, float drift1, int symfac, int mode) {
        int ifmin = ifminIn;
        int ifmax = ifmaxIn;
        float fstep = fstepIn;
        int lagmin = lagminIn;
        int lagmax = lagmaxIn;
        int lagstep = lagstepIn;
        float f0 = f1In;

        if (mode == 0) {
            ifmin = 0;
            ifmax = 0;
            fstep = 0.0f;
            f0 = f1In;
        }
        if (mode == 1) {
            lagmin = shift1In;
            lagmax = shift1In;
            f0 = f1In;
        }
        if (mode == 2) {
            lagmin = shift1In;
            lagmax = shift1In;
            ifmin = 0;
            ifmax = 0;
            f0 = f1In;
        }

        double twopidt = 2 * PI * WsprParams.DT;
        float syncmax = -1e30f;
        int bestShift = 0;
        float fbest = 0.0f;
        float[] fsymb = new float[WsprParams.NN];

        for (int ifreq = ifmin; ifreq <= ifmax; ifreq++) {
            f0 = f1In + ifreq * fstep;
            for (int lag = lagmin; lag <= lagmax; lag += lagstep) {
                double ss = 0.0;
                double totp = 0.0;
                for (int i = 0; i < WsprParams.NN; i++) {
                    double fp = f0 + (drift1 / 2.0) * (i - 81.0) / 81.0;
                    double dphi0 = twopidt * (fp - DF15);
                    double dphi1 = twopidt * (fp - DF05);
                    double dphi2 = twopidt * (fp + DF05);
                    double dphi3 = twopidt * (fp + DF15);

                    double i0 = 0;
                    double q0 = 0;
                    double i1 = 0;
                    double q1 = 0;
                    double i2 = 0;
                    double q2 = 0;
                    double i3 = 0;
                    double q3 = 0;
                    double c0 = 1;
                    double s0 = 0;
                    double c1 = 1;
                    double s1 = 0;
                    double c2 = 1;
                    double s2 = 0;
                    double c3 = 1;
                    double s3 = 0;
                    double cd0 = Math.cos(dphi0);
                    double sd0 = Math.sin(dphi0);
                    double cd1 = Math.cos(dphi1);
                    double sd1 = Math.sin(dphi1);
                    double cd2 = Math.cos(dphi2);
                    double sd2 = Math.sin(dphi2);
                    double cd3 = Math.cos(dphi3);
                    double sd3 = Math.sin(dphi3);

                    for (int j = 0; j < 256; j++) {
                        int k = lag + i * 256 + j;
                        if (k > 0 && k < np) {
                            float idk = id[k];
                            float qdk = qd[k];
                            i0 += idk * c0 + qdk * s0;
                            q0 += -idk * s0 + qdk * c0;
                            i1 += idk * c1 + qdk * s1;
                            q1 += -idk * s1 + qdk * c1;
                            i2 += idk * c2 + qdk * s2;
                            q2 += -idk * s2 + qdk * c2;
                            i3 += idk * c3 + qdk * s3;
                            q3 += -idk * s3 + qdk * c3;
                        }
                        double nc0 = c0 * cd0 - s0 * sd0;
                        double ns0 = c0 * sd0 + s0 * cd0;
                        c0 = nc0;
                        s0 = ns0;
                        double nc1 = c1 * cd1 - s1 * sd1;
                        double ns1 = c1 * sd1 + s1 * cd1;
                        c1 = nc1;
                        s1 = ns1;
                        double nc2 = c2 * cd2 - s2 * sd2;
                        double ns2 = c2 * sd2 + s2 * cd2;
                        c2 = nc2;
                        s2 = ns2;
                        double nc3 = c3 * cd3 - s3 * sd3;
                        double ns3 = c3 * sd3 + s3 * cd3;
                        c3 = nc3;
                        s3 = ns3;
                    }

                    double p0 = Math.sqrt(i0 * i0 + q0 * q0);
                    double p1 = Math.sqrt(i1 * i1 + q1 * q1);
                    double p2 = Math.sqrt(i2 * i2 + q2 * q2);
                    double p3 = Math.sqrt(i3 * i3 + q3 * q3);

                    totp += p0 + p1 + p2 + p3;
                    double cmet = (p1 + p3) - (p0 + p2);
                    ss = (WsprParams.PR3[i] == 1) ? ss + cmet : ss - cmet;
                    if (mode == 2) {
                        fsymb[i] = (float) ((WsprParams.PR3[i] == 1) ? p3 - p1 : p2 - p0);
                    }
                }
                ss = ss / totp;
                if (ss > syncmax) {
                    syncmax = (float) ss;
                    bestShift = lag;
                    fbest = f0;
                }
            }
        }

        if (mode <= 1) {
            return new Result(syncmax, fbest, bestShift, null);
        }

        // mode == 2: normalize the soft symbols
        double fsum = 0;
        double f2sum = 0;
        for (int i = 0; i < WsprParams.NN; i++) {
            fsum += fsymb[i] / 162.0;
            f2sum += fsymb[i] * fsymb[i] / 162.0;
        }
        double fac = Math.sqrt(f2sum - fsum * fsum);
        int[] symbols = new int[WsprParams.NN];
        for (int i = 0; i < WsprParams.NN; i++) {
            double v = symfac * fsymb[i] / fac;
            if (v > 127) {
                v = 127.0;
            }
            if (v < -128) {
                v = -128.0;
            }
            symbols[i] = (int) (v + 128);
        }
        return new Result(syncmax, f0, shift1In, symbols);
    }
}
