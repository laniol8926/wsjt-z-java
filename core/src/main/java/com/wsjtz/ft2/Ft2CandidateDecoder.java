package com.wsjtz.ft2;

import com.wsjtz.ft8.message.Packjt77;
import com.wsjtz.msk144.Ldpc128_90Decoder;

/**
 * Decodes one FT2 candidate, ported from {@code ft2_decode.f90}'s main
 * body: correlate the downsampled signal against ideal CPFSK phase
 * trajectories for a "0"/"1" bit to find the best (frequency, DT), then
 * demodulate with an escalating coherent-sequence soft-bit metric
 * (single-bit noncoherent first, then coherent 3/5/7/9-bit sequences),
 * decoding with {@link Ldpc128_90Decoder} after each escalation step
 * until one succeeds or sync quality drops too low.
 */
final class Ft2CandidateDecoder {
    private Ft2CandidateDecoder() {}

    private static final int[] S16 = {0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0};
    private static final double H = 0.8; // modulation index
    private static final int MAX_ITERATIONS = 40;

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

    static Result decode(short[] iwave, double f0, Packjt77 packjt77) {
        double[][] c2 = Ft2Downsample.downsample(iwave, f0);
        double fs = 12000.0 / Ft2Params.NDOWN;
        double dt = 1.0 / fs;
        double tt = Ft2Params.NSPS * dt;
        double baud = 1.0 / tt;
        double twopi = 2 * Math.PI;

        double dphi = twopi / 2 * baud * H * dt * 16;
        double[] c1Re = new double[10];
        double[] c1Im = new double[10];
        double[] c0Re = new double[10];
        double[] c0Im = new double[10];
        double phi1 = 0;
        double phi0 = 0;
        for (int i = 0; i < 10; i++) {
            c1Re[i] = Math.cos(phi1);
            c1Im[i] = Math.sin(phi1);
            c0Re[i] = Math.cos(phi0);
            c0Im[i] = Math.sin(phi0);
            phi1 = mod(phi1 + dphi, twopi);
            phi0 = mod(phi0 - dphi, twopi);
        }
        double the = twopi * H / 2.0;
        double cc1Re = Math.cos(the);
        double cc1Im = -Math.sin(the);
        double cc0Re = Math.cos(the);
        double cc0Im = Math.sin(the);

        int nmax16 = Ft2Params.NMAX / Ft2Params.NDOWN;

        int ibest = -1;
        double sybest = -99;
        int dfbest = -1;
        double[] cbRe = new double[nmax16];
        double[] cbIm = new double[nmax16];
        for (int df = -30; df <= 30; df++) {
            mixConstantFreq(c2[0], c2[1], fs, -df, cbRe, cbIm);
            for (int is = 0; is <= 374; is++) {
                double csyncRe = 0, csyncIm = 0;
                double ctermRe = 1, ctermIm = 0;
                for (int ib = 1; ib <= 16; ib++) {
                    int i1 = (ib - 1) * 10 + is;
                    double sumRe = 0, sumIm = 0;
                    double[] refRe = S16[ib - 1] == 1 ? c1Re : c0Re;
                    double[] refIm = S16[ib - 1] == 1 ? c1Im : c0Im;
                    for (int k = 0; k < 10; k++) {
                        // cb * conj(ref)
                        double br = cbRe[i1 + k], bi = cbIm[i1 + k];
                        double rr = refRe[k], ri = -refIm[k];
                        sumRe += br * rr - bi * ri;
                        sumIm += br * ri + bi * rr;
                    }
                    // csync1 += sum * cterm
                    double addRe = sumRe * ctermRe - sumIm * ctermIm;
                    double addIm = sumRe * ctermIm + sumIm * ctermRe;
                    csyncRe += addRe;
                    csyncIm += addIm;
                    double tr, ti;
                    if (S16[ib - 1] == 1) {
                        tr = ctermRe * cc1Re - ctermIm * cc1Im;
                        ti = ctermRe * cc1Im + ctermIm * cc1Re;
                    } else {
                        tr = ctermRe * cc0Re - ctermIm * cc0Im;
                        ti = ctermRe * cc0Im + ctermIm * cc0Re;
                    }
                    ctermRe = tr;
                    ctermIm = ti;
                }
                double mag = Math.hypot(csyncRe, csyncIm);
                if (mag > sybest) {
                    ibest = is;
                    sybest = mag;
                    dfbest = df;
                }
            }
        }

        mixConstantFreq(c2[0], c2[1], fs, -dfbest, cbRe, cbIm);
        int ib0 = ibest;
        int cdLen = 144 * 10;
        double[] cdRe = new double[cdLen];
        double[] cdIm = new double[cdLen];
        double s2 = 0;
        for (int i = 0; i < cdLen; i++) {
            cdRe[i] = cbRe[ib0 + i];
            cdIm[i] = cbIm[ib0 + i];
            s2 += cdRe[i] * cdRe[i] + cdIm[i] * cdIm[i];
        }
        s2 /= (10 * 144);
        double norm = 1.0 / Math.sqrt(s2);
        for (int i = 0; i < cdLen; i++) {
            cdRe[i] *= norm;
            cdIm[i] *= norm;
        }

        // nseq=1: noncoherent single-symbol correlation.
        double[] ccor1Re = new double[144];
        double[] ccor1Im = new double[144];
        double[] ccor0Re = new double[144];
        double[] ccor0Im = new double[144];
        double[] sbits = new double[144];
        for (int ibit = 1; ibit <= 144; ibit++) {
            int ib = (ibit - 1) * 10;
            double sum1Re = 0, sum1Im = 0, sum0Re = 0, sum0Im = 0;
            for (int k = 0; k < 10; k++) {
                double br = cdRe[ib + k], bi = cdIm[ib + k];
                sum1Re += br * c1Re[k] - bi * (-c1Im[k]);
                sum1Im += br * (-c1Im[k]) + bi * c1Re[k];
                sum0Re += br * c0Re[k] - bi * (-c0Im[k]);
                sum0Im += br * (-c0Im[k]) + bi * c0Re[k];
            }
            ccor1Re[ibit - 1] = sum1Re;
            ccor1Im[ibit - 1] = sum1Im;
            ccor0Re[ibit - 1] = sum0Re;
            ccor0Im[ibit - 1] = sum0Im;
            sbits[ibit - 1] = Math.hypot(sum1Re, sum1Im) - Math.hypot(sum0Re, sum0Im);
        }

        Ldpc128_90Decoder.Result decoded = null;
        for (int nseq = 1; nseq <= 5; nseq++) {
            if (nseq >= 2) {
                // sbits carries forward from the previous (shorter) sequence
                // length; only the actively-computed center range (ibit =
                // nbit/2+1 .. 144-nbit/2) is overwritten, same as the
                // original's sbits3 persisting across nseq iterations --
                // the edge positions keep their shorter-sequence values.
                coherentSequenceBits(
                        nseq, ccor0Re, ccor0Im, ccor1Re, ccor1Im, cc0Re, cc0Im, cc1Re, cc1Im, sbits);
            }
            int syncQual = 0;
            for (int k = 0; k < 16; k++) {
                int hbit = sbits[k] > 0 ? 1 : 0;
                if (hbit == S16[k]) {
                    syncQual++;
                }
            }
            if (syncQual < 10) {
                break;
            }

            double[] rxdata = new double[128];
            System.arraycopy(sbits, 16, rxdata, 0, 128);
            double rxav = 0;
            for (double v : rxdata) {
                rxav += v;
            }
            rxav /= 128.0;
            double rx2av = 0;
            for (double v : rxdata) {
                rx2av += v * v;
            }
            rx2av /= 128.0;
            double rxsig = Math.sqrt(rx2av - rxav * rxav);

            double sigma = 0.80;
            double[] llr = new double[128];
            for (int i = 0; i < 128; i++) {
                llr[i] = 2 * (rxdata[i] / rxsig) / (sigma * sigma);
            }
            int[] apmask = new int[128];

            Ldpc128_90Decoder.Result result = Ldpc128_90Decoder.decodeWithOsd(llr, apmask, MAX_ITERATIONS);
            if (result.success) {
                decoded = result;
                break;
            }
        }

        if (decoded == null) {
            return Result.failure();
        }

        int[] bits = decoded.message77;
        Packjt77.UnpackResult unpack = packjt77.unpack(bits);
        if (!unpack.success) {
            return Result.failure();
        }

        double xsnr = db(sybest * sybest) - 115.0;
        double freq = f0 + dfbest;
        double dtSeconds = ibest / 750.0;
        return new Result(true, unpack.message, freq, dtSeconds, Math.round(xsnr));
    }

    /** Escalating coherent-sequence soft-bit metric, ported from the {@code nseq>=2} branch
     * of {@code ft2_decode.f90} plus {@code getbitmetric}. */
    private static void coherentSequenceBits(
            int nseq,
            double[] ccor0Re,
            double[] ccor0Im,
            double[] ccor1Re,
            double[] ccor1Im,
            double cc0Re,
            double cc0Im,
            double cc1Re,
            double cc1Im,
            double[] sbits) {
        int nbit = 2 * nseq - 1;
        int numseq = 1 << nbit;
        double[] psbest = new double[numseq];

        for (int ibit = nbit / 2 + 1; ibit <= 144 - nbit / 2; ibit++) {
            double[] ps = new double[numseq];
            double pmax = 0;
            boolean updated = false;
            for (int iseq = 0; iseq < numseq; iseq++) {
                double sumRe = 0, sumIm = 0;
                double ctermRe = 1, ctermIm = 0;
                int k = 1;
                for (int i = nbit - 1; i >= 0; i--) {
                    int ibb = (iseq >> i) & 1;
                    int pos = ibit - (nbit / 2 + 1) + k - 1;
                    double corRe = ibb == 1 ? ccor1Re[pos] : ccor0Re[pos];
                    double corIm = ibb == 1 ? ccor1Im[pos] : ccor0Im[pos];
                    double addRe = corRe * ctermRe - corIm * ctermIm;
                    double addIm = corRe * ctermIm + corIm * ctermRe;
                    sumRe += addRe;
                    sumIm += addIm;
                    double tr, ti;
                    if (ibb == 0) {
                        tr = ctermRe * cc0Re - ctermIm * cc0Im;
                        ti = ctermRe * cc0Im + ctermIm * cc0Re;
                    } else {
                        tr = ctermRe * cc1Re - ctermIm * cc1Im;
                        ti = ctermRe * cc1Im + ctermIm * cc1Re;
                    }
                    ctermRe = tr;
                    ctermIm = ti;
                    k++;
                }
                double mag = Math.hypot(sumRe, sumIm);
                ps[iseq] = mag;
                if (mag > pmax) {
                    pmax = mag;
                    updated = true;
                }
            }
            if (updated) {
                System.arraycopy(ps, 0, psbest, 0, numseq);
            }
            sbits[ibit - 1] = getBitMetric(1 << (nbit / 2), psbest, numseq);
        }
    }

    /** Ported from {@code getbitmetric}: max-log soft bit from an enumerated-sequence table. */
    private static double getBitMetric(int ib, double[] ps, int ns) {
        double xm1 = 0;
        double xm0 = 0;
        for (int i = 0; i < ns; i++) {
            boolean bitSet = ((i / ib) & 1) == 1;
            if (bitSet && ps[i] > xm1) {
                xm1 = ps[i];
            }
            if (!bitSet && ps[i] > xm0) {
                xm0 = ps[i];
            }
        }
        return xm1 - xm0;
    }

    /** Mixes a constant frequency offset (Hz) into a complex signal, ported from the
     * constant-coefficient case of {@code twkfreq1.f90} (only {@code a(1)} is ever nonzero here). */
    private static void mixConstantFreq(
            double[] inRe, double[] inIm, double fs, double freqHz, double[] outRe, double[] outIm) {
        double dphi = freqHz * (2 * Math.PI / fs);
        double wRe = 1, wIm = 0;
        double wstepRe = Math.cos(dphi);
        double wstepIm = Math.sin(dphi);
        for (int i = 0; i < inRe.length; i++) {
            double tr = wRe * wstepRe - wIm * wstepIm;
            double ti = wRe * wstepIm + wIm * wstepRe;
            wRe = tr;
            wIm = ti;
            outRe[i] = wRe * inRe[i] - wIm * inIm[i];
            outIm[i] = wRe * inIm[i] + wIm * inRe[i];
        }
    }

    private static double mod(double a, double m) {
        double r = a % m;
        return r < 0 ? r + m : r;
    }

    private static double db(double x) {
        return x > 1.259e-10 ? 10.0 * Math.log10(x) : -99.0;
    }
}
