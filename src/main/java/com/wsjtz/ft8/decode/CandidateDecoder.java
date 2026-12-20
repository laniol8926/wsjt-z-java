package com.wsjtz.ft8.decode;

import com.wsjtz.fft.Fft;
import com.wsjtz.ft8.ldpc.Ldpc174_91Decoder;
import com.wsjtz.ft8.ldpc.Ldpc174_91Encoder;
import com.wsjtz.ft8.message.CallsignHashTable;
import com.wsjtz.ft8.message.Packjt77;

/**
 * Port of WSJT-Z's {@code lib/ft8/ft8b.f90}: per-candidate demodulation
 * (32-point FFT per symbol), Costas sync-quality check, Gray-coded
 * multi-symbol soft-bit metric extraction, normalization to LLRs, and LDPC
 * decode + message unpacking -- restricted to its non-AP, no-subtraction
 * passes (the original's {@code ipass} 1-5: nsym=1, nsym=2, nsym=3,
 * bit-by-bit normalized, best-of-1-3). Each pass's decode runs {@link
 * Ldpc174_91Decoder}'s hybrid bp+OSD call ({@code maxosd=2, norder=2} --
 * the real decoder's unconditional default whenever {@code ndepth != 1}),
 * matching {@code ft8b.f90}'s own call exactly (phase 1 was restricted to
 * the bp-only {@code ndepth=1} path; OSD was added in a later phase). AP
 * decoding (the original's {@code ipass > 5} block) and signal subtraction
 * between passes are out of scope -- not reachable with no AP and no
 * subtraction.
 */
public final class CandidateDecoder {
    private static final int NSPS = 1920;
    private static final int NN = 79; // NS(21) + ND(58)
    private static final int NDOWN = 60;
    private static final int NP2 = 2812;
    private static final int[] ICOS7 = {3, 1, 4, 0, 6, 5, 2};
    private static final int[] GRAYMAP = {0, 1, 3, 2, 5, 6, 4, 7};

    private final Downsample downsample = new Downsample();
    private final FineSync fineSync = new FineSync();
    private final boolean[][] one = buildOneTable();

    public static final class Result {
        public final boolean success;
        public final String message;
        public final int nHardErrors;
        public final double dmin;
        public final double snr;
        public final double refinedFreqHz;
        public final double refinedDtSeconds;

        Result(boolean success, String message, int nHardErrors, double dmin, double snr,
                double refinedFreqHz, double refinedDtSeconds) {
            this.success = success;
            this.message = message;
            this.nHardErrors = nHardErrors;
            this.dmin = dmin;
            this.snr = snr;
            this.refinedFreqHz = refinedFreqHz;
            this.refinedDtSeconds = refinedDtSeconds;
        }

        static Result failure(double freqHz, double dtSeconds) {
            return new Result(false, null, -1, 0, 0, freqHz, dtSeconds);
        }
    }

    /**
     * @param dd0          the full 15s real sample buffer
     * @param freqHz       candidate frequency, Hz (refined internally)
     * @param dtSeconds    candidate time offset, seconds (refined internally)
     * @param xbase        the per-candidate noise baseline (10^(0.1*(sbase[bin]-40)))
     * @param imetric      1 or 2 (controls whether bit metrics are squared; pass
     *                     1 the first time a 15s buffer is decoded, matching the
     *                     original's own first-pass convention)
     * @param hashTable    shared callsign hash table (same instance across all
     *                     candidates from one decode session, matching the
     *                     original's module-level table)
     * @param newData      true if {@code dd0} differs from the last call (or
     *                     this is the first call) -- forces the expensive
     *                     full-buffer FFT inside {@link Downsample} to be
     *                     recomputed. Pass false when decoding another
     *                     candidate against the *same* buffer, matching the
     *                     original's own {@code newdat} optimization: that
     *                     FFT depends only on the buffer, not the candidate
     *                     frequency, so it's wasted work to redo it for
     *                     every candidate in a batch.
     */
    public Result decode(double[] dd0, double freqHz, double dtSeconds, double xbase, int imetric,
            CallsignHashTable hashTable, boolean newData) {
        double fs2 = 12000.0 / NDOWN;
        double dt2 = 1.0 / fs2;
        double twopi = 8.0 * Math.atan(1.0);

        double f1 = freqHz;
        double xdt = dtSeconds;

        double[][] cd0 = downsample.downsample(dd0, newData, f1);

        int i0 = (int) Math.round((xdt + 0.5) * fs2);
        double smax = 0.0;
        int ibest = 0;
        for (int idt = i0 - 10; idt <= i0 + 10; idt++) {
            double sync = fineSync.syncPower(cd0[0], cd0[1], idt, null, null, false);
            if (sync > smax) {
                smax = sync;
                ibest = idt;
            }
        }

        smax = 0.0;
        double delfbest = 0.0;
        for (int ifr = -5; ifr <= 5; ifr++) {
            double delf = ifr * 0.5;
            double dphi = twopi * delf * dt2;
            double phi = 0.0;
            double[] ctwkRe = new double[32];
            double[] ctwkIm = new double[32];
            for (int i = 0; i < 32; i++) {
                ctwkRe[i] = Math.cos(phi);
                ctwkIm[i] = Math.sin(phi);
                phi = (phi + dphi) % twopi;
            }
            double sync = fineSync.syncPower(cd0[0], cd0[1], ibest, ctwkRe, ctwkIm, true);
            if (sync > smax) {
                smax = sync;
                delfbest = delf;
            }
        }
        double[] a = {-delfbest, 0, 0, 0, 0};
        double[] cd0np2Re = java.util.Arrays.copyOf(cd0[0], NP2);
        double[] cd0np2Im = java.util.Arrays.copyOf(cd0[1], NP2);
        double[][] twked = FineSync.twkfreq1(cd0np2Re, cd0np2Im, fs2, a);
        System.arraycopy(twked[0], 0, cd0[0], 0, NP2);
        System.arraycopy(twked[1], 0, cd0[1], 0, NP2);
        f1 = f1 + delfbest;

        cd0 = downsample.downsample(dd0, false, f1);

        double[] ss = new double[9];
        for (int idt = -4; idt <= 4; idt++) {
            ss[idt + 4] = fineSync.syncPower(cd0[0], cd0[1], ibest + idt, null, null, false);
        }
        smax = ss[0];
        int bestIdx = 0;
        for (int i = 1; i < 9; i++) {
            if (ss[i] > smax) {
                smax = ss[i];
                bestIdx = i;
            }
        }
        ibest = bestIdx - 4 + ibest;
        // ft8b.f90's own xdt=(ibest-1)*dt2 is relative to the start of the
        // downsampled buffer, not the 0.5s nominal TX-start convention used
        // everywhere else (the input dtSeconds, sync8's own candidate DT).
        // Real callers (ft8_decode.f90's live decode loop, and the simpler
        // ft8d.f90 standalone driver) both apply a correction immediately
        // after calling ft8b, before using/displaying this value -- confirmed
        // directly from source, not something ft8b itself does internally.
        xdt = (ibest - 1) * dt2 - 0.5;

        double[][] s8 = new double[8][NN + 1]; // s8[tone][symbol], 1-indexed symbol
        double[][] csRe = new double[8][NN + 1];
        double[][] csIm = new double[8][NN + 1];
        for (int k = 1; k <= NN; k++) {
            int i1 = ibest + (k - 1) * 32;
            double[] symRe = new double[32];
            double[] symIm = new double[32];
            if (i1 >= 0 && i1 + 31 <= NP2 - 1) {
                System.arraycopy(cd0[0], i1, symRe, 0, 32);
                System.arraycopy(cd0[1], i1, symIm, 0, 32);
            }
            Fft.forward(symRe, symIm);
            for (int tone = 0; tone < 8; tone++) {
                csRe[tone][k] = symRe[tone] / 1e3;
                csIm[tone][k] = symIm[tone] / 1e3;
                s8[tone][k] = Math.hypot(symRe[tone], symIm[tone]);
            }
        }

        int is1 = 0;
        int is2 = 0;
        int is3 = 0;
        for (int k = 1; k <= 7; k++) {
            if (ICOS7[k - 1] == argmaxTone(s8, k)) {
                is1++;
            }
            if (ICOS7[k - 1] == argmaxTone(s8, k + 36)) {
                is2++;
            }
            if (ICOS7[k - 1] == argmaxTone(s8, k + 72)) {
                is3++;
            }
        }
        int nsync = is1 + is2 + is3;
        int syncMinThreshold = 8; // matches the original's ndepth<=2 branch; this port is always BP-only (ndepth=1)
        if (nsync <= syncMinThreshold) {
            return Result.failure(f1, xdt);
        }

        double[] bmeta = new double[175];
        double[] bmetb = new double[175];
        double[] bmetc = new double[175];
        double[] bmetd = new double[175];
        double[] bmete = new double[175];

        for (int nsym = 1; nsym <= 3; nsym++) {
            int nt = 1 << (3 * nsym);
            for (int ihalf = 1; ihalf <= 2; ihalf++) {
                for (int k = 1; k <= 29; k += nsym) {
                    int ks = (ihalf == 1) ? k + 7 : k + 43;
                    double[] s2 = new double[nt];
                    for (int i = 0; i < nt; i++) {
                        int i1 = i / 64;
                        int i2 = (i & 63) / 8;
                        int i3 = i & 7;
                        if (nsym == 1) {
                            s2[i] = Math.hypot(csRe[GRAYMAP[i3]][ks], csIm[GRAYMAP[i3]][ks]);
                        } else if (nsym == 2) {
                            double re = csRe[GRAYMAP[i2]][ks] + csRe[GRAYMAP[i3]][ks + 1];
                            double im = csIm[GRAYMAP[i2]][ks] + csIm[GRAYMAP[i3]][ks + 1];
                            s2[i] = Math.hypot(re, im);
                        } else {
                            double re = csRe[GRAYMAP[i1]][ks] + csRe[GRAYMAP[i2]][ks + 1] + csRe[GRAYMAP[i3]][ks + 2];
                            double im = csIm[GRAYMAP[i1]][ks] + csIm[GRAYMAP[i2]][ks + 1] + csIm[GRAYMAP[i3]][ks + 2];
                            s2[i] = Math.hypot(re, im);
                        }
                    }
                    if (imetric == 2) {
                        for (int i = 0; i < nt; i++) {
                            s2[i] = s2[i] * s2[i];
                        }
                    }
                    int i32 = 1 + (k - 1) * 3 + (ihalf - 1) * 87;
                    int ibmax = (nsym == 1) ? 2 : (nsym == 2) ? 5 : 8;
                    for (int ib = 0; ib <= ibmax; ib++) {
                        if (i32 + ib > 174) {
                            continue;
                        }
                        int bitIndex = ibmax - ib;
                        double maxOne = Double.NEGATIVE_INFINITY;
                        double maxZero = Double.NEGATIVE_INFINITY;
                        for (int i = 0; i < nt; i++) {
                            if (one[i][bitIndex]) {
                                maxOne = Math.max(maxOne, s2[i]);
                            } else {
                                maxZero = Math.max(maxZero, s2[i]);
                            }
                        }
                        double bm = maxOne - maxZero;
                        if (nsym == 1) {
                            bmeta[i32 + ib] = bm;
                            double den = Math.max(maxOne, maxZero);
                            bmetd[i32 + ib] = (den > 0.0) ? bm / den : 0.0;
                        } else if (nsym == 2) {
                            bmetb[i32 + ib] = bm;
                        } else {
                            bmetc[i32 + ib] = bm;
                        }
                    }
                }
            }
        }
        for (int i = 1; i <= 174; i++) {
            double ta = bmeta[i];
            double tb = bmetb[i];
            double tc = bmetc[i];
            double best = ta;
            if (Math.abs(tb) > Math.abs(best)) {
                best = tb;
            }
            if (Math.abs(tc) > Math.abs(best)) {
                best = tc;
            }
            bmete[i] = best;
        }

        normalize(bmeta);
        normalize(bmetb);
        normalize(bmetc);
        normalize(bmetd);
        normalize(bmete);

        double scalefac = 2.83;
        double[][] llrPasses = new double[5][];
        llrPasses[0] = scale(bmeta, scalefac);
        llrPasses[1] = scale(bmetb, scalefac);
        llrPasses[2] = scale(bmetc, scalefac);
        llrPasses[3] = scale(bmetd, scalefac);
        llrPasses[4] = scale(bmete, scalefac);

        Packjt77 codec = new Packjt77(hashTable);
        int[] apmask = new int[174];
        for (double[] llrFull : llrPasses) {
            double[] llr = java.util.Arrays.copyOfRange(llrFull, 1, 175); // drop the unused index-0 slot

            Ldpc174_91Decoder.Result decoded = Ldpc174_91Decoder.decode(llr, apmask, 2, 2);
            if (decoded.nHardError < 0 || decoded.nHardError > 36) {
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
            int[] message77 = java.util.Arrays.copyOf(decoded.message91, 77);
            int n3 = (message77[71] << 2) | (message77[72] << 1) | message77[73];
            int i3 = (message77[74] << 2) | (message77[75] << 1) | message77[76];
            if (i3 > 5 || (i3 == 0 && n3 > 6)) {
                continue;
            }
            if (i3 == 0 && n3 == 2) {
                continue;
            }
            Packjt77.UnpackResult unpacked = codec.unpack(message77);
            if (!unpacked.success) {
                continue;
            }

            int[] itone = toneFromMessage(message77);
            double xsig = 0;
            double xnoi = 0;
            for (int i = 1; i <= NN; i++) {
                double sig = s8[itone[i - 1]][i];
                xsig += sig * sig;
                int ios = (itone[i - 1] + 4) % 7;
                double noi = s8[ios][i];
                xnoi += noi * noi;
            }
            double xsnr2 = 0.001;
            double arg2 = xsig / xbase / 3.0e6 - 1.0;
            if (arg2 > 0.1) {
                xsnr2 = arg2;
            }
            xsnr2 = 10.0 * Math.log10(xsnr2) - 27.0;
            double xsnr = xsnr2;
            if (nsync <= 10 && xsnr < -25.0) {
                return Result.failure(f1, xdt);
            }
            if (xsnr < -25.0) {
                xsnr = -25.0;
            }

            return new Result(true, unpacked.message, decoded.nHardError,
                    computeDmin(decoded.codeword, llr), xsnr, f1, xdt);
        }

        return Result.failure(f1, xdt);
    }

    private static double computeDmin(int[] cw, double[] llr) {
        double dmin = 0;
        for (int i = 0; i < 174; i++) {
            int hdec = llr[i] >= 0 ? 1 : 0;
            if (hdec != cw[i]) {
                dmin += Math.abs(llr[i]);
            }
        }
        return dmin;
    }

    private static int[] toneFromMessage(int[] message77) {
        int[] codeword = Ldpc174_91Encoder.encode(message77);
        int[] itone = new int[NN];
        for (int i = 0; i < 7; i++) {
            itone[i] = ICOS7[i];
            itone[36 + i] = ICOS7[i];
            itone[NN - 7 + i] = ICOS7[i];
        }
        int k = 7; // 0-indexed position, matches Fortran's k=7 (1-indexed) -> next write at k+1
        for (int j = 1; j <= 58; j++) {
            int i = 3 * j - 2; // 1-indexed codeword bit position
            k = k + 1;
            if (j == 30) {
                k = k + 7;
            }
            int indx = codeword[i - 1] * 4 + codeword[i] * 2 + codeword[i + 1];
            itone[k - 1] = GRAYMAP[indx];
        }
        return itone;
    }

    private static int argmaxTone(double[][] s8, int symbol) {
        int best = 0;
        double bestVal = s8[0][symbol];
        for (int tone = 1; tone < 8; tone++) {
            if (s8[tone][symbol] > bestVal) {
                bestVal = s8[tone][symbol];
                best = tone;
            }
        }
        return best;
    }

    private static void normalize(double[] bmet) {
        int n = 174;
        double sum = 0;
        double sumSq = 0;
        for (int i = 1; i <= n; i++) {
            sum += bmet[i];
            sumSq += bmet[i] * bmet[i];
        }
        double mean = sum / n;
        double meanSq = sumSq / n;
        double var = meanSq - mean * mean;
        double sigma = (var > 0.0) ? Math.sqrt(var) : Math.sqrt(meanSq);
        for (int i = 1; i <= n; i++) {
            bmet[i] /= sigma;
        }
    }

    private static double[] scale(double[] bmet, double factor) {
        double[] result = new double[bmet.length];
        for (int i = 0; i < bmet.length; i++) {
            result[i] = bmet[i] * factor;
        }
        return result;
    }

    private static boolean[][] buildOneTable() {
        boolean[][] one = new boolean[512][9];
        for (int i = 0; i < 512; i++) {
            for (int j = 0; j <= 8; j++) {
                one[i][j] = (i & (1 << j)) != 0;
            }
        }
        return one;
    }
}
