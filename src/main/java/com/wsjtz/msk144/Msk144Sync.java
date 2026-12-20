package com.wsjtz.msk144;

/**
 * Port of {@code lib/msk144sync.f90}: the frame-averaging sync fallback.
 * Searches a frequency range for the best sync-word correlation (via
 * {@link Msk144FreqSearch}), then picks the {@code npeaks} largest
 * correlation peaks.
 *
 * <p>Peak locations are 1-based *positions* within the correlation array,
 * not 0-based subscripts -- confirmed directly (gfortran's {@code
 * maxloc} on an array declared with a 0 lower bound still returns
 * 1-based position, verified with a standalone test program), and
 * matching how the original's own downstream callers use {@code
 * npkloc(ipk)} (clamped against 1 and NSPM, a 1-based convention).
 */
final class Msk144Sync {
    private static final int NSPM = Msk144Params.NSPM;

    private Msk144Sync() {}

    static final class Result {
        final boolean success;
        final double xmax;
        final double fest;
        final int[] npkloc; // 1-based positions, length npeaks
        final double[] cRe; // the best-frequency coherently-averaged frame
        final double[] cIm;

        Result(boolean success, double xmax, double fest, int[] npkloc, double[] cRe, double[] cIm) {
            this.success = success;
            this.xmax = xmax;
            this.fest = fest;
            this.npkloc = npkloc;
            this.cRe = cRe;
            this.cIm = cIm;
        }
    }

    static Result sync(double[] cdatRe, double[] cdatIm, int nframes, double ntol, double delf, int[] navmask,
            int npeaks, double fc) {
        int nhalf = (int) Math.round(ntol / delf);
        Msk144FreqSearch.Result fr = Msk144FreqSearch.search(cdatRe, cdatIm, fc, -nhalf, nhalf, delf, nframes,
                navmask);

        double xmax = fr.xmax;
        double fest = fc + fr.bestf;
        double[] xcc = fr.xccs.clone();

        int[] npkloc = new int[npeaks];
        for (int ipk = 0; ipk < npeaks; ipk++) {
            int bestIdx = 0;
            double bestVal = xcc[0];
            for (int i = 1; i < NSPM; i++) {
                if (xcc[i] > bestVal) {
                    bestVal = xcc[i];
                    bestIdx = i;
                }
            }
            int ic2 = bestIdx + 1; // 1-based position, matching gfortran's maxloc
            npkloc[ipk] = ic2;
            int lo = Math.max(0, ic2 - 7);
            int hi = Math.min(NSPM - 1, ic2 + 7);
            for (int i = lo; i <= hi; i++) {
                xcc[i] = 0.0;
            }
        }

        boolean success = xmax >= 1.3;
        return new Result(success, xmax, fest, npkloc, fr.csRe, fr.csIm);
    }
}
