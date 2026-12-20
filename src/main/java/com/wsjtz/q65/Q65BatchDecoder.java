package com.wsjtz.q65;

import com.wsjtz.ft8.message.Packjt77;
import java.util.ArrayList;
import java.util.List;

/**
 * Top-level Q65 batch decoder: a raw sample buffer in, decoded
 * message(s) out. Mirrors the primary (non-fallback) path of {@code
 * q65_dec0} + {@code q65_dec_q012}[ipass=0] in {@code q65.f90}: compute
 * the oversampled symbol power spectrum ({@link Q65SymbolSpectrum}),
 * baseline-normalize it ({@link Q65Baseline}), find the single best sync
 * candidate ({@link Q65Sync}), extract its 63 data-symbol energies
 * ({@link Q65S1ToS3}), and search the fast-fading bandwidth range
 * ({@link Q65Params#ibwRange}) for a successful decode ({@link
 * FastFadingIntrinsics} + {@link Q65Decoder}), unpacking the result via
 * {@link Q65Message}.
 *
 * <p>Fixed to a single (T/R period, submode) configuration per call,
 * same as every other mode's batch decoder in this project. No AP, no
 * list decoding, no multi-transmission averaging, no drift search -- see
 * the phase 8 plan's exclusions.
 */
public final class Q65BatchDecoder {
    private Q65BatchDecoder() {}

    public static final class Decode {
        public final String message;
        public final double freqHz;
        public final double dtSeconds;
        public final double snrDb;

        Decode(String message, double freqHz, double dtSeconds, double snrDb) {
            this.message = message;
            this.freqHz = freqHz;
            this.dtSeconds = dtSeconds;
            this.snrDb = snrDb;
        }
    }

    /**
     * @param samples raw audio samples at 12000 Sa/s (as from a 16-bit PCM capture)
     * @param trPeriodSeconds one of 15, 30, 60, 120, 300
     * @param submode 0..4 (A..E)
     * @param nfqso target frequency (Hz)
     * @param ntol search tolerance around nfqso (Hz)
     */
    public static List<Decode> decode(
            double[] samples, int trPeriodSeconds, int submode, double nfqso, double ntol) {
        int nsps = Q65Params.sampsPerSymbol(trPeriodSeconds);
        int modeQ65 = Q65Params.modeQ65(submode);
        double df = 12000.0 / nsps;
        int istep = nsps / Q65SymbolSpectrum.NSTEP;
        int iz = (int) (5000.0 / df);
        double txt = 85.0 * nsps / 12000.0;
        int jz =
                nsps >= 6912
                        ? (int) ((txt + 2.0) * 12000.0 / istep)
                        : (int) ((txt + 1.0) * 12000.0 / istep);
        int nsmo = (int) (0.5 * modeQ65 * modeQ65);
        if (nsmo < 1) {
            nsmo = 1;
        }
        int ll = 64 * (2 + modeQ65);
        double dtstep = nsps / (Q65SymbolSpectrum.NSTEP * 12000.0);
        int j0 = nsps >= 7200 ? (int) (1.0 / dtstep) : (int) (0.5 / dtstep);
        int lag1 = (int) (-1.0 / dtstep);
        int lag2 = (int) (1.0 / dtstep + 0.9999);
        int i0 = (int) Math.round(nfqso / df);

        short[] iwave = new short[samples.length];
        for (int i = 0; i < samples.length; i++) {
            iwave[i] = (short) Math.round(samples[i]);
        }

        float[][] s1 = Q65SymbolSpectrum.compute(iwave, nsps, iz, jz, istep, nsmo);
        Q65Baseline.normalize(s1, iz, jz, i0, ll);

        Q65Sync.Candidate candidate =
                Q65Sync.findBest(s1, iz, jz, nfqso, ntol, 0, 5000, df, dtstep, j0, lag1, lag2);

        float[] energies = Q65S1ToS3.convert(s1, iz, jz, i0, candidate.ipk, candidate.jpk, j0, ll, modeQ65);
        if (energies == null) {
            return List.of();
        }

        double baud = 12000.0 / nsps;
        Q65Params.IbwRange ibwRange = Q65Params.ibwRange(modeQ65);
        Packjt77 packjt77 = new Packjt77();

        for (int ibw = ibwRange.ibwa; ibw <= ibwRange.ibwb; ibw++) {
            double b90 = Math.pow(1.72, ibw);
            double b90ts = b90 / baud;

            FastFadingIntrinsics.Result ff = FastFadingIntrinsics.compute(energies, submode, b90ts);
            Q65Decoder.Result result = Q65Decoder.decode(ff.pix, ibwRange.maxIters);
            if (!result.success) {
                continue;
            }

            Packjt77.UnpackResult unpack = Q65Message.unpack(result.message, packjt77);
            if (!unpack.success) {
                continue;
            }

            double esnodb = Q65Decoder.esNodB(energies, result.codeword, ff.context);
            double snr2 = esnodb - db(2500.0 / baud) + 3.0;

            List<Decode> decodes = new ArrayList<>();
            decodes.add(new Decode(unpack.message, candidate.f0, candidate.xdt, snr2));
            return decodes;
        }

        return List.of();
    }

    private static double db(double x) {
        return x > 1.259e-10 ? 10.0 * Math.log10(x) : -99.0;
    }
}
