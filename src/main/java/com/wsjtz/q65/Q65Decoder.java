package com.wsjtz.q65;

/**
 * Ties together the QRA(15,65) codec pieces into one message decode,
 * ported from {@code q65_decode} in {@code q65.c}: depuncture the 2
 * CRC-12 symbols into a uniform distribution, run the non-binary BP
 * decoder, take the MAP symbol decision, verify the CRC-12, and -- on
 * success -- re-encode to estimate Es/No. No AP support (every real
 * call site in this project's scope passes an all-zero AP mask, see the
 * phase 8 plan's exclusions), so the AP-masking step in the original
 * ({@code _q65_mask}) is omitted entirely.
 */
final class Q65Decoder {
    private Q65Decoder() {}

    static final class Result {
        final boolean success;
        final int[] message; // K_EXT=13 symbols, only valid if success
        final int[] codeword; // N_EXT=63 symbols (re-encoded), only valid if success
        final int iterations;

        private Result(boolean success, int[] message, int[] codeword, int iterations) {
            this.success = success;
            this.message = message;
            this.codeword = codeword;
            this.iterations = iterations;
        }

        static Result failure() {
            return new Result(false, null, null, -1);
        }

        static Result success(int[] message, int[] codeword, int iterations) {
            return new Result(true, message, codeword, iterations);
        }
    }

    /**
     * @param pIntrinsics per-symbol probabilities for the N_EXT=63
     *     transmitted codeword symbols, length N_EXT * M (e.g. from
     *     {@link FastFadingIntrinsics})
     * @param maxIterations BP iteration cap
     */
    static Result decode(float[] pIntrinsics, int maxIterations) {
        int m = QraCode.M;

        // Depuncture: insert a uniform distribution at the 2 CRC-12 symbol
        // positions (raw indices K_EXT, K_EXT+1), matching q65_decode's
        // QRATYPE_CRCPUNCTURED2 branch.
        float[] ix = new float[QraCode.V * m];
        System.arraycopy(pIntrinsics, 0, ix, 0, QraCode.K_EXT * m);
        float uniform = 1f / m;
        for (int j = 0; j < m; j++) {
            ix[QraCode.K_EXT * m + j] = uniform;
            ix[(QraCode.K_EXT + 1) * m + j] = uniform;
        }
        System.arraycopy(
                pIntrinsics,
                QraCode.K_EXT * m,
                ix,
                (QraCode.K_EXT + 2) * m,
                (QraCode.N_EXT - QraCode.K_EXT) * m);

        QraExtrinsicDecoder.Result bp = QraExtrinsicDecoder.decode(ix, maxIterations);
        if (bp.iterations < 0) {
            return Result.failure();
        }

        int[] px = QraExtrinsicDecoder.mapDecode(bp.pex, ix); // length K=15

        int[] message = new int[QraCode.K_EXT];
        System.arraycopy(px, 0, message, 0, QraCode.K_EXT);
        int[] crc = QraEncoder.crc12(message, QraCode.K_EXT);
        if (crc[0] != px[QraCode.K_EXT] || crc[1] != px[QraCode.K_EXT + 1]) {
            return Result.failure();
        }

        int[] y65 = QraEncoder.encode(px);
        int[] codeword = new int[QraCode.N_EXT];
        System.arraycopy(y65, 0, codeword, 0, QraCode.K_EXT);
        System.arraycopy(
                y65, QraCode.K_EXT + 2, codeword, QraCode.K_EXT, QraCode.N_EXT - QraCode.K_EXT);

        return Result.success(message, codeword, bp.iterations);
    }

    /**
     * Estimates the decoded signal's Es/No (dB), ported from {@code
     * q65_esnodb_fastfading} in {@code q65.c}.
     *
     * @param energies the same raw per-bin energies passed to {@link
     *     FastFadingIntrinsics#compute}
     * @param codeword the decoded N_EXT=63 codeword (from {@link
     *     Result#codeword})
     * @param context the context returned alongside the intrinsics by
     *     {@link FastFadingIntrinsics#compute} for this same decode
     */
    static double esNodB(float[] energies, int[] codeword, FastFadingIntrinsics.Context context) {
        int nM = QraCode.M;
        int nN = QraCode.N_EXT;
        int nTotWeights = 2 * context.nWeights - 1;

        double esPlusWNo = 0;
        int curSym = nM; // central bin of tone 0, symbol 0
        for (int n = 0; n < nN; n++) {
            int curTone = curSym + codeword[n] * context.nBinsPerTone;
            int curBin = curTone - context.nWeights + 1;
            for (int j = 0; j < nTotWeights; j++) {
                esPlusWNo += energies[curBin + j];
            }
            curSym += context.nBinsPerSymbol;
        }
        esPlusWNo /= nN;

        double u = esPlusWNo / (context.noiseVar * (1 + context.esNoMetric / context.nBinsPerSymbol));
        double minU = nTotWeights + 0.316;
        if (u < minU) {
            u = minU;
        }
        u = (u - nTotWeights) / (1.0 - u / context.nBinsPerSymbol);
        return 10.0 * Math.log10(u);
    }
}
