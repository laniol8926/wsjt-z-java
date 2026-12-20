package com.wsjtz.jt65;

import java.util.ArrayList;
import java.util.List;

/**
 * Top-level batch JT65 decoder: a complete ~47s signal buffer in, decoded
 * messages out. Mirrors the shape of {@code Ft8BatchDecoder}/{@code
 * WsprBatchDecoder}/{@code Ft4BatchDecoder}. Restricted to this phase's
 * scope (Mode A, single pass, no AP, no subtraction, no deep/hinted
 * decode, no VHF/EME) -- see the project README.
 */
public final class Jt65BatchDecoder {
    private static final double THRESH0 = 2.5; // ipass=1's value in jt65_decode.f90

    private Jt65BatchDecoder() {}

    public static final class Decode {
        public final String message;
        public final double freqHz;
        public final double dtSeconds;
        public final double snr;

        Decode(String message, double freqHz, double dtSeconds, double snr) {
            this.message = message;
            this.freqHz = freqHz;
            this.dtSeconds = dtSeconds;
            this.snr = snr;
        }
    }

    public static List<Decode> decode(double[] dd, int npts, double nfa, double nfb) {
        SymbolSpectra65.Result spectra = SymbolSpectra65.compute(dd, npts);
        List<CandidateSearch65.Candidate> candidates =
                CandidateSearch65.search(spectra.ss, spectra.nqsym, nfa, nfb, THRESH0);
        // sync65 caps ncand at min(ncand, 50/ipass); ipass=1 in this phase's
        // single-pass scope, so the cap is 50.
        if (candidates.size() > 50) {
            candidates = candidates.subList(0, 50);
        }

        Jt65CandidateDecoder candidateDecoder = new Jt65CandidateDecoder();
        List<Decode> decodes = new ArrayList<>();
        List<String> seen = new ArrayList<>();

        boolean first = true;
        for (CandidateSearch65.Candidate candidate : candidates) {
            Jt65CandidateDecoder.Decoded decoded =
                    candidateDecoder.decode(dd, spectra.ref, Jt65Params.DF, first, candidate);
            first = false;
            if (!decoded.success) {
                continue;
            }
            if (seen.contains(decoded.message)) {
                continue;
            }
            seen.add(decoded.message);
            double snr = 10.0 * Math.log10(decoded.sync2) - 35; // s2db, non-VHF formula
            decodes.add(new Decode(decoded.message, decoded.freq, decoded.dt - 1.0, snr));
        }
        return decodes;
    }
}
