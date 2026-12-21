package com.wsjtz.msk144;

import com.wsjtz.fft.Fft;
import com.wsjtz.ft8.message.CallsignHashTable;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of {@code lib/msk144spd.f90}: the short-ping decoder, the
 * primary/most-used decode path for real (short) meteor pings. Coarse
 * carrier search via the squared-signal spectrum (seeking the MSK
 * 2000/4000 Hz tone pattern), candidate time/frequency detection, then
 * sync+decode per candidate.
 *
 * <p>Only the single value this subroutine needs from {@code indexx}
 * (the value at a given percentile rank) is computed here, via a plain
 * sort -- the full sort permutation the original computes isn't needed
 * for anything else. A few locals in the original ({@code tpat}, {@code
 * fdiff}, the per-candidate {@code snrs}) are computed but never
 * actually used by anything downstream; dropped here, not ported.
 */
final class Msk144Spd {
    private static final int NSPM = Msk144Params.NSPM;
    private static final int NFFT = NSPM;
    private static final int MAXCAND = 5;
    private static final int[][] NAVPATTERNS = {
        {0, 1, 0}, {1, 0, 0}, {0, 0, 1}, {1, 1, 0}, {0, 1, 1}, {1, 1, 1}
    };
    private static final double[] RCW = buildRcw();

    private Msk144Spd() {}

    private static double[] buildRcw() {
        double[] rcw = new double[12];
        for (int i = 0; i < 12; i++) {
            double angle = i * Math.PI / 12.0;
            rcw[i] = (1 - Math.cos(angle)) / 2.0;
        }
        return rcw;
    }

    static final class Result {
        final boolean success;
        final String message;
        final double fret;
        final double tret;

        Result(boolean success, String message, double fret, double tret) {
            this.success = success;
            this.message = message;
            this.fret = fret;
            this.tret = tret;
        }

        static Result failure() {
            return new Result(false, null, 0, 0);
        }
    }

    static Result decode(double[] cbigRe, double[] cbigIm, int n, double ntol, double fc,
            CallsignHashTable hashTable) {
        double fs = 12000.0;
        double df = fs / NFFT;

        int nstep = (n - NSPM) / 216;
        double[] detmet = new double[nstep + 1]; // 1-indexed-style
        double[] detmet2 = new double[nstep + 1];
        double[] detfer = new double[nstep + 1];

        double nfhi = 2 * (fc + 500);
        double nflo = 2 * (fc - 500);
        int ihlo = (int) Math.round((nfhi - 2 * ntol) / df) + 1;
        int ihhi = (int) Math.round((nfhi + 2 * ntol) / df) + 1;
        int illo = (int) Math.round((nflo - 2 * ntol) / df) + 1;
        int ilhi = (int) Math.round((nflo + 2 * ntol) / df) + 1;
        int i2000 = (int) Math.round(nflo / df) + 1;
        int i4000 = (int) Math.round(nfhi / df) + 1;

        for (int istp = 1; istp <= nstep; istp++) {
            int ns = 1 + 216 * (istp - 1);
            int ne = ns + NSPM - 1;
            if (ne > n) {
                break;
            }
            double[] ctmpRe = new double[NFFT];
            double[] ctmpIm = new double[NFFT];
            for (int i = 0; i < NSPM; i++) {
                double re = cbigRe[ns - 1 + i];
                double im = cbigIm[ns - 1 + i];
                // ctmp = ctmp**2 (complex square)
                ctmpRe[i] = re * re - im * im;
                ctmpIm[i] = 2 * re * im;
            }
            for (int i = 0; i < 12; i++) {
                ctmpRe[i] *= RCW[i];
                ctmpIm[i] *= RCW[i];
            }
            for (int i = 0; i < 12; i++) {
                double w = RCW[11 - i];
                ctmpRe[NSPM - 12 + i] *= w;
                ctmpIm[NSPM - 12 + i] *= w;
            }

            Fft.forward(ctmpRe, ctmpIm);
            double[] tonespec = new double[NFFT];
            for (int i = 0; i < NFFT; i++) {
                double mag2 = ctmpRe[i] * ctmpRe[i] + ctmpIm[i] * ctmpIm[i];
                tonespec[i] = mag2; // abs(ctmp)**2, ctmp already squared above
            }

            PeakResult high = findPeak(ctmpRe, ctmpIm, tonespec, ihlo, ihhi);
            double ah = high.amp;
            double ahavp = (sumInWindow(tonespec, ihlo, ihhi) - ah) / (ihhi - ihlo + 1);
            double trath = ah / (ahavp + 0.01);

            PeakResult low = findPeak(ctmpRe, ctmpIm, tonespec, illo, ilhi);
            double al = low.amp;
            double alavp = (sumInWindow(tonespec, illo, ilhi) - al) / (ilhi - illo + 1);
            double tratl = al / (alavp + 0.01);

            double ferrh = (high.pos + high.delta - i4000) * df / 2.0;
            double ferrl = (low.pos + low.delta - i2000) * df / 2.0;
            double ferr = (ah >= al) ? ferrh : ferrl;

            detmet[istp] = Math.max(ah, al);
            detmet2[istp] = Math.max(trath, tratl);
            detfer[istp] = ferr;
        }

        double[] sorted = new double[nstep];
        System.arraycopy(detmet, 1, sorted, 0, nstep);
        java.util.Arrays.sort(sorted);
        double xmed = sorted[nstep / 4 - 1];
        for (int i = 1; i <= nstep; i++) {
            detmet[i] /= xmed;
        }

        List<Integer> nstart = new ArrayList<>();
        List<Double> ferrs = new ArrayList<>();

        for (int ip = 0; ip < MAXCAND; ip++) {
            int il = argmax(detmet, nstep);
            if (detmet[il] < 3.0) {
                break;
            }
            if (Math.abs(detfer[il]) <= ntol) {
                nstart.add(1 + (il - 1) * 216 + 1);
                ferrs.add(detfer[il]);
            }
            detmet[il] = 0.0;
        }

        if (nstart.size() < 3) {
            for (int ip = 0; ip < MAXCAND - nstart.size(); ip++) {
                int il = argmax(detmet2, nstep);
                if (detmet2[il] < 12.0) {
                    break;
                }
                if (Math.abs(detfer[il]) <= ntol) {
                    nstart.add(1 + (il - 1) * 216 + 1);
                    ferrs.add(detfer[il]);
                }
                detmet2[il] = 0.0;
            }
        }

        int npeaks = 2;
        double ntol0 = 8;
        double deltaf = 2.0;
        for (int icand = 0; icand < nstart.size(); icand++) {
            int ib = Math.max(1, nstart.get(icand) - NSPM);
            int ie = ib - 1 + 3 * NSPM;
            if (ie > n) {
                ie = n;
                ib = ie - 3 * NSPM + 1;
            }
            double[] cdatRe = new double[3 * NSPM];
            double[] cdatIm = new double[3 * NSPM];
            System.arraycopy(cbigRe, ib - 1, cdatRe, 0, ie - ib + 1);
            System.arraycopy(cbigIm, ib - 1, cdatIm, 0, ie - ib + 1);
            double fo = fc + ferrs.get(icand);

            for (int[] navmask : NAVPATTERNS) {
                Msk144Sync.Result syncResult = Msk144Sync.sync(cdatRe, cdatIm, 3, ntol0, deltaf, navmask, npeaks,
                        fo);
                if (!syncResult.success) {
                    continue;
                }
                for (int ipk = 0; ipk < npeaks; ipk++) {
                    for (int is = 1; is <= 3; is++) {
                        int ic0 = syncResult.npkloc[ipk];
                        if (is == 2) {
                            ic0 = Math.max(1, ic0 - 1);
                        }
                        if (is == 3) {
                            ic0 = Math.min(NSPM, ic0 + 1);
                        }
                        double[][] shifted = cshift(syncResult.cRe, syncResult.cIm, ic0 - 1);
                        Msk144DecodeFrame.Result frame = Msk144DecodeFrame.decode(shifted[0], shifted[1], hashTable);
                        if (frame.success) {
                            double tret = (nstart.get(icand) + NSPM / 2) / fs;
                            return new Result(true, frame.message, syncResult.fest, tret);
                        }
                    }
                }
            }
        }

        return Result.failure();
    }

    private static double[][] cshift(double[] re, double[] im, int shift) {
        int n = re.length;
        double[] outRe = new double[n];
        double[] outIm = new double[n];
        for (int i = 0; i < n; i++) {
            int src = ((i + shift) % n + n) % n;
            outRe[i] = re[src];
            outIm[i] = im[src];
        }
        return new double[][] {outRe, outIm};
    }

    private static final class PeakResult {
        final int pos;
        final double amp;
        final double delta;

        PeakResult(int pos, double amp, double delta) {
            this.pos = pos;
            this.amp = amp;
            this.delta = delta;
        }
    }

    /** @param ctmpRe/ctmpIm the (squared-signal) complex spectrum, 0-indexed
     *  @param tonespec      its power, 0-indexed
     *  @param lo/hi         1-indexed-style bounds matching the Fortran window */
    private static PeakResult findPeak(double[] ctmpRe, double[] ctmpIm, double[] tonespec, int lo, int hi) {
        int bestIdx = lo;
        double bestVal = tonespec[lo - 1];
        for (int i = lo; i <= hi; i++) {
            if (tonespec[i - 1] > bestVal) {
                bestVal = tonespec[i - 1];
                bestIdx = i;
            }
        }
        // delta = -Real[ (c(ihpk-1)-c(ihpk+1)) / (2*c(ihpk)-c(ihpk-1)-c(ihpk+1)) ]
        double numRe = ctmpRe[bestIdx - 2] - ctmpRe[bestIdx];
        double numIm = ctmpIm[bestIdx - 2] - ctmpIm[bestIdx];
        double denRe = 2 * ctmpRe[bestIdx - 1] - ctmpRe[bestIdx - 2] - ctmpRe[bestIdx];
        double denIm = 2 * ctmpIm[bestIdx - 1] - ctmpIm[bestIdx - 2] - ctmpIm[bestIdx];
        double denomSq = denRe * denRe + denIm * denIm;
        double ratioRe = (numRe * denRe + numIm * denIm) / denomSq;
        double delta = -ratioRe;
        return new PeakResult(bestIdx, bestVal, delta);
    }

    private static double sumInWindow(double[] tonespec, int lo, int hi) {
        double sum = 0;
        for (int i = lo; i <= hi; i++) {
            sum += tonespec[i - 1];
        }
        return sum;
    }

    private static int argmax(double[] arr, int nstep) {
        int best = 1;
        double bestVal = arr[1];
        for (int i = 1; i <= nstep; i++) {
            if (arr[i] > bestVal) {
                bestVal = arr[i];
                best = i;
            }
        }
        return best;
    }
}
