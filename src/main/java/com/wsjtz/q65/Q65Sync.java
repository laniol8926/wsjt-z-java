package com.wsjtz.q65;

/**
 * Finds the best (time, frequency) sync candidate by correlating the
 * symbol power spectrum against the 22 known sync-tone positions, ported
 * from {@code q65_ccf_22} in {@code q65.f90}. Specialized to {@code
 * max_drift=0} (this project's scope excludes the drift search, see the
 * phase 8 plan), which collapses the original's {@code idrift} loop to a
 * single iteration and removes any drift-dependent bin shifting.
 */
final class Q65Sync {
    private Q65Sync() {}

    static final int[] ISYNC = {
        1, 9, 12, 13, 15, 22, 23, 26, 27, 33, 35, 38, 46, 50, 55, 60, 62, 66, 69, 74, 76, 85
    };

    static final class Candidate {
        final int ipk; // frequency bin offset from the target bin (i0)
        final int jpk; // time lag (in units of dtstep)
        final double f0;
        final double xdt;
        final float[] ccf2; // the "orange sync curve", for q65_sync_curve-style SNR

        Candidate(int ipk, int jpk, double f0, double xdt, float[] ccf2) {
            this.ipk = ipk;
            this.jpk = jpk;
            this.f0 = f0;
            this.xdt = xdt;
            this.ccf2 = ccf2;
        }
    }

    /**
     * @param s1 the symbol power spectrum, s1[bin][timestep] (0-indexed; see {@link Q65SymbolSpectrum})
     * @param iz number of frequency bins
     * @param jz number of time steps
     * @param nfqso target frequency (Hz)
     * @param ntol search tolerance around nfqso (Hz)
     * @param nfa lower frequency search bound (Hz)
     * @param nfb upper frequency search bound (Hz)
     * @param df frequency bin spacing (Hz) = baud
     * @param dtstep time-lag step size (seconds)
     * @param j0 nominal start-signal time index
     * @param lag1 lowest lag (in dtstep units) to search
     * @param lag2 highest lag (in dtstep units) to search
     */
    static Candidate findBest(
            float[][] s1,
            int iz,
            int jz,
            double nfqso,
            double ntol,
            double nfa,
            double nfb,
            double df,
            double dtstep,
            int j0,
            int lag1,
            int lag2) {
        int ia = (int) (Math.max(nfa, 100) / df);
        int ib = (int) (Math.min(nfb, 4900) / df);
        if (ia >= ib) {
            ia = ib - (int) (ntol / df);
        }

        float[] s1avg = new float[iz + 1]; // 1-indexed, like the original
        for (int i = ia; i <= ib; i++) {
            float sum = 0;
            for (int j = 1; j <= jz; j++) {
                sum += s1[i - 1][j - 1];
            }
            s1avg[i] = sum;
        }

        float[] ccf2 = new float[iz + 1];
        float[] xdt2 = new float[iz + 1];
        float ccfBest = 0;
        int ibest = 0;
        int lagbest = 0;

        for (int i = ia; i <= ib; i++) {
            float ccfmax = 0;
            int lagpk = 0;
            for (int lag = lag1; lag <= lag2; lag++) {
                float ccft = 0;
                for (int kk = 0; kk < ISYNC.length; kk++) {
                    int k = ISYNC[kk];
                    int ii = i;
                    if (ii < 1 || ii > iz) {
                        continue;
                    }
                    int n = Q65SymbolSpectrum.NSTEP * (k - 1) + 1;
                    int j = n + lag + j0;
                    if (j >= 1 && j <= jz) {
                        ccft += s1[ii - 1][j - 1];
                    }
                }
                ccft -= (22.0f / jz) * s1avg[i];
                if (ccft > ccfmax) {
                    ccfmax = ccft;
                    lagpk = lag;
                }
            }
            ccf2[i] = ccfmax;
            xdt2[i] = lagpk * (float) dtstep;

            if (ccfmax > ccfBest && Math.abs(i * df - nfqso) <= ntol) {
                ccfBest = ccfmax;
                ibest = i;
                lagbest = lagpk;
            }
        }

        int i0 = (int) Math.round(nfqso / df);
        int ipk = ibest - i0;
        int jpk = lagbest;
        double f0 = nfqso + ipk * df;
        double xdt = jpk * dtstep;

        return new Candidate(ipk, jpk, f0, xdt, ccf2);
    }
}
