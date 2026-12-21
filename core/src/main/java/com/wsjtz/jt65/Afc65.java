package com.wsjtz.jt65;

/**
 * Port of {@code lib/afc65b.f90} + {@code lib/fchisq65.f90} + {@code
 * lib/ccf2.f90} + {@code lib/twkfreq65.f90}: the AFC (automatic frequency
 * control) stage. Jointly fits a frequency offset, linear drift, and
 * quadratic curvature (a(1), a(2), a(3)) by maximizing a sync correlation
 * metric, using a coarse 2D grid search followed by a Powell-style
 * direction-set line-search optimizer (the classic Numerical-Recipes-
 * style "linmin" pattern: step until worse, reverse if the first step was
 * already worse, keep stepping while improving, then fit a parabola
 * through the last three points) -- the only numerical-optimization
 * algorithm in this whole project, with no equivalent in FT8/FT4/WSPR.
 *
 * <p>{@code fchisq65}'s own single-entry memoization cache (skip
 * recomputing the mixed/integrated signal {@code csx} when {@code a}
 * hasn't changed since the last call) is dropped here -- it's a pure
 * performance optimization tied to this exact optimizer's call pattern,
 * never a correctness concern, confirmed by inspection: the only effect
 * of a cache hit is to skip recomputing values that would come out
 * identical anyway.
 */
final class Afc65 {
    private static final double TWOPI = 2 * Math.PI;

    private Afc65() {}

    static final class FitResult {
        final double[] a; // 1-indexed-style, length 6 (a[1..3] meaningful)
        final double ccfbest;
        final double dtbest;

        FitResult(double[] a, double ccfbest, double dtbest) {
            this.a = a;
            this.ccfbest = ccfbest;
            this.dtbest = dtbest;
        }
    }

    /** @param cxRe/cxIm the 1378.125 Sa/s complex signal (0-indexed)
     *  @param fsample   344.53125 (the afc65b call always uses the
     *                   fil6521-downsampled rate)
     *  @param nflip     +1.0 or -1.0, from the candidate's sync polarity
     *  @param dt0       initial DT estimate (candidate's {@code dt}) */
    static FitResult afc65b(double[] cxRe, double[] cxIm, int npts, double fsample, double nflip, double dt0) {
        double[] a = new double[6];
        double a1 = 0;
        double a2 = 0;
        double ccfmax = 0;
        double dtmax = dt0;
        int i2 = 8; // mode65=1 -> 8*mode65
        int i1 = -i2;
        int j2 = 8;
        int j1 = -j2;
        int istep = 2; // 2*mode65

        for (int iter = 1; iter <= 2; iter++) {
            for (int i = i1; i <= i2; i += istep) {
                a[1] = i;
                for (int j = j1; j <= j2; j += istep) {
                    a[2] = j;
                    Fchisq result = fchisq65(cxRe, cxIm, npts, fsample, nflip, a);
                    if (result.ccf > ccfmax) {
                        a1 = a[1];
                        a2 = a[2];
                        ccfmax = result.ccf;
                        dtmax = result.dtmax;
                    }
                }
            }
            i1 = (int) a1 - istep;
            i2 = (int) a1 + istep;
            j1 = (int) a2 - istep;
            j2 = (int) a2 + istep;
            istep = 1;
        }

        a[1] = a1;
        a[2] = a2;
        a[3] = 0;
        a[4] = 0;
        double[] deltaa = new double[6];
        deltaa[1] = 2.0;
        deltaa[2] = 2.0;
        deltaa[3] = 1.0;
        int nterms = 2;

        double chisqr0 = 1.0e6;
        for (int iter = 1; iter <= 100; iter++) {
            for (int j = 1; j <= nterms; j++) {
                Fchisq r1 = fchisq65(cxRe, cxIm, npts, fsample, nflip, a);
                double chisq1 = r1.chisq;
                double fn = 0;
                double delta = deltaa[j];

                a[j] += delta;
                Fchisq r2 = fchisq65(cxRe, cxIm, npts, fsample, nflip, a);
                double chisq2 = r2.chisq;
                while (chisq2 == chisq1) {
                    a[j] += delta;
                    r2 = fchisq65(cxRe, cxIm, npts, fsample, nflip, a);
                    chisq2 = r2.chisq;
                }
                ccfmax = r2.ccf;
                dtmax = r2.dtmax;

                if (chisq2 > chisq1) {
                    delta = -delta;
                    a[j] += delta;
                    double tmp = chisq1;
                    chisq1 = chisq2;
                    chisq2 = tmp;
                }

                double chisq3;
                while (true) {
                    fn += 1.0;
                    a[j] += delta;
                    Fchisq r3 = fchisq65(cxRe, cxIm, npts, fsample, nflip, a);
                    chisq3 = r3.chisq;
                    ccfmax = r3.ccf;
                    dtmax = r3.dtmax;
                    if (chisq3 < chisq2) {
                        chisq1 = chisq2;
                        chisq2 = chisq3;
                        continue;
                    }
                    break;
                }

                delta = delta * (1.0 / (1.0 + (chisq1 - chisq2) / (chisq3 - chisq2)) + 0.5);
                a[j] -= delta;
                deltaa[j] = deltaa[j] * fn / 3.0;
            }
            Fchisq rFinal = fchisq65(cxRe, cxIm, npts, fsample, nflip, a);
            double chisqr = rFinal.chisq;
            ccfmax = rFinal.ccf;
            dtmax = rFinal.dtmax;
            double fdiff = chisqr / chisqr0 - 1.0;
            if (Math.abs(fdiff) < 0.0001) {
                break;
            }
            chisqr0 = chisqr;
        }

        double ccfbest = ccfmax * (1378.125 / fsample) * (1378.125 / fsample);
        return new FitResult(a, ccfbest, dtmax);
    }

    private static final class Fchisq {
        final double chisq; // -ccfmax: the minimized quantity
        final double ccf;
        final double dtmax;

        Fchisq(double chisq, double ccf, double dtmax) {
            this.chisq = chisq;
            this.ccf = ccf;
            this.dtmax = dtmax;
        }
    }

    /** Port of {@code fchisq65.f90}. */
    private static Fchisq fchisq65(double[] cxRe, double[] cxIm, int npts, double fsample, double nflip,
            double[] a) {
        double baud = 11025.0 / 4096.0;
        int nsps = (int) Math.round(fsample / baud);
        int ndiv = 16;
        int nout = ndiv * npts / nsps;
        double dtstep = 1.0 / (ndiv * baud);

        double[] csxRe = new double[npts + 1];
        double[] csxIm = new double[npts + 1];
        double wRe = 1.0;
        double wIm = 0.0;
        double wstepRe = 1.0;
        double wstepIm = 0.0;
        double x0 = 0.5 * (npts + 1);
        double s = 2.0 / npts;
        for (int i = 1; i <= npts; i++) {
            double x = s * (i - x0);
            if (i % 100 == 1) {
                double p2 = 1.5 * x * x - 0.5;
                double dphi = (a[1] + x * a[2] + p2 * a[3]) * (TWOPI / fsample);
                wstepRe = Math.cos(dphi);
                wstepIm = Math.sin(dphi);
            }
            double nwRe = wRe * wstepRe - wIm * wstepIm;
            double nwIm = wRe * wstepIm + wIm * wstepRe;
            wRe = nwRe;
            wIm = nwIm;
            double cxrI = cxRe[i - 1];
            double cxiI = cxIm[i - 1];
            csxRe[i] = csxRe[i - 1] + (wRe * cxrI - wIm * cxiI);
            csxIm[i] = csxIm[i - 1] + (wRe * cxiI + wIm * cxrI);
        }

        double fac = 1.0e-4;
        double[] ss = new double[nout + 1];
        for (int i = 1; i <= nout; i++) {
            int j = nsps + (i - 1) * nsps / 16;
            int k = j - nsps;
            ss[i] = 0;
            if (k >= 0 && j <= npts) {
                double zRe = csxRe[j] - csxRe[k];
                double zIm = csxIm[j] - csxIm[k];
                ss[i] = fac * (zRe * zRe + zIm * zIm);
            }
        }

        Ccf2Result r = ccf2(ss, nout, nflip);
        double ccfmax = Math.max(0.0, r.ccfbest);
        double dtmax = r.xlagpk * dtstep;
        return new Fchisq(-ccfmax, ccfmax, dtmax);
    }

    private static final class Ccf2Result {
        final double ccfbest;
        final double xlagpk;

        Ccf2Result(double ccfbest, double xlagpk) {
            this.ccfbest = ccfbest;
            this.xlagpk = xlagpk;
        }
    }

    /** Port of {@code ccf2.f90}: cross-correlates a 1/16-symbol-stepped
     * power series against the 126-bit sync pattern over DT lags from
     * -3.6s to +5.0s. */
    private static Ccf2Result ccf2(double[] ss, int nz, double nflip) {
        int lagMin = -112;
        int lagMax = 258;
        double[] ccf = new double[lagMax - lagMin + 1];
        double ccfbest = 0;
        int lagpk = 0;
        double xlagpk = 0;
        for (int lag = lagMin; lag <= lagMax; lag++) {
            double s0 = 0;
            double s1 = 0;
            for (int i = 1; i <= Jt65Params.NSYM; i++) {
                int j = 16 * (i - 1) + 1 + lag;
                if (j >= 1 && j <= nz - 8) {
                    double x = ss[j];
                    if (Jt65Params.NPRC[i - 1] == 0) {
                        s0 += x;
                    } else {
                        s1 += x;
                    }
                }
            }
            int idx = lag - lagMin;
            ccf[idx] = nflip * (s1 - s0);
            if (ccf[idx] > ccfbest) {
                ccfbest = ccf[idx];
                lagpk = lag;
                xlagpk = lagpk;
            }
        }
        if (lagpk > -lagMax && lagpk < lagMax) {
            double dx = peakup(ccf[lagpk - 1 - lagMin], ccf[lagpk - lagMin], ccf[lagpk + 1 - lagMin]);
            xlagpk = lagpk + dx;
        }
        return new Ccf2Result(ccfbest, xlagpk);
    }

    private static double peakup(double ym, double y0, double yp) {
        double b = (yp - ym) / 2.0;
        double c = (yp + ym - 2.0 * y0) / 2.0;
        return -b / (2.0 * c);
    }

    /** Port of {@code twkfreq65.f90}: applies the AFC frequency/drift/
     * curvature correction to the time-domain signal, in place. */
    static void twkfreq65(double[] cRe, double[] cIm, double[] a) {
        int n5 = cRe.length;
        double wRe = 1.0;
        double wIm = 0.0;
        double wstepRe = 1.0;
        double wstepIm = 0.0;
        double x0 = 0.5 * (n5 + 1);
        double s = 2.0 / n5;
        for (int i = 1; i <= n5; i++) {
            double x = s * (i - x0);
            if (i % 100 == 1) {
                double p2 = 1.5 * x * x - 0.5;
                double dphi = (a[1] + x * a[2] + p2 * a[3]) * (TWOPI / 1378.125);
                wstepRe = Math.cos(dphi);
                wstepIm = Math.sin(dphi);
            }
            double nwRe = wRe * wstepRe - wIm * wstepIm;
            double nwIm = wRe * wstepIm + wIm * wstepRe;
            wRe = nwRe;
            wIm = nwIm;
            double cr = cRe[i - 1];
            double ci = cIm[i - 1];
            cRe[i - 1] = wRe * cr - wIm * ci;
            cIm[i - 1] = wRe * ci + wIm * cr;
        }
    }
}
