package com.wsjtz.fst4w;

import com.wsjtz.fst4.Fst4BitMetrics;
import com.wsjtz.fst4.Fst4Downsample;
import com.wsjtz.fst4.Fst4Params;

/**
 * Decodes one FST4W candidate, ported from the {@code iwspr.eq.1}
 * branch of the per-candidate body of {@code fst4_decode.f90}'s {@code
 * decode}. Structurally identical to {@code
 * com.wsjtz.fst4.Fst4CandidateDecoder} -- same downsample, bit-metric
 * extraction, and 4-coherence-tier escalation (all {@code
 * iwspr}-independent, reused directly) -- just a different LDPC code
 * ({@link Ldpc240_74Decoder}) and message format ({@link
 * Fst4wMessage}, no {@code rvec}). Keeps the same all-zero-codeword
 * guard the original applies here too ({@code count(cw.eq.1).eq.0}).
 */
final class Fst4wCandidateDecoder {
    private Fst4wCandidateDecoder() {}

    static final class Result {
        final boolean success;
        final String message;
        final double freqHz;
        final double dtSeconds;
        final double snrDb;

        private Result(boolean success, String message, double freqHz, double dtSeconds, double snrDb) {
            this.success = success;
            this.message = message;
            this.freqHz = freqHz;
            this.dtSeconds = dtSeconds;
            this.snrDb = snrDb;
        }

        static Result failure() {
            return new Result(false, null, 0, 0, 0);
        }
    }

    static Result decode(double[] bigFftRe, double[] bigFftIm, double fcSynced, int isBest, double baseline) {
        double[][] c2 =
                Fst4Downsample.downsample(
                        bigFftRe, bigFftIm, Fst4Params.NFFT1, Fst4Params.NDOWN, fcSynced, Fst4Params.SIGBW);

        int nss = Fst4Params.NSS;
        int frameLen = Fst4Params.NN * nss;
        if (isBest < 0 || isBest + frameLen > c2[0].length) {
            return Result.failure();
        }
        double[] cdRe = new double[frameLen];
        double[] cdIm = new double[frameLen];
        System.arraycopy(c2[0], isBest, cdRe, 0, frameLen);
        System.arraycopy(c2[1], isBest, cdIm, 0, frameLen);

        Fst4BitMetrics.Result bm = Fst4BitMetrics.compute(cdRe, cdIm, nss);
        if (bm.badSync) {
            return Result.failure();
        }

        double[][] llrs = extractDataLlrs(bm.bitMetrics);
        int[] apmask = new int[240];

        for (int itry = 0; itry < 4; itry++) {
            double[] llr = llrs[itry];
            Ldpc240_74Decoder.Result decoded = Ldpc240_74Decoder.decode(llr, apmask, 2, 3);
            if (!decoded.success) {
                continue;
            }
            boolean allZero = true;
            for (int b : decoded.codeword) {
                if (b != 0) {
                    allZero = false;
                    break;
                }
            }
            if (allZero) {
                continue;
            }

            Fst4wMessage.UnpackResult unpack = Fst4wMessage.unpack(decoded.message74);
            if (!unpack.success) {
                continue;
            }

            int[] itone = Fst4wMessage.tonesFromMessage74(decoded.message74);
            double xsig = 0;
            for (int i = 0; i < Fst4Params.NN; i++) {
                xsig += bm.s4[itone[i]][i];
            }

            double snrCalfac = 800.0; // ntrperiod=15
            double arg = snrCalfac * xsig / baseline - 1.0;
            double xsnr;
            if (arg > 0.0) {
                xsnr = 10 * Math.log10(arg)
                        + 10 * Math.log10(1.46 / 2500.0)
                        + 10 * Math.log10(8200.0 / Fst4Params.NSPS);
            } else {
                xsnr = -99.9;
            }

            double fsig = fcSynced - 1.5 * Fst4Params.BAUD;
            double xdt = (isBest - Fst4Params.FS2 / 2.0) / Fst4Params.FS2; // ntrperiod=15 special case

            return new Result(true, unpack.message, fsig, xdt, Math.round(xsnr));
        }

        return Result.failure();
    }

    /** Ported from the {@code llrs(:,il)=bitmetrics(...,il)} extraction in {@code fst4_decode.f90}:
     * pulls the 240 data-bit LLRs (skipping the 5 sync-word blocks) out of each coherence tier. */
    private static double[][] extractDataLlrs(double[][] bitmetrics) {
        double[][] llrs = new double[4][240];
        int[][] ranges = {{16, 60, 0}, {92, 60, 60}, {168, 60, 120}, {244, 60, 180}};
        for (int tier = 0; tier < 4; tier++) {
            for (int[] range : ranges) {
                int srcStart = range[0];
                int len = range[1];
                int dstStart = range[2];
                for (int i = 0; i < len; i++) {
                    llrs[tier][dstStart + i] = bitmetrics[srcStart + i][tier];
                }
            }
        }
        return llrs;
    }
}
