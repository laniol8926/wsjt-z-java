package com.wsjtz.ft4;

import com.wsjtz.ft8.decode.SpectrumBaseline;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of WSJT-Z's {@code lib/ft4/ft4_baseline.f90}. Nearly identical to
 * FT8's {@code baseline.f90} (reuses the same {@code pctile}/{@code
 * polyfit} algorithms, already ported as {@link SpectrumBaseline}'s {@code
 * percentile}/{@code polyfit}), but returns the result in <b>linear</b>
 * scale ({@code 10^(sbase/10)}) rather than leaving that conversion to the
 * caller the way FT8's version does -- a real formula difference, not just
 * a naming difference.
 *
 * <p>Uses the same 1-indexed-style convention as {@link SpectrumBaseline}
 * (array index 0 unused, valid positions 1..{@link Ft4Params#NH1}) for
 * direct correspondence with the Fortran source.
 */
final class Ft4Baseline {
    private static final double DF = 12000.0 / Ft4Params.NFFT1;

    private Ft4Baseline() {}

    /**
     * @param s      1-indexed-style power spectrum, length NH1+1
     * @param nfaBin low edge, already in bin units (not Hz)
     * @param nfbBin high edge, already in bin units (not Hz)
     */
    static double[] compute(double[] s, int nfaBin, int nfbBin) {
        int ia = Math.max((int) Math.round(200.0 / DF), nfaBin);
        int ib = Math.min(Ft4Params.NH1, nfbBin);

        double[] sdb = s.clone();
        for (int i = ia; i <= ib; i++) {
            sdb[i] = 10.0 * Math.log10(sdb[i]);
        }

        int nseg = 10;
        int npct = 10;
        int nterms = 5;
        int nlen = (ib - ia + 1) / nseg;
        int i0 = (ib - ia + 1) / 2;

        List<Double> xs = new ArrayList<>();
        List<Double> ys = new ArrayList<>();
        for (int n = 1; n <= nseg; n++) {
            int ja = ia + (n - 1) * nlen;
            int jb = ja + nlen - 1;
            double[] segment = new double[jb - ja + 1];
            for (int i = ja; i <= jb; i++) {
                segment[i - ja] = sdb[i];
            }
            double base = SpectrumBaseline.percentile(segment, npct);
            for (int i = ja; i <= jb; i++) {
                if (sdb[i] <= base && xs.size() < 1000) {
                    xs.add((double) (i - i0));
                    ys.add(sdb[i]);
                }
            }
        }

        double[] a = SpectrumBaseline.polyfit(toArray(xs), toArray(ys), nterms);

        double[] sbase = new double[s.length];
        for (int i = ia; i <= ib; i++) {
            double t = i - i0;
            double val = a[0] + t * (a[1] + t * (a[2] + t * (a[3] + t * a[4]))) + 0.65;
            sbase[i] = Math.pow(10.0, val / 10.0);
        }
        return sbase;
    }

    private static double[] toArray(List<Double> list) {
        double[] arr = new double[list.size()];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = list.get(i);
        }
        return arr;
    }
}
