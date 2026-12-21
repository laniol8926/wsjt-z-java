package com.wsjtz.fst4;

import com.wsjtz.ft8.message.Packjt77;
import java.util.ArrayList;
import java.util.List;

/**
 * Top-level FST4 batch decoder: a raw sample buffer in, decoded
 * message(s) out. Mirrors {@code fst4_decode.f90}'s {@code decode}:
 * find candidates, refine each one's sync (frequency + time offset),
 * then attempt a decode at the refined position -- fixed to this
 * phase's single scope ({@code ntrperiod=15}, {@code iwspr=0}, {@code
 * ndepth=1}, {@code emedelay=0}, no noise blanking).
 */
public final class Fst4BatchDecoder {
    private Fst4BatchDecoder() {}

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
     * @param samples raw audio samples at 12000 Sa/s, at least {@link Fst4Params#NFFT1} long
     * @param nfqso target frequency (Hz)
     * @param ntol search tolerance around nfqso (Hz)
     */
    public static List<Decode> decode(double[] samples, double nfqso, double ntol) {
        short[] iwave = new short[Fst4Params.NFFT1];
        for (int i = 0; i < Fst4Params.NFFT1 && i < samples.length; i++) {
            iwave[i] = (short) Math.round(samples[i]);
        }

        double[][] bigFft = Fst4CandidateSearch.bigFft(iwave, Fst4Params.NFFT1);

        double fa = Math.max(100, Math.round(nfqso - ntol + 1.5 * Fst4Params.BAUD));
        double fb = Math.min(4800, Math.round(nfqso + ntol + 1.5 * Fst4Params.BAUD));
        double nfa = Math.max(100, nfqso - ntol - 100);
        double nfb = Math.min(4800, nfqso + ntol + 100);

        List<Fst4CandidateSearch.Candidate> candidates =
                Fst4CandidateSearch.findCandidates(
                        bigFft[0], bigFft[1], Fst4Params.NFFT1, Fst4Params.NSPS, Fst4Params.FS, fa, fb,
                        nfa, nfb, Fst4Params.MINSYNC);

        Packjt77 packjt77 = new Packjt77();
        List<Decode> decodes = new ArrayList<>();
        List<String> seen = new ArrayList<>();

        for (Fst4CandidateSearch.Candidate candidate : candidates) {
            double fc0 = candidate.freqHz;
            double[][] c2 =
                    Fst4Downsample.downsample(
                            bigFft[0], bigFft[1], Fst4Params.NFFT1, Fst4Params.NDOWN, fc0, Fst4Params.SIGBW);
            Fst4Sync.Result sync = Fst4Sync.search(c2[0], c2[1], Fst4Params.FS2, Fst4Params.NSS);
            double fcSynced = fc0 + sync.fcBest;

            Fst4CandidateDecoder.Result result =
                    Fst4CandidateDecoder.decode(
                            bigFft[0], bigFft[1], fcSynced, sync.isBest, candidate.baseline, packjt77);
            if (!result.success || seen.contains(result.message)) {
                continue;
            }
            seen.add(result.message);
            decodes.add(new Decode(result.message, result.freqHz, result.dtSeconds, result.snrDb));
        }

        return decodes;
    }
}
