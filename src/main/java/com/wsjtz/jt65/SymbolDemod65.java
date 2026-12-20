package com.wsjtz.jt65;

/**
 * Port of {@code lib/demod64a.f90} + {@code lib/chkhist.f90}: per-symbol
 * demodulation of the 64-point spectra (one per JT65 data symbol) into
 * the most-likely and second-most-likely tone value and reliability, plus
 * a birdie/QRM check (too many symbols sharing the same most-likely tone).
 */
final class SymbolDemod65 {
    private SymbolDemod65() {}

    static final class Result {
        final int[] mrsym = new int[64]; // 1-indexed-style, [1..63]
        final int[] mrprob = new int[64];
        final int[] mr2sym = new int[64];
        final int[] mr2prob = new int[64];
    }

    /** @param s3 64 x 63, 1-indexed-style (s3[tone 1..64][symbol 1..63]) */
    static Result demod64a(double[][] s3, int nadd) {
        double scale = 255.999;

        Result r = new Result();
        for (int j = 1; j <= 63; j++) {
            double s1 = -1e30;
            double psum = 0;
            int i1 = 1;
            for (int i = 1; i <= 64; i++) {
                psum += s3[i][j];
                if (s3[i][j] > s1) {
                    s1 = s3[i][j];
                    i1 = i;
                }
            }
            if (psum == 0.0) {
                psum = 1.0e-6;
            }

            double s2 = -1e30;
            int i2 = 1;
            for (int i = 1; i <= 64; i++) {
                if (i != i1 && s3[i][j] > s2) {
                    s2 = s3[i][j];
                    i2 = i;
                }
            }
            double p1 = s1 / psum;
            double p2 = s2 / psum;
            r.mrsym[j] = i1 - 1;
            r.mr2sym[j] = i2 - 1;
            r.mrprob[j] = (int) (scale * p1);
            r.mr2prob[j] = (int) (scale * p2);
        }
        return r;
    }

    static final class HistResult {
        final int nmax;
        final int ipk; // 1-indexed tone value (1..64) of the histogram peak

        HistResult(int nmax, int ipk) {
            this.nmax = nmax;
            this.ipk = ipk;
        }
    }

    static HistResult chkhist(int[] mrsym) {
        int[] hist = new int[64];
        for (int j = 1; j <= 63; j++) {
            hist[mrsym[j]]++;
        }
        int nmax = 0;
        int ipk = 0;
        for (int i = 0; i <= 63; i++) {
            if (hist[i] > nmax) {
                nmax = hist[i];
                ipk = i + 1;
            }
        }
        return new HistResult(nmax, ipk);
    }
}
