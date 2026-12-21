package com.wsjtz.q65;

/**
 * Converts received per-bin energies into per-symbol GF(64) intrinsic
 * probabilities under Q65's "fast fading" channel model, ported from
 * {@code q65_intrinsics_fastfading} in {@code q65.c}. Always uses the
 * Lorentzian fading model ({@link FadeLorentzTable}) and submode-scaled
 * tone spacing, matching the only configuration the real decode path
 * (<code>nFadingModel=1</code>, set unconditionally in {@code
 * q65.f90}/{@code q65_decode.f90}) ever actually uses.
 *
 * <p>Input layout: for each of the {@link QraCode#N_EXT} (=63) codeword
 * symbols, {@code nBinsPerSymbol = M*(2+nBinsPerTone)} energies, where
 * {@code nBinsPerTone = 1&lt;&lt;submode}. The first M bins of each
 * symbol's block are a one-alphabet-wide margin (so the weighted sum
 * around the lowest tone has room to look below it); tone j's central
 * bin sits at offset {@code M + j*nBinsPerTone} within the block.
 */
final class FastFadingIntrinsics {
    private FastFadingIntrinsics() {}

    private static final double TS_QRA64 = 0.576;
    private static final double EB_NO_DB_METRIC = 2.8;

    /**
     * The per-decode context {@code q65_esnodb_fastfading} needs
     * afterward (mirrors the fields {@code q65_intrinsics_fastfading}
     * stores into {@code q65_codec_ds} in the original C).
     */
    static final class Context {
        final int nBinsPerTone;
        final int nBinsPerSymbol;
        final int nWeights; // hlen
        final double noiseVar;
        final double esNoMetric;

        Context(
                int nBinsPerTone,
                int nBinsPerSymbol,
                int nWeights,
                double noiseVar,
                double esNoMetric) {
            this.nBinsPerTone = nBinsPerTone;
            this.nBinsPerSymbol = nBinsPerSymbol;
            this.nWeights = nWeights;
            this.noiseVar = noiseVar;
            this.esNoMetric = esNoMetric;
        }
    }

    static final class Result {
        final float[] pix; // length N_EXT * M
        final Context context;

        Result(float[] pix, Context context) {
            this.pix = pix;
            this.context = context;
        }
    }

    /**
     * @param energies flat array, length N_EXT * nBinsPerSymbol
     * @param submode 0=A .. 4=E
     * @param b90Ts spread bandwidth (90% fractional energy), normalized to the symbol period
     */
    static Result compute(float[] energies, int submode, double b90Ts) {
        int nM = QraCode.M;
        int nN = QraCode.N_EXT;
        int nBinsPerTone = 1 << submode;
        int nBinsPerSymbol = nM * (2 + nBinsPerTone);
        int nBinsPerCodeword = nN * nBinsPerSymbol;

        double decoderEsNoMetric =
                QraCode.BITS_PER_SYMBOL * ((double) QraCode.K_EXT / QraCode.N_EXT)
                        * Math.pow(10, EB_NO_DB_METRIC / 10);

        double b90 = b90Ts / TS_QRA64;
        int hidx = (int) (Math.log(b90) / Math.log(1.09) - 0.499);
        if (hidx < 0) {
            hidx = 0;
        } else if (hidx > 63) {
            hidx = 63;
        }
        float[] h = FadeLorentzTable.WEIGHTS[hidx];
        int hlen = h.length;

        double fTemp = 8.0 * Math.log(b90) / Math.log(240.0);
        double esNoMetric = decoderEsNoMetric * Math.pow(10.0, fTemp / 10.0);

        double sumEnergy = 0;
        for (int k = 0; k < nBinsPerCodeword; k++) {
            sumEnergy += energies[k];
        }
        double noiseVar = (sumEnergy / nBinsPerCodeword) / (1.0 + esNoMetric / nBinsPerSymbol);

        double[] weight = new double[hlen];
        for (int k = 0; k < hlen; k++) {
            double t = h[k] * esNoMetric;
            weight[k] = t / (1.0 + t) / noiseVar;
        }

        float[] pix = new float[nN * nM];
        int hhsz = hlen - 1;
        int hlast = 2 * hhsz;

        for (int n = 0; n < nN; n++) {
            int symBase = n * nBinsPerSymbol;
            int curSymCenter = symBase + nM; // central bin of tone 0
            double maxLogP = 0.0;
            double[] logp = new double[nM];

            for (int tone = 0; tone < nM; tone++) {
                int curBin = curSymCenter + tone * nBinsPerTone - hlen + 1;
                double t = 0;
                for (int j = 0; j < hhsz; j++) {
                    t += weight[j] * (energies[curBin + j] + energies[curBin + hlast - j]);
                }
                t += weight[hhsz] * energies[curBin + hhsz];
                if (t > maxLogP) {
                    maxLogP = t;
                }
                logp[tone] = t;
            }

            double sum = 0;
            for (int tone = 0; tone < nM; tone++) {
                double x = logp[tone] - maxLogP;
                if (x < -85.0) {
                    x = -85.0;
                } else if (x > 85.0) {
                    x = 85.0;
                }
                double e = Math.exp(x);
                logp[tone] = e;
                sum += e;
            }
            double invSum = 1.0 / sum;
            for (int tone = 0; tone < nM; tone++) {
                pix[n * nM + tone] = (float) (logp[tone] * invSum);
            }
        }

        Context context = new Context(nBinsPerTone, nBinsPerSymbol, hlen, noiseVar, esNoMetric);
        return new Result(pix, context);
    }
}
