package com.wsjtz.fst4;

/**
 * Correlates a downsampled FST4 signal against the two 8-symbol
 * Costas-like sync words at the frame's 5 sync positions, ported from
 * {@code sync_fst4} + {@code fst4_sync_search} in {@code
 * fst4_decode.f90}. Specialized to {@code hmod=1} (fixed in this
 * project's scope) and {@code ncoh=8} (full 8-symbol coherent
 * combination, this project's chosen search depth -- the {@code
 * ncoh<0} non-coherent branch of {@code sync_fst4} is never reached)
 * and {@code emedelay=0} (non-EME). Public: {@code iwspr}-independent,
 * reused unmodified by {@code com.wsjtz.fst4w} (FST4W).
 */
public final class Fst4Sync {
    private Fst4Sync() {}

    private static final int[] ISYNCWORD1 = {0, 1, 3, 2, 1, 0, 2, 3};
    private static final int[] ISYNCWORD2 = {2, 3, 1, 0, 3, 2, 0, 1};

    public static final class Result {
        public final double sync;
        public final double fcBest;
        public final int isBest;

        Result(double sync, double fcBest, int isBest) {
            this.sync = sync;
            this.fcBest = fcBest;
            this.isBest = isBest;
        }
    }

    /**
     * @param c2Re downsampled complex signal, real part (0-indexed)
     * @param c2Im downsampled complex signal, imag part
     * @param fs2 downsampled sample rate (Hz)
     * @param nss samples per symbol at fs2
     */
    public static Result search(double[] c2Re, double[] c2Im, double fs2, int nss) {
        int nspsec = (int) fs2;
        double baud = fs2 / nss;
        double fc1 = 0.0;
        int is0 = (int) (1.5 * nspsec);
        int ishw = (int) (1.5 * nspsec);

        double sbest = -1e30;
        double fcBest = 0;
        int isBest = 0;
        for (int iff = -12; iff <= 12; iff++) {
            double fc = fc1 + 0.1 * baud * iff;
            int lo = Math.max(1, is0 - ishw);
            int hi = is0 + ishw;
            for (int istart = lo; istart <= hi; istart += 4) {
                double sync = syncPower(c2Re, c2Im, istart, fc, fs2, nss);
                if (sync > sbest) {
                    fcBest = fc;
                    isBest = istart;
                    sbest = sync;
                }
            }
        }

        fc1 = fcBest;
        is0 = isBest;
        ishw = 4;
        double sbest2 = 0.0;
        for (int iff = -7; iff <= 7; iff++) {
            double fc = fc1 + 0.02 * baud * iff;
            int lo = Math.max(1, is0 - ishw);
            int hi = is0 + ishw;
            for (int istart = lo; istart <= hi; istart++) {
                double sync = syncPower(c2Re, c2Im, istart, fc, fs2, nss);
                if (sync > sbest2) {
                    fcBest = fc;
                    isBest = istart;
                    sbest2 = sync;
                }
            }
        }

        return new Result(sbest2, fcBest, isBest);
    }

    /** Ported from {@code sync_fst4}, {@code ncoh=8} (full coherent) path only. */
    private static double syncPower(double[] cd0Re, double[] cd0Im, int i0, double f0, double fs, int nss) {
        int nz = 8 * nss;
        double twopi = 2 * Math.PI;
        double dt = 1.0 / fs;

        double[] csync1Re = new double[nz];
        double[] csync1Im = new double[nz];
        double[] csync2Re = new double[nz];
        double[] csync2Im = new double[nz];
        int k = 0;
        double phi1 = 0;
        double phi2 = 0;
        for (int i = 0; i < 8; i++) {
            double dphi1 = twopi * (ISYNCWORD1[i] - 1.5) / nss;
            double dphi2 = twopi * (ISYNCWORD2[i] - 1.5) / nss;
            for (int j = 0; j < nss; j++) {
                csync1Re[k] = Math.cos(phi1);
                csync1Im[k] = Math.sin(phi1);
                csync2Re[k] = Math.cos(phi2);
                csync2Im[k] = Math.sin(phi2);
                phi1 = mod(phi1 + dphi1, twopi);
                phi2 = mod(phi2 + dphi2, twopi);
                k++;
            }
        }

        double dphi = twopi * f0 * dt;
        double phi = 0;
        double[] csynct1Re = new double[nz];
        double[] csynct1Im = new double[nz];
        double[] csynct2Re = new double[nz];
        double[] csynct2Im = new double[nz];
        for (int i = 0; i < nz; i++) {
            double twkRe = Math.cos(phi);
            double twkIm = Math.sin(phi);
            csynct1Re[i] = twkRe * csync1Re[i] - twkIm * csync1Im[i];
            csynct1Im[i] = twkRe * csync1Im[i] + twkIm * csync1Re[i];
            csynct2Re[i] = twkRe * csync2Re[i] - twkIm * csync2Im[i];
            csynct2Im[i] = twkRe * csync2Im[i] + twkIm * csync2Re[i];
            phi = mod(phi + dphi, twopi);
        }

        int np = cd0Re.length;
        // i0 is already a 0-indexed offset into cd0 (cd0 is declared
        // 0:np-1 in the original, and istart/i0 is used directly as its
        // subscript -- istart's own search range just never reaches 0).
        int i1 = i0;
        int i2 = i1 + 38 * nss;
        int i3 = i1 + 76 * nss;
        int i4 = i1 + 114 * nss;
        int i5 = i1 + 152 * nss;

        double s1 = i1 >= 1 ? corrMag(cd0Re, cd0Im, i1, csynct1Re, csynct1Im, nz) / nz : 0;
        double s2 = corrMag(cd0Re, cd0Im, i2, csynct2Re, csynct2Im, nz) / nz;
        double s3 = corrMag(cd0Re, cd0Im, i3, csynct1Re, csynct1Im, nz) / nz;
        double s4 = corrMag(cd0Re, cd0Im, i4, csynct2Re, csynct2Im, nz) / nz;
        double s5 = (i5 + nz - 1 <= np) ? corrMag(cd0Re, cd0Im, i5, csynct1Re, csynct1Im, nz) / nz : 0;

        return s1 + s2 + s3 + s4 + s5;
    }

    private static double corrMag(
            double[] cdRe, double[] cdIm, int offset, double[] refRe, double[] refIm, int n) {
        double sumRe = 0, sumIm = 0;
        for (int k = 0; k < n; k++) {
            double br = cdRe[offset + k], bi = cdIm[offset + k];
            double rr = refRe[k], ri = -refIm[k]; // conj(ref)
            sumRe += br * rr - bi * ri;
            sumIm += br * ri + bi * rr;
        }
        return Math.hypot(sumRe, sumIm);
    }

    private static double mod(double a, double m) {
        double r = a % m;
        return r < 0 ? r + m : r;
    }
}
