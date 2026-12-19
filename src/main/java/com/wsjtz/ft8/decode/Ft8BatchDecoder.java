package com.wsjtz.ft8.decode;

import com.wsjtz.ft8.message.CallsignHashTable;
import java.util.ArrayList;
import java.util.List;

/**
 * Top-level batch FT8 decoder: a complete 15-second signal buffer in,
 * decoded messages out. Mirrors the shape of WSJT-Z's own simple
 * command-line test driver ({@code lib/ft8/ft8d.f90}) -- a single
 * {@link SyncCandidateSearch} pass followed by a {@link CandidateDecoder}
 * attempt per candidate -- not the real application's much larger,
 * stateful real-time orchestrator ({@code lib/ft8_decode.f90}, with its
 * multi-pass signal subtraction, a-priori decoding, and live-streaming
 * checkpoint state machine), which stays out of scope for this phase.
 */
public final class Ft8BatchDecoder {
    private Ft8BatchDecoder() {}

    public static final class Decode {
        public final double freqHz;
        public final double dtSeconds;
        public final double sync;
        public final String message;
        public final double snr;

        Decode(double freqHz, double dtSeconds, double sync, String message, double snr) {
            this.freqHz = freqHz;
            this.dtSeconds = dtSeconds;
            this.sync = sync;
            this.message = message;
            this.snr = snr;
        }
    }

    /**
     * Decodes every candidate found in a complete 15s sample buffer,
     * de-duplicating repeated decodes of the same message (the real
     * decoder's own dupe check -- a strong signal is often found as more
     * than one nearby candidate).
     */
    public static List<Decode> decode(double[] dd, double nfa, double nfb, double syncMin, double nfqso,
            int maxCand) {
        SyncCandidateSearch.Result syncResult = SyncCandidateSearch.search(dd, nfa, nfb, syncMin, nfqso, maxCand);

        CandidateDecoder candidateDecoder = new CandidateDecoder();
        CallsignHashTable hashTable = new CallsignHashTable();
        List<Decode> decodes = new ArrayList<>();
        List<String> seenMessages = new ArrayList<>();

        boolean first = true;
        for (SyncCandidateSearch.Candidate c : syncResult.candidates) {
            int bin = (int) Math.round(c.freqHz / (12000.0 / 3840));
            bin = Math.max(1, Math.min(bin, syncResult.sbase.length - 1));
            double xbase = Math.pow(10.0, 0.1 * (syncResult.sbase[bin] - 40.0));

            CandidateDecoder.Result result =
                    candidateDecoder.decode(dd, c.freqHz, c.dtSeconds, xbase, 1, hashTable, first);
            first = false;
            if (!result.success) {
                continue;
            }
            if (seenMessages.contains(result.message)) {
                continue;
            }
            seenMessages.add(result.message);
            decodes.add(new Decode(result.refinedFreqHz, result.refinedDtSeconds, c.sync, result.message,
                    result.snr));
        }

        return decodes;
    }
}
