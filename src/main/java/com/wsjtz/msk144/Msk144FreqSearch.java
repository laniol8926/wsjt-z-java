package com.wsjtz.msk144;

/**
 * Port of {@code lib/tweak1.f90} (frequency-shift a complex signal) +
 * {@code lib/msk144_freq_search.f90} (search a frequency range for the
 * one maximizing correlation against the sync-word waveform, after
 * frame-averaging). OpenMP pragmas in the original parallelize this
 * search across frequency sub-ranges; without {@code -fopenmp} those are
 * plain comments, so the original already runs this sequentially over
 * the full range in practice -- ported as a single sequential loop.
 */
final class Msk144FreqSearch {
    private static final int NSPM = Msk144Params.NSPM;

    private Msk144FreqSearch() {}

    /** Port of {@code tweak1.f90}: shifts frequency of an analytic signal. */
    static double[][] tweak1(double[] caRe, double[] caIm, double f0) {
        int jz = caRe.length;
        double[] cbRe = new double[jz];
        double[] cbIm = new double[jz];
        double twopi = 2 * Math.PI;
        double dphi = twopi * f0 / 12000.0;
        double wstepRe = Math.cos(dphi);
        double wstepIm = Math.sin(dphi);
        double wRe = 1.0;
        double wIm = 0.0;
        for (int i = 0; i < jz; i++) {
            double nwRe = wRe * wstepRe - wIm * wstepIm;
            double nwIm = wRe * wstepIm + wIm * wstepRe;
            wRe = nwRe;
            wIm = nwIm;
            cbRe[i] = wRe * caRe[i] - wIm * caIm[i];
            cbIm[i] = wRe * caIm[i] + wIm * caRe[i];
        }
        return new double[][] {cbRe, cbIm};
    }

    static final class Result {
        final double xmax;
        final double bestf;
        final double[] csRe; // the best-frequency coherently-averaged frame
        final double[] csIm;
        final double[] xccs; // correlation magnitude vs shift, length NSPM

        Result(double xmax, double bestf, double[] csRe, double[] csIm, double[] xccs) {
            this.xmax = xmax;
            this.bestf = bestf;
            this.csRe = csRe;
            this.csIm = csIm;
            this.xccs = xccs;
        }
    }

    /** @param cdatRe/cdatIm the analytic signal, {@code nframes*NSPM} samples
     *  @param navmask       which of the {@code nframes} frames to average */
    static Result search(double[] cdatRe, double[] cdatIm, double fc, int if1, int if2, double delf,
            int nframes, int[] navmask) {
        int navg = 0;
        for (int m : navmask) {
            navg += m;
        }
        double fac = 1.0 / (48.0 * Math.sqrt((double) navg));

        double xmax = 0;
        double bestf = 0;
        double[] cs = null;
        double[] csI = null;
        double[] xccs = null;

        for (int ifr = if1; ifr <= if2; ifr++) {
            double ferr = ifr * delf;
            double[][] cdat2 = tweak1(cdatRe, cdatIm, -(fc + ferr));

            double[] cRe = new double[NSPM];
            double[] cIm = new double[NSPM];
            for (int i = 1; i <= nframes; i++) {
                if (navmask[i - 1] == 1) {
                    int ib = (i - 1) * NSPM;
                    for (int k = 0; k < NSPM; k++) {
                        cRe[k] += cdat2[0][ib + k];
                        cIm[k] += cdat2[1][ib + k];
                    }
                }
            }

            double[] ct2Re = new double[2 * NSPM];
            double[] ct2Im = new double[2 * NSPM];
            System.arraycopy(cRe, 0, ct2Re, 0, NSPM);
            System.arraycopy(cIm, 0, ct2Im, 0, NSPM);
            System.arraycopy(cRe, 0, ct2Re, NSPM, NSPM);
            System.arraycopy(cIm, 0, ct2Im, NSPM, NSPM);

            double[] xcc = new double[NSPM];
            double localMax = 0;
            for (int ish = 0; ish < NSPM; ish++) {
                double sumRe = 0;
                double sumIm = 0;
                for (int k = 0; k < 42; k++) {
                    double aRe = ct2Re[ish + k] + ct2Re[336 + ish + k];
                    double aIm = ct2Im[ish + k] + ct2Im[336 + ish + k];
                    double cbRe = Msk144Params.CB_RE[k];
                    double cbIm = Msk144Params.CB_IM[k];
                    // Fortran's dot_product on complex arrays conjugates
                    // the FIRST argument: sum(conjg(a) * cb).
                    sumRe += aRe * cbRe + aIm * cbIm;
                    sumIm += aRe * cbIm - aIm * cbRe;
                }
                double mag = Math.hypot(sumRe, sumIm);
                xcc[ish] = mag;
                if (mag > localMax) {
                    localMax = mag;
                }
            }

            double xb = localMax * fac;
            if (xb > xmax) {
                xmax = xb;
                bestf = ferr;
                cs = cRe;
                csI = cIm;
                xccs = xcc;
            }
        }

        return new Result(xmax, bestf, cs, csI, xccs);
    }
}
