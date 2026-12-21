package com.wsjtz.jt65;

import com.wsjtz.fft.Fft;

/**
 * Port of {@code lib/decode65a.f90} + {@code lib/decode65b.f90} + {@code
 * lib/extract.f90}'s per-candidate decode, restricted to Mode A
 * (@code mode65=1}, which collapses {@code decode65a}'s symbol-smoothing
 * loop to a single iteration), no AP, and no subtraction-prep (the
 * {@code correct[]} re-encode/re-interleave/re-graycode block in {@code
 * extract.f90}, whose only consumer, {@code subtract65}, is out of
 * scope).
 */
final class Jt65CandidateDecoder {
    private static final int NTRIALS = 100; // nvec for ndepth=1, this phase's scope
    private static final int NAGGRESSIVE = 10;

    private final Downsample65 downsample = new Downsample65();
    private final Rs63_12 rs = new Rs63_12();

    static final class Decoded {
        final boolean success;
        final String message;
        final double freq;
        final double drift;
        final double dt;
        final double sync2;

        Decoded(boolean success, String message, double freq, double drift, double dt, double sync2) {
            this.success = success;
            this.message = message;
            this.freq = freq;
            this.drift = drift;
            this.dt = dt;
            this.sync2 = sync2;
        }

        static Decoded failure() {
            return new Decoded(false, null, 0, 0, 0, 0);
        }
    }

    Decoded decode(double[] dd, double[] ref, double dfref, boolean newData, CandidateSearch65.Candidate candidate) {
        double f0 = candidate.freq;
        double nflip = candidate.flip;

        Downsample65.FilbigResult filbig = downsample.filbig(dd, ref, dfref, newData, f0);
        int n5 = filbig.re.length;

        double[][] c5x = Downsample65.fil6521(filbig.re, filbig.im);
        int n6 = c5x[0].length;
        double fsample = 1378.125 / 4.0;

        Afc65.FitResult fit = Afc65.afc65b(c5x[0], c5x[1], n6, fsample, nflip, candidate.dt);
        double dtbest = fit.dtbest + 0.003628;
        double sync2 = 3.7e-4 * fit.ccfbest / filbig.sq0;

        // Plausibility filter on the AFC fit (lib/jt65_decode.f90's
        // decode loop, the non-bVHF branch): reject candidates whose
        // frequency/drift/DT fit strayed implausibly far, independent of
        // whether the RS decode below would otherwise succeed.
        if (Math.abs(fit.a[1]) > 10.0) {
            return Decoded.failure();
        }
        int ibad = 0;
        if (Math.abs(fit.a[1]) > 5.0) {
            ibad = 1;
        }
        if (Math.abs(fit.a[2]) > 2.0) {
            ibad++;
        }
        if (Math.abs(dtbest - 1.0) > 2.5) {
            ibad++;
        }
        if (ibad >= 2) {
            return Decoded.failure();
        }

        double[] cxRe = filbig.re.clone();
        double[] cxIm = filbig.im.clone();
        Afc65.twkfreq65(cxRe, cxIm, fit.a);

        double[][] s1 = computeSymbolSpectra(cxRe, cxIm, dtbest, n5);

        // s2 extraction, mode65=1: jj=i for i=1..66 (no remapping needed).
        double[][] s2 = new double[67][127];
        for (int i = 1; i <= 66; i++) {
            for (int k = 1; k <= Jt65Params.NSYM; k++) {
                s2[i][k] = s1[i + 255][k];
            }
        }

        int[] mdat = (nflip < 0) ? Jt65Params.MDAT2 : Jt65Params.MDAT;
        double[][] s3 = new double[65][64];
        for (int j = 1; j <= Jt65Params.ND; j++) {
            int k = mdat[j];
            for (int i = 1; i <= 64; i++) {
                s3[i][j] = s2[i + 2][k];
            }
        }

        Extracted extracted = extract(s3);
        if (!extracted.success) {
            return Decoded.failure();
        }

        double freq = f0 + fit.a[1];
        double drift = 2.0 * fit.a[2];
        return new Decoded(true, extracted.message, freq, drift, dtbest, sync2);
    }

    /** Port of decode65a's per-symbol 512-point inverse FFT, building
     * {@code s1(-255:256,126)}'s power spectrum. */
    private static double[][] computeSymbolSpectra(double[] cxRe, double[] cxIm, double dtbest, int n5) {
        int nfft = 512;
        double[][] s1 = new double[512][Jt65Params.NSYM + 1]; // index [jj+255][k]
        int j = (int) (dtbest * 1378.125);
        for (int k = 1; k <= Jt65Params.NSYM; k++) {
            double[] c5aRe = new double[nfft];
            double[] c5aIm = new double[nfft];
            for (int i = 1; i <= nfft; i++) {
                j++;
                if (j >= 1 && j <= n5) {
                    c5aRe[i - 1] = cxRe[j - 1];
                    c5aIm[i - 1] = cxIm[j - 1];
                }
            }
            Fft.inverse(c5aRe, c5aIm);
            for (int i = 1; i <= 512; i++) {
                int jj = (i > 256) ? i - 512 : i;
                double re = c5aRe[i - 1];
                double im = c5aIm[i - 1];
                s1[jj + 255][k] = re * re + im * im;
            }
        }
        return s1;
    }

    private static final class Extracted {
        final boolean success;
        final String message;

        Extracted(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }

    /** Port of {@code extract.f90}, minus AP setup/passes and the
     * subtraction-prep re-encode block. */
    private Extracted extract(double[][] s3In) {
        double[][] s3 = s3In;
        double[] flat = flatten(s3);
        double base = com.wsjtz.ft8.decode.SpectrumBaseline.percentile(flat, 50);
        s3 = scale(s3, 1.0 / base);
        // s3a is a snapshot, independent of s3's later birdie-correction
        // mutations below (Fortran's "s3a=s3" copies values, not a
        // reference -- an aliasing bug here would feed getpp a spectrum
        // that's been partly overwritten with a flat baseline value).
        double[][] s3a = deepCopy(s3);

        SymbolDemod65.Result demod;
        int nfail = 0;
        while (true) {
            demod = SymbolDemod65.demod64a(s3, 0);
            SymbolDemod65.HistResult hist = SymbolDemod65.chkhist(demod.mrsym);
            if (hist.nmax < 20) {
                break;
            }
            nfail++;
            double[] flat2 = flatten(s3);
            double base2 = com.wsjtz.ft8.decode.SpectrumBaseline.percentile(flat2, 50);
            for (int j = 1; j <= Jt65Params.ND; j++) {
                s3[hist.ipk][j] = base2;
            }
            if (nfail > 30) {
                return new Extracted(false, null);
            }
        }

        int[] mrsym = demod.mrsym.clone();
        int[] mrprob = demod.mrprob.clone();
        int[] mr2sym = demod.mr2sym.clone();
        int[] mr2prob = demod.mr2prob.clone();

        int[] mrsym0 = toZeroIndexed(mrsym);
        Interleave65.graycode65(mrsym0, -1);
        Interleave65.interleave63(mrsym0, -1);
        int[] mrprob0 = toZeroIndexed(mrprob);
        Interleave65.interleave63(mrprob0, -1);

        int[] mr2sym0 = toZeroIndexed(mr2sym);
        Interleave65.graycode65(mr2sym0, -1);
        Interleave65.interleave63(mr2sym0, -1);
        int[] mr2prob0 = toZeroIndexed(mr2prob);
        Interleave65.interleave63(mr2prob0, -1);

        FtrsdDecoder.Result ftrsd = FtrsdDecoder.decode(rs, oneIndexed(mrsym0), oneIndexed(mrprob0),
                oneIndexed(mr2sym0), oneIndexed(mr2prob0), NTRIALS, s3a);

        int nd0 = 81;
        double r0 = 0.87;
        if (NAGGRESSIVE == 10) {
            nd0 = 83;
            r0 = 0.90;
        }
        double rtt = 0.001 * ftrsd.rtt1000;
        boolean nftSet = ftrsd.success && ftrsd.ntotalMin <= nd0 && rtt <= r0;
        if (!nftSet) {
            return new Extracted(false, null);
        }

        int[] dat4 = new int[12];
        for (int i = 1; i <= 12; i++) {
            dat4[i - 1] = ftrsd.correct[13 - i - 1];
        }
        Jt65Message.Unpacked unpacked = Jt65Message.unpack(dat4);
        if (!unpacked.success) {
            return new Extracted(false, null);
        }
        return new Extracted(true, unpacked.message);
    }

    private static double[] flatten(double[][] s3) {
        double[] flat = new double[64 * Jt65Params.ND];
        int idx = 0;
        for (int i = 1; i <= 64; i++) {
            for (int j = 1; j <= Jt65Params.ND; j++) {
                flat[idx++] = s3[i][j];
            }
        }
        return flat;
    }

    private static double[][] scale(double[][] s3, double factor) {
        double[][] out = new double[65][Jt65Params.ND + 1];
        for (int i = 1; i <= 64; i++) {
            for (int j = 1; j <= Jt65Params.ND; j++) {
                out[i][j] = s3[i][j] * factor;
            }
        }
        return out;
    }

    private static double[][] deepCopy(double[][] a) {
        double[][] out = new double[a.length][];
        for (int i = 0; i < a.length; i++) {
            out[i] = a[i].clone();
        }
        return out;
    }

    private static int[] toZeroIndexed(int[] oneIndexed) {
        int[] out = new int[63];
        System.arraycopy(oneIndexed, 1, out, 0, 63);
        return out;
    }

    private static int[] oneIndexed(int[] zeroIndexed) {
        int[] out = new int[64];
        System.arraycopy(zeroIndexed, 0, out, 1, 63);
        return out;
    }
}
