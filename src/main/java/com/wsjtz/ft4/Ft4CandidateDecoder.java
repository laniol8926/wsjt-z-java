package com.wsjtz.ft4;

import com.wsjtz.ft8.decode.FineSync;
import com.wsjtz.ft8.ldpc.Ldpc174_91Decoder;
import com.wsjtz.ft8.message.CallsignHashTable;
import com.wsjtz.ft8.message.Packjt77;
import java.util.Arrays;

/**
 * Port of WSJT-Z's {@code lib/ft4_decode.f90} {@code decode} subroutine's
 * per-candidate body, restricted to its non-AP passes (the three base
 * passes; the whole a-priori decoding block reachable only at {@code
 * ipass > 3} is out of scope, same reasoning as phase 3's {@code
 * CandidateDecoder}, independent of {@code ndepth}/subtraction/OSD).
 *
 * <p>Phase 13 moved this from phase 4's original {@code ndepth=1} scope
 * (BP-only, no subtraction) to the real decoder's full {@code ndepth=3}
 * configuration: each pass's LDPC decode now runs {@link
 * Ldpc174_91Decoder}'s hybrid bp+OSD call ({@code maxOsd} 2 or 3 depending
 * on how close the candidate is to {@code nfqso}, {@code norder=2} --
 * exactly {@code ft8b.f90}'s own values, reused via phase 12's generic
 * hybrid decoder unmodified), and a successful decode now subtracts the
 * signal from {@code dd} via {@link SubtractFt4} (so a later candidate-
 * search pass in {@link Ft4BatchDecoder}'s multi-pass loop doesn't keep
 * re-finding it) -- matching the real decoder's own unconditional {@code
 * ndepth=3} behavior, not a reduced subset of it.
 *
 * <p>FT4 scrambles its 77-bit message with a fixed XOR whitening sequence
 * ({@code rvec}) before LDPC encoding (undone here after a successful
 * decode, before unpacking) -- the one thing with no FT8 equivalent at
 * all. Everything else reuses phase 1's LDPC decoder and phase 2's message
 * unpacking directly.
 */
public final class Ft4CandidateDecoder {
    private static final int NSS = Ft4Params.NSPS / Ft4Params.NDOWN; // 32
    private static final int NN = Ft4Params.NN; // 103
    private static final int NDMAX = Ft4Params.NMAX / Ft4Params.NDOWN; // 4032
    private static final int NAPWID = 80;

    static final int[] RVEC = {
        0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 1, 1, 1, 1, 0, 1, 0, 0, 0, 1, 0, 0, 1, 1, 0, 1, 1, 0,
        1, 0, 0, 1, 0, 1, 1, 0, 0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 0, 0, 1, 1, 1, 1, 0, 0, 1, 0, 1,
        0, 1, 0, 1, 0, 1, 1, 0, 1, 1, 1, 1, 1, 0, 0, 0, 1, 0, 1
    };

    private final Downsample4 downsample = new Downsample4();
    private final Sync4 sync4 = new Sync4();
    private final double[][] ctwk2Re = new double[33][];
    private final double[][] ctwk2Im = new double[33][];

    public Ft4CandidateDecoder() {
        double fs = 12000.0 / Ft4Params.NDOWN;
        for (int idf = -16; idf <= 16; idf++) {
            double[] a = {idf, 0, 0, 0, 0};
            double[] ctwkRe = new double[2 * NSS];
            double[] ctwkIm = new double[2 * NSS];
            Arrays.fill(ctwkRe, 1.0);
            double[][] tweaked = FineSync.twkfreq1(ctwkRe, ctwkIm, fs / 2.0, a);
            ctwk2Re[idf + 16] = tweaked[0];
            ctwk2Im[idf + 16] = tweaked[1];
        }
    }

    public static final class Result {
        public final boolean success;
        public final String message;
        public final int nSnr;
        public final double xdt;
        public final double freqHz;

        Result(boolean success, String message, int nSnr, double xdt, double freqHz) {
            this.success = success;
            this.message = message;
            this.nSnr = nSnr;
            this.xdt = xdt;
            this.freqHz = freqHz;
        }

        static Result failure() {
            return new Result(false, null, 0, 0, 0);
        }
    }

    /**
     * @param dd         the full FT4 sample buffer
     * @param f0         candidate frequency, Hz
     * @param snrIn      the candidate's raw peak value from {@link
     *                   CandidateSearch4} (SNR is {@code snrIn - 1.0})
     * @param nfqso      dial/target frequency, Hz -- used (with a hardcoded
     *                   {@code napwid=80}, same literal the original's own
     *                   still-out-of-scope AP block would assign) to pick
     *                   {@code maxOsd} 2 vs 3
     * @param hashTable  shared callsign hash table across candidates
     * @param newData    true to (re)compute {@link Downsample4}'s cached
     *                   full-buffer FFT (first candidate against a buffer)
     */
    public Result decodeCandidate(double[] dd, double f0, double snrIn, double nfqso,
            CallsignHashTable hashTable, boolean newData) {
        double snr = snrIn - 1.0;

        double[][] cd2 = downsample.downsample(dd, newData, f0);
        normalizeInPlace(cd2, (double) Ft4Params.NMAX / Ft4Params.NDOWN);

        double smax1 = 0;
        double smax = -99;
        int ibest = -1;
        int idfbest = 0;

        for (int iseg = 1; iseg <= 3; iseg++) {
            for (int isync = 1; isync <= 2; isync++) {
                int idfmin;
                int idfmax;
                int idfstp;
                int ibmin;
                int ibmax;
                int ibstp;
                if (isync == 1) {
                    idfmin = -12;
                    idfmax = 12;
                    idfstp = 3;
                    ibmin = -344;
                    ibmax = 1012;
                    if (iseg == 1) {
                        ibmin = 108;
                        ibmax = 560;
                    } else if (iseg == 2) {
                        smax1 = smax;
                        ibmin = 560;
                        ibmax = 1012;
                    } else {
                        ibmin = -344;
                        ibmax = 108;
                    }
                    ibstp = 4;
                } else {
                    idfmin = idfbest - 4;
                    idfmax = idfbest + 4;
                    idfstp = 1;
                    ibmin = ibest - 5;
                    ibmax = ibest + 5;
                    ibstp = 1;
                }
                ibest = -1;
                idfbest = 0;
                smax = -99;
                for (int idf = idfmin; idf <= idfmax; idf += idfstp) {
                    double[] ctwkRe = ctwk2Re[idf + 16];
                    double[] ctwkIm = ctwk2Im[idf + 16];
                    for (int istart = ibmin; istart <= ibmax; istart += ibstp) {
                        double sync = sync4.syncPower(cd2[0], cd2[1], istart, ctwkRe, ctwkIm, true);
                        if (sync > smax) {
                            smax = sync;
                            ibest = istart;
                            idfbest = idf;
                        }
                    }
                }
            }
            if (iseg == 1) {
                smax1 = smax;
            }
            if (smax < 1.2) {
                continue;
            }
            if (iseg > 1 && smax < smax1) {
                continue;
            }

            double f1 = f0 + idfbest;
            if (f1 <= 10.0 || f1 >= 4990.0) {
                continue;
            }

            double[][] cb = downsample.downsample(dd, false, f1);
            normalizeInPlace(cb, (double) NSS * NN);

            double[] cdRe = new double[NN * NSS];
            double[] cdIm = new double[NN * NSS];
            if (ibest >= 0) {
                int it = Math.min(NDMAX - 1, ibest + NN * NSS - 1);
                int np = it - ibest + 1;
                System.arraycopy(cb[0], ibest, cdRe, 0, np);
                System.arraycopy(cb[1], ibest, cdIm, 0, np);
            } else {
                int count = NN * NSS + 2 * ibest;
                System.arraycopy(cb[0], 0, cdRe, -ibest, count);
                System.arraycopy(cb[1], 0, cdIm, -ibest, count);
            }

            Ft4BitMetrics.Result bm = Ft4BitMetrics.compute(cdRe, cdIm);
            if (bm.badSync) {
                continue;
            }

            int[] hbits = new int[2 * NN + 1];
            for (int i = 1; i <= 2 * NN; i++) {
                hbits[i] = bm.bitmetrics[1][i] >= 0 ? 1 : 0;
            }
            int ns1 = countMatch(hbits, 1, new int[] {0, 0, 0, 1, 1, 0, 1, 1});
            int ns2 = countMatch(hbits, 67, new int[] {0, 1, 0, 0, 1, 1, 1, 0});
            int ns3 = countMatch(hbits, 133, new int[] {1, 1, 1, 0, 0, 1, 0, 0});
            int ns4 = countMatch(hbits, 199, new int[] {1, 0, 1, 1, 0, 0, 0, 1});
            int nsyncQual = ns1 + ns2 + ns3 + ns4;
            if (nsyncQual < 20) {
                continue;
            }

            double scalefac = 2.83;
            double[] llra = extractLlr(bm.bitmetrics[1], scalefac);
            double[] llrb = extractLlr(bm.bitmetrics[2], scalefac);
            double[] llrc = extractLlr(bm.bitmetrics[3], scalefac);

            int[] apmask = new int[174];
            Packjt77 codec = new Packjt77(hashTable);
            boolean anyLdpcSuccess = false;
            int maxOsd = Math.abs(nfqso - f1) <= NAPWID ? 3 : 2;
            for (double[] llrFull : new double[][] {llra, llrb, llrc}) {
                double[] llr = Arrays.copyOfRange(llrFull, 1, 175); // drop the unused index-0 slot
                Ldpc174_91Decoder.Result decoded = Ldpc174_91Decoder.decode(llr, apmask, maxOsd, 2);
                if (!decoded.success) {
                    continue;
                }
                anyLdpcSuccess = true;
                int[] message77 = Arrays.copyOf(decoded.message91, 77);
                for (int i = 0; i < 77; i++) {
                    message77[i] = (message77[i] + RVEC[i]) % 2;
                }
                Packjt77.UnpackResult unpacked = codec.unpack(message77);
                if (!unpacked.success) {
                    break;
                }

                int[] tones = Ft4Message.tonesFromMessage77(message77);
                SubtractFt4.subtract(dd, tones, f1, ibest / 666.67);

                double xsnr = (snr > 0.0) ? 10 * Math.log10(snr) - 14.8 : -21.0;
                int nsnr = (int) Math.round(Math.max(-21.0, xsnr));
                double xdt = ibest / 666.67 - 0.5;
                return new Result(true, unpacked.message, nsnr, xdt, f1);
            }
            if (anyLdpcSuccess) {
                break; // matches the original's "if(nharderror.ge.0) exit" after the ipass loop
            }
        }

        return Result.failure();
    }

    private static int countMatch(int[] hbits, int start, int[] expected) {
        int count = 0;
        for (int i = 0; i < expected.length; i++) {
            if (hbits[start + i] == expected[i]) {
                count++;
            }
        }
        return count;
    }

    private static double[] extractLlr(double[] bitmetrics, double scalefac) {
        double[] llr = new double[175]; // 1-indexed-style, 174 bits
        copyRange(bitmetrics, 9, 66, llr, 1);
        copyRange(bitmetrics, 75, 132, llr, 59);
        copyRange(bitmetrics, 141, 198, llr, 117);
        for (int i = 1; i <= 174; i++) {
            llr[i] *= scalefac;
        }
        return llr;
    }

    private static void copyRange(double[] src, int srcFrom, int srcTo, double[] dst, int dstFrom) {
        int n = srcTo - srcFrom + 1;
        System.arraycopy(src, srcFrom, dst, dstFrom, n);
    }

    private static void normalizeInPlace(double[][] c, double divisor) {
        double sum2 = 0;
        for (int i = 0; i < c[0].length; i++) {
            sum2 += c[0][i] * c[0][i] + c[1][i] * c[1][i];
        }
        sum2 /= divisor;
        if (sum2 > 0.0) {
            double scale = 1.0 / Math.sqrt(sum2);
            for (int i = 0; i < c[0].length; i++) {
                c[0][i] *= scale;
                c[1][i] *= scale;
            }
        }
    }
}
