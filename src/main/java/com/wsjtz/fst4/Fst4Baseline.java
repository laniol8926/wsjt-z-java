package com.wsjtz.fst4;

import com.wsjtz.ft8.decode.SpectrumBaseline;

/**
 * Fits a smooth noise baseline to a power spectrum, ported from {@code
 * fst4_baseline.f90}: splits [ia,ib] into 8 segments, takes each
 * segment's low-percentile "lower envelope" points (reusing {@link
 * SpectrumBaseline#percentile}), then fits a quadratic through all of
 * them (reusing {@link SpectrumBaseline#polyfit}, mode=0/uniform
 * weights, the same specialization phase 3 already made).
 */
final class Fst4Baseline {
    private Fst4Baseline() {}

    private static final int NSEG = 8;

    /**
     * @param s linear-scale power spectrum, 0-indexed, length np
     * @param ia first bin to fit (inclusive)
     * @param ib last bin to fit (inclusive)
     * @param npct percentile (0-100) defining the "lower envelope"
     * @return sbase, same length as s; only [ia,ib] is meaningful
     */
    static double[] compute(double[] s, int np, int ia, int ib, int npct) {
        double[] sw = new double[np];
        for (int i = ia; i <= ib; i++) {
            sw[i] = 10.0 * Math.log10(s[i]);
        }

        int nterms = 3;
        int nlen = (ib - ia + 1) / NSEG;
        int i0 = (ib - ia + 1) / 2;

        java.util.List<Double> xs = new java.util.ArrayList<>();
        java.util.List<Double> ys = new java.util.ArrayList<>();
        for (int n = 0; n < NSEG; n++) {
            int ja = ia + n * nlen;
            int jb = ja + nlen - 1;
            double[] segment = new double[nlen];
            System.arraycopy(sw, ja, segment, 0, nlen);
            double base = SpectrumBaseline.percentile(segment, npct);
            for (int i = ja; i <= jb; i++) {
                if (sw[i] <= base && xs.size() < 1000) {
                    xs.add((double) (i - i0));
                    ys.add(sw[i]);
                }
            }
        }

        double[] x = xs.stream().mapToDouble(Double::doubleValue).toArray();
        double[] y = ys.stream().mapToDouble(Double::doubleValue).toArray();
        double[] a = SpectrumBaseline.polyfit(x, y, nterms);

        // The original's sbase=0.0 initialization, left untouched outside
        // [ia,ib], becomes 10**(0/10)=1.0 after the final exponentiation
        // below (which it applies to the whole array) -- not literal zero.
        double[] sbase = new double[np];
        java.util.Arrays.fill(sbase, 1.0);
        for (int i = ia; i <= ib; i++) {
            double t = i - i0;
            double val = a[0] + t * (a[1] + t * a[2]) + 0.2;
            sbase[i] = Math.pow(10.0, val / 10.0);
        }
        return sbase;
    }
}
