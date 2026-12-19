package com.wsjtz.ft4;

/**
 * Port of WSJT-Z's {@code lib/ft4/sync4d.f90}: sync power for a complex,
 * downsampled FT4 signal, correlating four fixed-position 4-symbol Costas
 * arrays (at symbol offsets 0, 33, 66, 99) jointly across a candidate
 * (time, frequency) point. Note the power formula here is a plain
 * <em>magnitude</em> (not squared magnitude, as FT8's {@code sync8d} uses).
 */
final class Sync4 {
    private static final int NSS = Ft4Params.NSPS / Ft4Params.NDOWN; // 32
    private static final int NP = Ft4Params.NMAX / Ft4Params.NDOWN;
    private static final int[] ICOS4A = {0, 1, 3, 2};
    private static final int[] ICOS4B = {1, 0, 2, 3};
    private static final int[] ICOS4C = {2, 3, 1, 0};
    private static final int[] ICOS4D = {3, 2, 0, 1};
    private static final double FAC = 1.0 / (2.0 * NSS);

    private final double[] csyncaRe = new double[2 * NSS];
    private final double[] csyncaIm = new double[2 * NSS];
    private final double[] csyncbRe = new double[2 * NSS];
    private final double[] csyncbIm = new double[2 * NSS];
    private final double[] csynccRe = new double[2 * NSS];
    private final double[] csynccIm = new double[2 * NSS];
    private final double[] csyncdRe = new double[2 * NSS];
    private final double[] csyncdIm = new double[2 * NSS];

    Sync4() {
        double twopi = 8.0 * Math.atan(1.0);
        int k = 0;
        double phia = 0;
        double phib = 0;
        double phic = 0;
        double phid = 0;
        for (int i = 0; i < 4; i++) {
            double dphia = 2 * twopi * ICOS4A[i] / NSS;
            double dphib = 2 * twopi * ICOS4B[i] / NSS;
            double dphic = 2 * twopi * ICOS4C[i] / NSS;
            double dphid = 2 * twopi * ICOS4D[i] / NSS;
            for (int j = 0; j < NSS / 2; j++) {
                csyncaRe[k] = Math.cos(phia);
                csyncaIm[k] = Math.sin(phia);
                csyncbRe[k] = Math.cos(phib);
                csyncbIm[k] = Math.sin(phib);
                csynccRe[k] = Math.cos(phic);
                csynccIm[k] = Math.sin(phic);
                csyncdRe[k] = Math.cos(phid);
                csyncdIm[k] = Math.sin(phid);
                phia = (phia + dphia) % twopi;
                phib = (phib + dphib) % twopi;
                phic = (phic + dphic) % twopi;
                phid = (phid + dphid) % twopi;
                k++;
            }
        }
    }

    /**
     * @param ctwkRe/ctwkIm optional per-sample frequency tweak (2*NSS
     *                      complex values), applied when applyTweak is true
     */
    double syncPower(double[] cd0Re, double[] cd0Im, int i0, double[] ctwkRe, double[] ctwkIm,
            boolean applyTweak) {
        int i1 = i0;
        int i2 = i0 + 33 * NSS;
        int i3 = i0 + 66 * NSS;
        int i4 = i0 + 99 * NSS;

        double[][] csync2a = tweak(csyncaRe, csyncaIm, ctwkRe, ctwkIm, applyTweak);
        double[] z1 = correlateZ1(cd0Re, cd0Im, i1, csync2a[0], csync2a[1]);

        double[][] csync2b = tweak(csyncbRe, csyncbIm, ctwkRe, ctwkIm, applyTweak);
        double[] z2 = correlateFull(cd0Re, cd0Im, i2, csync2b[0], csync2b[1]);

        double[][] csync2c = tweak(csynccRe, csynccIm, ctwkRe, ctwkIm, applyTweak);
        double[] z3 = correlateFull(cd0Re, cd0Im, i3, csync2c[0], csync2c[1]);

        double[][] csync2d = tweak(csyncdRe, csyncdIm, ctwkRe, ctwkIm, applyTweak);
        double[] z4 = correlateZ4(cd0Re, cd0Im, i4, csync2d[0], csync2d[1]);

        return power(z1) + power(z2) + power(z3) + power(z4);
    }

    private static double[][] tweak(double[] csRe, double[] csIm, double[] ctwkRe, double[] ctwkIm,
            boolean applyTweak) {
        if (!applyTweak) {
            return new double[][] {csRe, csIm};
        }
        double[] outRe = new double[csRe.length];
        double[] outIm = new double[csRe.length];
        for (int i = 0; i < csRe.length; i++) {
            outRe[i] = ctwkRe[i] * csRe[i] - ctwkIm[i] * csIm[i];
            outIm[i] = ctwkRe[i] * csIm[i] + ctwkIm[i] * csRe[i];
        }
        return new double[][] {outRe, outIm};
    }

    private static double[] correlateFull(double[] cd0Re, double[] cd0Im, int start, double[] csRe,
            double[] csIm) {
        if (start >= 0 && start + 4 * NSS - 1 <= NP - 1) {
            return correlateStride2(cd0Re, cd0Im, start, 2 * NSS, csRe, csIm, 0);
        }
        return new double[] {0, 0};
    }

    private static double[] correlateZ1(double[] cd0Re, double[] cd0Im, int i1, double[] csRe, double[] csIm) {
        if (i1 >= 0 && i1 + 4 * NSS - 1 <= NP - 1) {
            return correlateStride2(cd0Re, cd0Im, i1, 2 * NSS, csRe, csIm, 0);
        }
        if (i1 < 0) {
            int m = i1 + 4 * NSS - 1;
            int npts = m / 2; // Fortran integer division (m assumed >= 0 here)
            if (npts <= 16) {
                return new double[] {0, 0};
            }
            int count = npts + 1;
            int csyncOffset = 2 * NSS - npts - 1;
            return correlateStride2(cd0Re, cd0Im, 0, count, csRe, csIm, csyncOffset);
        }
        return new double[] {0, 0};
    }

    private static double[] correlateZ4(double[] cd0Re, double[] cd0Im, int i4, double[] csRe, double[] csIm) {
        if (i4 >= 0 && i4 + 4 * NSS - 1 <= NP - 1) {
            return correlateStride2(cd0Re, cd0Im, i4, 2 * NSS, csRe, csIm, 0);
        }
        if (i4 + 4 * NSS - 1 > NP - 1) {
            int npts = (NP - 1 - i4 + 1) / 2;
            if (npts <= 16) {
                return new double[] {0, 0};
            }
            return correlateStride2(cd0Re, cd0Im, i4, npts, csRe, csIm, 0);
        }
        return new double[] {0, 0};
    }

    private static double[] correlateStride2(double[] cd0Re, double[] cd0Im, int start, int count,
            double[] csRe, double[] csIm, int csOffset) {
        double zr = 0;
        double zi = 0;
        for (int k = 0; k < count; k++) {
            int idx = start + 2 * k;
            double a = cd0Re[idx];
            double b = cd0Im[idx];
            double c = csRe[csOffset + k];
            double d = -csIm[csOffset + k]; // conjugate
            zr += a * c - b * d;
            zi += a * d + b * c;
        }
        return new double[] {zr, zi};
    }

    private static double power(double[] z) {
        return FAC * Math.hypot(z[0], z[1]);
    }
}
