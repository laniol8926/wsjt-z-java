package com.wsjtz.jt65;

import com.wsjtz.ft8.decode.SpectrumBaseline;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of {@code lib/sync65.f90} + {@code lib/xcor.f90} + {@code
 * lib/slope.f90} + {@code lib/peakup.f90} + {@code lib/db.f90}: the JT65
 * candidate search. Cross-correlates the time series at each frequency
 * bin against the 126-bit sync pattern over a window of time lags,
 * removes a best-fit slope (the correlation's own baseline drifts across
 * the long ~47s lag window), and picks local maxima across frequency as
 * candidates. Restricted to {@code bVHF=false} and {@code nrobust=0}, per
 * the project's scope (see README) -- so {@code fdot} is always 0, which
 * collapses {@code xcor}'s per-symbol frequency-drift lookup to a plain
 * column read from the symbol-spectrum array.
 */
final class CandidateSearch65 {
    private static final int LAG1 = -32;
    private static final int LAG2 = 82;
    private static final int NSYM = 126;
    private static final double DF = Jt65Params.DF;

    private CandidateSearch65() {}

    static final class Candidate {
        final double freq;
        final double dt;
        final double sync;
        final double flip;

        Candidate(double freq, double dt, double sync, double flip) {
            this.freq = freq;
            this.dt = dt;
            this.sync = sync;
            this.flip = flip;
        }
    }

    static List<Candidate> search(double[][] ss, int nqsym, double nfa, double nfb, double thresh0) {
        int ia = Math.max(2, (int) Math.round(nfa / DF));
        int ib = Math.min(Jt65Params.NSZ - 1, (int) Math.round(nfb / DF));

        double[] ccfred = new double[Jt65Params.NSZ + 2]; // 1-indexed-style, +1 for ib+1 access
        double ccfmax = 0;
        for (int i = ia; i <= ib; i++) {
            Xcor result = xcor(ss, i, nqsym);
            slope(result.ccf, LAG1, LAG2, result.lagpk - LAG1 + 1.0);
            ccfred[i] = result.ccf[result.lagpk - LAG1];
            if (ccfred[i] > ccfmax) {
                ccfmax = ccfred[i];
            }
        }

        double[] window = new double[ib - ia + 1];
        System.arraycopy(ccfred, ia, window, 0, ib - ia + 1);
        double xmed = SpectrumBaseline.percentile(window, 35);
        for (int i = ia; i <= ib; i++) {
            ccfred[i] -= xmed;
        }
        ccfred[ia - 1] = ccfred[ia];
        ccfred[ib + 1] = ccfred[ib];

        List<Candidate> candidates = new ArrayList<>();
        for (int i = ia; i <= ib; i++) {
            if (candidates.size() >= 300) {
                break;
            }
            if (ccfred[i] >= thresh0 && ccfred[i] > ccfred[i - 1] && ccfred[i] > ccfred[i + 1]) {
                double freq = i * DF;
                Xcor result = xcor(ss, i, nqsym);
                slope(result.ccf, LAG1, LAG2, result.lagpk - LAG1 + 1.0);
                double xlag = result.lagpk;
                if (result.lagpk > LAG1 && result.lagpk < LAG2) {
                    // NB: the original passes the scan loop's global ccfmax as
                    // the peak's own value here (lib/sync65.f90), not the
                    // true local peak -- ported exactly, not a transcription
                    // slip.
                    double dx2 = peakup(result.ccf[result.lagpk - LAG1 - 1], ccfmax,
                            result.ccf[result.lagpk - LAG1 + 1]);
                    xlag = result.lagpk + dx2;
                }
                double dtx = xlag * 1024.0 / 11025.0;
                candidates.add(new Candidate(freq, dtx, ccfred[i], result.flip));
            }
        }
        return candidates;
    }

    private static final class Xcor {
        final double[] ccf; // indexed 0..(LAG2-LAG1), representing lag LAG1..LAG2
        final int lagpk;
        final double flip;

        Xcor(double[] ccf, int lagpk, double flip) {
            this.ccf = ccf;
            this.lagpk = lagpk;
            this.flip = flip;
        }
    }

    /** Port of {@code xcor.f90}, with {@code fdot} fixed at 0 (see class doc). */
    private static Xcor xcor(double[][] ss, int ipk, int nsteps) {
        double[] a = new double[nsteps + 1]; // 1-indexed-style
        for (int j = 1; j <= nsteps; j++) {
            a[j] = ss[j][ipk];
        }

        int n = LAG2 - LAG1 + 1;
        double[] ccf = new double[n];
        double ccfmax = 0;
        double ccfmin = 0;
        int lagpk = 0;
        int lagmin = 0;
        for (int lag = LAG1; lag <= LAG2; lag++) {
            double x = 0;
            for (int i = 1; i <= NSYM; i++) {
                int j = 4 * i - 3 + lag;
                if (j >= 1 && j <= nsteps) {
                    x += a[j] * Jt65Params.PR[i];
                }
            }
            int idx = lag - LAG1;
            ccf[idx] = 2 * x;
            if (ccf[idx] > ccfmax) {
                ccfmax = ccf[idx];
                lagpk = lag;
            }
            if (ccf[idx] < ccfmin) {
                ccfmin = ccf[idx];
                lagmin = lag;
            }
        }

        double flip = 1.0;
        if (-ccfmin > ccfmax) {
            for (int idx = 0; idx < n; idx++) {
                ccf[idx] = -ccf[idx];
            }
            lagpk = lagmin;
            flip = -1.0;
        }
        return new Xcor(ccf, lagpk, flip);
    }

    /** Port of {@code slope.f90}. Operates on {@code ccf}, indexed 0 ..
     * (lag2-lag1), with {@code xpk} a 1-indexed position within it
     * (matching the Fortran caller's own {@code lagpk-lag1+1.0}
     * convention). */
    private static void slope(double[] ccf, int lag1, int lag2, double xpk) {
        int npts = lag2 - lag1 + 1;
        double sumw = 0;
        double sumx = 0;
        double sumy = 0;
        double sumx2 = 0;
        double sumxy = 0;
        for (int i = 1; i <= npts; i++) {
            if (Math.abs(i - xpk) > 4.0) {
                sumw += 1.0;
                sumx += i;
                sumy += ccf[i - 1];
                sumx2 += (double) i * i;
                sumxy += i * ccf[i - 1];
            }
        }
        double delta = sumw * sumx2 - sumx * sumx;
        double a = (sumx2 * sumy - sumx * sumxy) / delta;
        double b = (sumw * sumxy - sumx * sumy) / delta;

        double sq = 0;
        for (int i = 1; i <= npts; i++) {
            ccf[i - 1] -= a + b * i;
            if (Math.abs(i - xpk) > 4.0) {
                sq += ccf[i - 1] * ccf[i - 1];
            }
        }
        double rms = Math.sqrt(sq / (sumw - 4.0));
        for (int i = 0; i < npts; i++) {
            ccf[i] /= rms;
        }
    }

    /** Port of {@code peakup.f90}: quadratic interpolation of a parabola's
     * vertex offset from three equally-spaced points. */
    private static double peakup(double ym, double y0, double yp) {
        double b = (yp - ym) / 2.0;
        double c = (yp + ym - 2.0 * y0) / 2.0;
        return -b / (2.0 * c);
    }
}
