package com.wsjtz.ft8.decode;

import com.wsjtz.fft.Fft;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of WSJT-Z's {@code lib/ft8/get_spectrum_baseline.f90} and its helpers
 * {@code lib/nuttal_window.f90}, {@code lib/pctile.f90} (using Java's own
 * sort instead of the original's shell-sort -- the result is the same
 * either way, just the selected percentile element of a sorted array), and
 * {@code lib/polyfit.f90}/{@code lib/determ.f90} (a tiny least-squares
 * polynomial fit via Cramer's rule, always called here with uniform
 * weights -- the original's weighted-fit branches are dead code for this
 * single call site and aren't ported).
 *
 * <p>Computes a smooth noise-floor estimate across the audio band, used for
 * SNR reporting (it doesn't affect decoded message text).
 */
public final class SpectrumBaseline {
    private static final int NFFT1 = 3840; // 2 * NSPS
    private static final int NH1 = NFFT1 / 2; // 1920
    private static final int NST = NFFT1 / 2;
    private static final int NF = 93; // NMAX/NST - 1
    private static final int NMAX = 15 * 12000;
    private static final double DF = 12000.0 / NFFT1;

    private SpectrumBaseline() {}

    /**
     * Port of {@code get_spectrum_baseline}: {@code dd} is the full 15s
     * real sample buffer (length {@link #NMAX}); {@code nfa}/{@code nfb}
     * are the band edges in Hz (clamped the same way the original does).
     * Returns {@code sbase}, length {@link #NH1}, 1 entry per {@link #DF}
     * Hz bin (bin {@code i} is unset/zero outside {@code [nfa,nfb]}).
     */
    public static double[] compute(double[] dd, double nfaIn, double nfbIn) {
        double nfa = nfaIn;
        double nfb = nfbIn;

        double[] window = nuttallWindow(NFFT1);
        double windowSum = 0.0;
        for (double w : window) {
            windowSum += w;
        }
        double windowScale = (1920.0 * 2 / 300.0) / windowSum; // NSPS*2/300.0, NSPS==NH1

        double[] savg = new double[NH1 + 1]; // 1-indexed-style, index 0 unused

        for (int j = 1; j <= NF; j++) {
            int ia = (j - 1) * NST + 1;
            int ib = ia + NFFT1 - 1;
            if (ib > NMAX) {
                break;
            }
            double[] x = new double[NFFT1];
            for (int i = 0; i < NFFT1; i++) {
                x[i] = dd[ia - 1 + i] * window[i] * windowScale;
            }
            double[][] spec = Fft.realForward(x);
            for (int i = 1; i <= NH1; i++) {
                double re = spec[0][i];
                double im = spec[1][i];
                savg[i] += re * re + im * im;
            }
        }

        double nwin = nfb - nfa;
        if (nfa < 100) {
            nfa = 100;
            if (nwin < 100) {
                nfb = nfa + nwin;
            }
        }
        if (nfb > 4910) {
            nfb = 4910;
            if (nwin < 100) {
                nfa = nfb - nwin;
            }
        }

        return baseline(savg, nfa, nfb);
    }

    /** Port of {@code baseline}. {@code s} is 1-indexed-style (index 0 unused, length NH1+1). */
    static double[] baseline(double[] s, double nfaRaw, double nfbRaw) {
        int ia = Math.max(1, (int) Math.round(nfaRaw / DF));
        int ib = (int) Math.round(nfbRaw / DF);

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
            double base = percentile(segment, npct);
            for (int i = ja; i <= jb; i++) {
                if (sdb[i] <= base && xs.size() < 1000) {
                    xs.add((double) (i - i0));
                    ys.add(sdb[i]);
                }
            }
        }

        double[] a = polyfit(toArray(xs), toArray(ys), nterms);

        double[] sbase = new double[s.length];
        for (int i = ia; i <= ib; i++) {
            double t = i - i0;
            sbase[i] = a[0] + t * (a[1] + t * (a[2] + t * (a[3] + t * a[4]))) + 0.65;
        }
        return sbase;
    }

    public static double[] nuttallWindow(int n) {
        double pi = Math.PI;
        double a0 = 0.3635819;
        double a1 = -0.4891775;
        double a2 = 0.1365995;
        double a3 = -0.0106411;
        double[] win = new double[n];
        for (int i = 0; i < n; i++) {
            win[i] = a0 + a1 * Math.cos(2 * pi * i / n) + a2 * Math.cos(4 * pi * i / n)
                    + a3 * Math.cos(6 * pi * i / n);
        }
        return win;
    }

    public static double percentile(double[] x, int npct) {
        double[] tmp = x.clone();
        java.util.Arrays.sort(tmp);
        int j = (int) Math.round(x.length * 0.01 * npct);
        if (j < 1) {
            j = 1;
        }
        if (j > x.length) {
            j = x.length;
        }
        return tmp[j - 1];
    }

    /** Port of {@code polyfit}, specialized to its only real call site
     * (mode=0, uniform weights). */
    public static double[] polyfit(double[] x, double[] y, int nterms) {
        int n = x.length;
        int nmax = 2 * nterms - 1;
        double[] sumx = new double[nmax];
        double[] sumy = new double[nterms];
        for (int idx = 0; idx < n; idx++) {
            double xi = x[idx];
            double yi = y[idx];
            double xterm = 1.0;
            for (int t = 0; t < nmax; t++) {
                sumx[t] += xterm;
                xterm *= xi;
            }
            double yterm = yi;
            for (int t = 0; t < nterms; t++) {
                sumy[t] += yterm;
                yterm *= xi;
            }
        }

        double[][] array = buildNormalMatrix(sumx, nterms);
        double delta = determinant(copyOf(array, nterms), nterms);
        double[] a = new double[nterms];
        if (delta != 0) {
            for (int l = 0; l < nterms; l++) {
                double[][] m = buildNormalMatrix(sumx, nterms);
                for (int j = 0; j < nterms; j++) {
                    m[j][l] = sumy[j];
                }
                a[l] = determinant(m, nterms) / delta;
            }
        }
        return a;
    }

    private static double[][] buildNormalMatrix(double[] sumx, int nterms) {
        double[][] array = new double[nterms][nterms];
        for (int j = 0; j < nterms; j++) {
            for (int k = 0; k < nterms; k++) {
                array[j][k] = sumx[j + k];
            }
        }
        return array;
    }

    private static double[][] copyOf(double[][] a, int n) {
        double[][] b = new double[n][n];
        for (int i = 0; i < n; i++) {
            b[i] = a[i].clone();
        }
        return b;
    }

    /** Port of {@code determ}: Gaussian-elimination determinant. Modifies
     * {@code array} in place, matching the original. */
    static double determinant(double[][] array, int n) {
        double det = 1.0;
        for (int k = 0; k < n; k++) {
            if (array[k][k] == 0) {
                int foundJ = -1;
                for (int j = k; j < n; j++) {
                    if (array[k][j] != 0) {
                        foundJ = j;
                        break;
                    }
                }
                if (foundJ < 0) {
                    return 0.0;
                }
                for (int i = k; i < n; i++) {
                    double s = array[i][foundJ];
                    array[i][foundJ] = array[i][k];
                    array[i][k] = s;
                }
                det = -det;
            }
            det *= array[k][k];
            if (k < n - 1) {
                for (int i = k + 1; i < n; i++) {
                    for (int j = k + 1; j < n; j++) {
                        array[i][j] -= array[i][k] * array[k][j] / array[k][k];
                    }
                }
            }
        }
        return det;
    }

    private static double[] toArray(List<Double> list) {
        double[] arr = new double[list.size()];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = list.get(i);
        }
        return arr;
    }
}
