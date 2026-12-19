package com.wsjtz.ft8.decode;

import com.wsjtz.fft.Fft;

/**
 * Port of WSJT-Z's {@code lib/ft8/sync8.f90}: the FT8 candidate search.
 * Computes symbol-rate spectra across the whole 15s buffer, correlates
 * against the Costas 7x7 sync pattern at every candidate frequency/time-lag
 * pair, and returns a ranked candidate list (frequency, time offset, sync
 * strength).
 */
public final class SyncCandidateSearch {
    private static final int NSPS = 1920;
    private static final int NFFT1 = 2 * NSPS; // 3840
    private static final int NH1 = NFFT1 / 2; // 1920
    private static final int NSTEP = NSPS / 4; // 480
    private static final int NMAX = 15 * 12000;
    private static final int NHSYM = NMAX / NSTEP - 3; // 372
    private static final int JZ = 62;
    private static final int MAXPRECAND = 1000;
    private static final int[] ICOS7 = {3, 1, 4, 0, 6, 5, 2};

    private SyncCandidateSearch() {}

    public static final class Candidate {
        public final double freqHz;
        public final double dtSeconds;
        public final double sync;

        Candidate(double freqHz, double dtSeconds, double sync) {
            this.freqHz = freqHz;
            this.dtSeconds = dtSeconds;
            this.sync = sync;
        }
    }

    public static final class Result {
        public final Candidate[] candidates;
        public final double[] sbase; // 1-indexed-style, length NH1+1

        Result(Candidate[] candidates, double[] sbase) {
            this.candidates = candidates;
            this.sbase = sbase;
        }
    }

    /**
     * @param dd      the full 15s real sample buffer, length {@code NMAX}
     * @param nfa     low edge of the search band, Hz
     * @param nfb     high edge of the search band, Hz
     * @param syncMin minimum normalized sync strength to keep a candidate
     * @param nfqso   the "of interest" frequency -- candidates within 10 Hz
     *                of it are placed first in the returned list
     * @param maxCand maximum number of candidates to return
     */
    public static Result search(double[] dd, double nfa, double nfb, double syncMin,
            double nfqso, int maxCand) {
        double tstep = NSTEP / 12000.0;
        double df = 12000.0 / NFFT1;
        double fac = 1.0 / 300.0;

        double[][] s = new double[NHSYM + 1][NH1 + 1];
        double[] savg = new double[NH1 + 1];
        for (int j = 1; j <= NHSYM; j++) {
            int ia0 = (j - 1) * NSTEP + 1;
            double[] x = new double[NFFT1];
            for (int i = 0; i < NSPS; i++) {
                x[i] = fac * dd[ia0 - 1 + i];
            }
            double[][] spec = Fft.realForward(x);
            for (int i = 1; i <= NH1; i++) {
                double re = spec[0][i];
                double im = spec[1][i];
                s[j][i] = re * re + im * im;
                savg[i] += s[j][i];
            }
        }

        double[] sbase = SpectrumBaseline.compute(dd, nfa, nfb);

        int ia = Math.max(1, (int) Math.round(nfa / df));
        int ib = (int) Math.round(nfb / df);
        int nssy = NSPS / NSTEP; // 4
        int nfos = NFFT1 / NSPS; // 2
        int jstrt = (int) (0.5 / tstep); // truncation toward zero, matching Fortran

        double[][] sync2d = new double[ib + nfos * 6 + 1][2 * JZ + 1]; // sync2d[i][j+JZ]

        for (int i = ia; i <= ib; i++) {
            for (int j = -JZ; j <= JZ; j++) {
                double ta = 0;
                double tb = 0;
                double tc = 0;
                double t0a = 0;
                double t0b = 0;
                double t0c = 0;
                for (int n = 0; n <= 6; n++) {
                    int m = j + jstrt + nssy * n;
                    if (m >= 1 && m <= NHSYM) {
                        ta += s[m][i + nfos * ICOS7[n]];
                        t0a += sumStrided(s[m], i, nfos, 6);
                    }
                    int mb = m + nssy * 36;
                    tb += s[mb][i + nfos * ICOS7[n]];
                    t0b += sumStrided(s[mb], i, nfos, 6);
                    int mc = m + nssy * 72;
                    if (mc <= NHSYM) {
                        tc += s[mc][i + nfos * ICOS7[n]];
                        t0c += sumStrided(s[mc], i, nfos, 6);
                    }
                }
                double t = ta + tb + tc;
                double t0 = t0a + t0b + t0c;
                t0 = (t0 - t) / 6.0;
                double syncAbc = t / t0;
                t = tb + tc;
                t0 = t0b + t0c;
                t0 = (t0 - t) / 6.0;
                double syncBc = t / t0;
                sync2d[i][j + JZ] = Math.max(syncAbc, syncBc);
            }
        }

        double[] red = new double[ib + 1];
        double[] red2 = new double[ib + 1];
        int[] jpeak = new int[ib + 1];
        int[] jpeak2 = new int[ib + 1];
        int mlag = 10;
        int mlag2 = JZ;
        for (int i = ia; i <= ib; i++) {
            jpeak[i] = argmax(sync2d[i], JZ, mlag);
            red[i] = sync2d[i][jpeak[i] + JZ];
            jpeak2[i] = argmax(sync2d[i], JZ, mlag2);
            red2[i] = sync2d[i][jpeak2[i] + JZ];
        }

        int iz = ib - ia + 1;
        Integer[] indx = sortIndices(red, ia, ib);
        int npctile = (int) Math.round(0.40 * iz);
        if (npctile < 1) {
            return new Result(new Candidate[0], sbase);
        }
        int ibase = indx[npctile - 1];
        if (ibase < 1) {
            ibase = 1;
        }
        if (ibase > NH1) {
            ibase = NH1;
        }
        double base = red[ibase];
        for (int i = ia; i <= ib; i++) {
            red[i] /= base;
        }

        Integer[] indx2 = sortIndices(red2, ia, ib);
        int ibase2 = indx2[npctile - 1];
        if (ibase2 < 1) {
            ibase2 = 1;
        }
        if (ibase2 > NH1) {
            ibase2 = NH1;
        }
        double base2 = red2[ibase2];
        for (int i = ia; i <= ib; i++) {
            red2[i] /= base2;
        }

        double[][] candidate0 = new double[MAXPRECAND][3];
        int k = 0;
        for (int rank = 0; rank < Math.min(MAXPRECAND, iz); rank++) {
            int n = indx[iz - 1 - rank]; // descending order of red
            if (k >= MAXPRECAND) {
                break;
            }
            if (red[n] >= syncMin && !Double.isNaN(red[n])) {
                candidate0[k][0] = n * df;
                candidate0[k][1] = (jpeak[n] - 0.5) * tstep;
                candidate0[k][2] = red[n];
                k++;
            }
            if (Math.abs(jpeak2[n] - jpeak[n]) == 0) {
                continue;
            }
            if (k >= MAXPRECAND) {
                break;
            }
            if (red2[n] >= syncMin && !Double.isNaN(red2[n])) {
                candidate0[k][0] = n * df;
                candidate0[k][1] = (jpeak2[n] - 0.5) * tstep;
                candidate0[k][2] = red2[n];
                k++;
            }
        }
        int ncand = k;

        for (int i = 0; i < ncand; i++) {
            for (int j = 0; j < i; j++) {
                double fdiff = Math.abs(Math.abs(candidate0[i][0]) - Math.abs(candidate0[j][0]));
                double tdiff = Math.abs(candidate0[i][1] - candidate0[j][1]);
                if (fdiff < 4.0 && tdiff < 0.04) {
                    if (candidate0[i][2] >= candidate0[j][2]) {
                        candidate0[j][2] = 0;
                    } else {
                        candidate0[i][2] = 0;
                    }
                }
            }
        }

        double[] sortKeys = new double[ncand];
        for (int i = 0; i < ncand; i++) {
            sortKeys[i] = candidate0[i][2];
        }
        Integer[] rankIdx = sortIndices0(sortKeys);

        java.util.List<Candidate> result = new java.util.ArrayList<>();
        boolean[] consumed = new boolean[ncand];
        for (int i = 0; i < ncand; i++) {
            if (Math.abs(candidate0[i][0] - nfqso) <= 10.0 && candidate0[i][2] >= syncMin) {
                result.add(new Candidate(candidate0[i][0], candidate0[i][1], candidate0[i][2]));
                consumed[i] = true;
            }
        }
        for (int rank = ncand - 1; rank >= 0; rank--) {
            int j = rankIdx[rank];
            if (consumed[j]) {
                continue;
            }
            if (candidate0[j][2] >= syncMin) {
                result.add(new Candidate(Math.abs(candidate0[j][0]), candidate0[j][1], candidate0[j][2]));
                if (result.size() >= maxCand) {
                    break;
                }
            }
        }

        return new Result(result.toArray(new Candidate[0]), sbase);
    }

    private static double sumStrided(double[] row, int start, int stride, int count) {
        double sum = 0;
        for (int k = 0; k <= count; k++) {
            sum += row[start + k * stride];
        }
        return sum;
    }

    /** First-occurrence argmax over sync2d[i][-range..range], returning the
     * original (unshifted) lag index, matching Fortran's maxloc semantics
     * on ties (first occurrence wins). */
    private static int argmax(double[] syncRow, int jz, int range) {
        int best = -range;
        double bestVal = syncRow[-range + jz];
        for (int j = -range + 1; j <= range; j++) {
            double v = syncRow[j + jz];
            if (v > bestVal) {
                bestVal = v;
                best = j;
            }
        }
        return best;
    }

    /** Port of indexx: returns 0-indexed positions i..n (matching the
     * original's [ia,ib] 1-indexed subrange) that would sort arr[ia..ib]
     * ascending. Ties are not replicated bit-for-bit (uses a stable Java
     * sort instead of the original's quicksort) -- the sync-power values
     * being ranked are real measurements, not expected to tie exactly. */
    private static Integer[] sortIndices(double[] arr, int ia, int ib) {
        Integer[] idx = new Integer[ib - ia + 1];
        for (int i = 0; i < idx.length; i++) {
            idx[i] = ia + i;
        }
        java.util.Arrays.sort(idx, (a, b) -> Double.compare(arr[a], arr[b]));
        return idx;
    }

    private static Integer[] sortIndices0(double[] arr) {
        Integer[] idx = new Integer[arr.length];
        for (int i = 0; i < idx.length; i++) {
            idx[i] = i;
        }
        java.util.Arrays.sort(idx, (a, b) -> Double.compare(arr[a], arr[b]));
        return idx;
    }
}
