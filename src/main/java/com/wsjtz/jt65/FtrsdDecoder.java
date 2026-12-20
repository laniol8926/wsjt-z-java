package com.wsjtz.jt65;

/**
 * Port of {@code lib/ftrsd/ftrsdap.c} (the "Franke-Taylor" stochastic
 * soft-decision RS decoder) + {@code getpp} (in {@code lib/extract.f90}).
 * Tries a plain hard-decision Berlekamp-Massey decode first; on failure,
 * runs up to {@code ntrials} random reliability-weighted erasure patterns
 * through the RS decoder (a stochastic Chase-style search), scoring each
 * successful candidate codeword by {@code getpp} (average spectral power
 * at the candidate's re-encoded channel-symbol positions in the
 * normalized symbol-spectrum array) and keeping the best.
 *
 * <p>The PRNG is a 32-bit linear-congruential generator seeded to 1 at
 * the start of every call (the original's {@code static nseed} is reset
 * every invocation, so it carries no state across calls despite the
 * {@code static} storage class) -- ported with Java {@code int}
 * arithmetic, which wraps at 32 bits identically to C's {@code unsigned
 * int} for multiply/add; only the division/modulo step needs an explicit
 * unsigned reinterpretation, since that operation's result does depend on
 * signedness.
 */
final class FtrsdDecoder {
    private static final int[][] PERR = {
        {4, 9, 11, 13, 14, 14, 15, 15},
        {2, 20, 20, 30, 40, 50, 50, 50},
        {7, 24, 27, 40, 50, 50, 50, 50},
        {13, 25, 35, 46, 52, 70, 50, 50},
        {17, 30, 42, 54, 55, 64, 71, 70},
        {25, 39, 48, 57, 64, 66, 77, 77},
        {32, 45, 54, 63, 66, 75, 78, 83},
        {51, 58, 57, 66, 72, 77, 82, 86}
    };

    private FtrsdDecoder() {}

    static final class Result {
        final int[] correct; // 63 symbols, valid iff a decode succeeded
        final boolean success;
        final int ncandidates;
        final int nhardMin;
        final int nsoftMin;
        final int neraBest;
        final int ntotalMin;
        final double rtt1000; // param[4]: 1000*pp2/pp1 (0 for the hard-decision path)
        final double qual; // 0.001 * param[7] (pp2, scaled), matching extract.f90
        final int ntry;

        Result(int[] correct, boolean success, int ncandidates, int nhardMin, int nsoftMin, int neraBest,
                int ntotalMin, double rtt1000, double qual, int ntry) {
            this.correct = correct;
            this.success = success;
            this.ncandidates = ncandidates;
            this.nhardMin = nhardMin;
            this.nsoftMin = nsoftMin;
            this.neraBest = neraBest;
            this.ntotalMin = ntotalMin;
            this.rtt1000 = rtt1000;
            this.qual = qual;
            this.ntry = ntry;
        }
    }

    static Result decode(Rs63_12 rs, int[] mrsym, int[] mrprob, int[] mr2sym, int[] mr2prob, int ntrials,
            double[][] s3a) {
        int nn = 63;
        int[] rxdat = new int[nn];
        int[] rxprob = new int[nn];
        int[] rxdat2 = new int[nn];
        int[] rxprob2 = new int[nn];
        for (int i = 0; i < nn; i++) {
            rxdat[i] = mrsym[62 - i + 1]; // mrsym is 1-indexed-style [1..63]
            rxprob[i] = mrprob[62 - i + 1];
            rxdat2[i] = mr2sym[62 - i + 1];
            rxprob2[i] = mr2prob[62 - i + 1];
        }
        // AP symbol substitution (apsymbols-driven) is out of scope: ap[] is
        // always "all unset" here, so that step is a no-op and is omitted.

        int[] indexes = new int[nn];
        int[] probs = new int[nn];
        for (int i = 0; i < nn; i++) {
            indexes[i] = i;
            probs[i] = rxprob[i];
        }
        for (int pass = 1; pass <= nn - 1; pass++) {
            for (int k = 0; k < nn - pass; k++) {
                if (probs[k] < probs[k + 1]) {
                    int tmp = probs[k];
                    probs[k] = probs[k + 1];
                    probs[k + 1] = tmp;
                    tmp = indexes[k];
                    indexes[k] = indexes[k + 1];
                    indexes[k + 1] = tmp;
                }
            }
        }

        Rs63_12.Result hard = rs.decode(rxdat, new int[0], 0);
        if (hard.nErr >= 0) {
            int nhard = 0;
            for (int i = 0; i < nn; i++) {
                if (hard.data[i] != rxdat[i]) {
                    nhard++;
                }
            }
            return new Result(hard.data, true, 0, nhard, 0, 0, 0, 0, 1000.0, 0);
        }

        int nseed = 1;
        int nsum = 0;
        double[] thresh0 = new double[nn];
        for (int i = 0; i < nn; i++) {
            nsum += rxprob[i];
            int j = indexes[62 - i];
            if (rxprob2[j] >= 0) {
                double ratio = rxprob2[j] / (rxprob[j] + 0.01);
                int ii = (int) (7.999 * ratio);
                int jj = (62 - i) / 8;
                thresh0[i] = 1.3 * PERR[ii][jj];
            } else {
                thresh0[i] = 0.0;
            }
        }
        if (nsum <= 0) {
            return new Result(null, false, 0, 0, -1, 0, 0, 0, 0, 0);
        }

        double pp1 = 0.0;
        double pp2 = 0.0;
        int ncandidates = 0;
        int nhardMin = 32768;
        int nsoftMin = 32768;
        int ntotalMin = 32768;
        int neraBest = 0;
        int[] bestCorrect = null;
        int ntry = 0;

        for (int k = 1; k <= ntrials; k++) {
            int[] workdat = rxdat.clone();
            int[] erasPos = new int[51];
            int numera = 0;
            for (int i = 0; i < nn; i++) {
                int j = indexes[62 - i];
                double thresh = thresh0[i];

                nseed = nseed * 1103515245 + 12345;
                long useed = nseed & 0xFFFFFFFFL;
                long ir = (useed / 65536) % 32768;
                ir = (100 * ir) / 32768;

                if (ir < thresh && numera < 51) {
                    erasPos[numera] = j;
                    numera++;
                }
            }

            int[] erasPosTrimmed = new int[numera];
            System.arraycopy(erasPos, 0, erasPosTrimmed, 0, numera);
            Rs63_12.Result trial = rs.decode(workdat, erasPosTrimmed, numera);
            if (trial.nErr >= 0) {
                ncandidates++;
                int nhard = 0;
                int nsoft = 0;
                for (int i = 0; i < nn; i++) {
                    if (trial.data[i] != rxdat[i]) {
                        nhard++;
                        if (trial.data[i] != rxdat2[i]) {
                            nsoft += rxprob[i];
                        }
                    }
                }
                nsoft = 63 * nsoft / nsum;
                int ntotal = nsoft + nhard;

                double pp = getpp(trial.data, s3a);
                if (pp > pp1) {
                    pp2 = pp1;
                    pp1 = pp;
                    nsoftMin = nsoft;
                    nhardMin = nhard;
                    ntotalMin = ntotal;
                    bestCorrect = trial.data.clone();
                    neraBest = numera;
                    ntry = k;
                } else if (pp > pp2) {
                    pp2 = pp;
                }
                if (nhardMin <= 41 && ntotalMin <= 71) {
                    break;
                }
            }
            if (k == ntrials) {
                ntry = k;
            }
        }

        if (ncandidates == 0) {
            return new Result(null, false, 0, nhardMin, -1, neraBest, ntotalMin, 0, 0, ntry);
        }
        double rtt1000 = 1000.0 * pp2 / pp1;
        double qual = 1000.0 * pp2;
        return new Result(bestCorrect, true, ncandidates, nhardMin, nsoftMin, neraBest, ntotalMin, rtt1000, qual,
                ntry);
    }

    /** Port of {@code getpp} (in {@code lib/extract.f90}): re-encodes a
     * candidate codeword's channel-symbol ordering and averages the
     * normalized symbol spectrum at those positions. */
    private static double getpp(int[] workdat, double[][] s3a) {
        int[] a = new int[63];
        for (int i = 0; i < 63; i++) {
            a[i] = workdat[62 - i];
        }
        Interleave65.interleave63(a, 1);
        int[] graycoded = new int[63];
        Interleave65.graycode(a, 1, graycoded);

        double psum = 0;
        for (int j = 1; j <= 63; j++) {
            int i = graycoded[j - 1] + 1;
            psum += s3a[i][j];
        }
        return psum / 63.0;
    }
}
