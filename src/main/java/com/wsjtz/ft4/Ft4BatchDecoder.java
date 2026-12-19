package com.wsjtz.ft4;

import com.wsjtz.ft8.message.CallsignHashTable;
import java.util.ArrayList;
import java.util.List;

/**
 * Top-level batch FT4 decoder: a complete signal buffer in, decoded
 * messages out. Mirrors the shape of phase 3's {@code Ft8BatchDecoder} --
 * a single {@link CandidateSearch4} pass followed by a {@link
 * Ft4CandidateDecoder} attempt per candidate -- not the real
 * application's live-streaming orchestrator.
 */
public final class Ft4BatchDecoder {
    private Ft4BatchDecoder() {}

    public static final class Decode {
        public final double freqHz;
        public final String message;
        public final int nSnr;

        Decode(double freqHz, String message, int nSnr) {
            this.freqHz = freqHz;
            this.message = message;
            this.nSnr = nSnr;
        }
    }

    /**
     * Decodes every candidate found in a complete FT4 sample buffer,
     * de-duplicating repeated decodes of the same message.
     */
    public static List<Decode> decode(double[] dd, double fa, double fb, double syncMin, double nfqso,
            int maxCand) {
        CandidateSearch4.Result searchResult = CandidateSearch4.search(dd, fa, fb, syncMin, nfqso, maxCand);

        Ft4CandidateDecoder candidateDecoder = new Ft4CandidateDecoder();
        CallsignHashTable hashTable = new CallsignHashTable();
        List<Decode> decodes = new ArrayList<>();
        List<String> seenMessages = new ArrayList<>();

        boolean first = true;
        for (CandidateSearch4.Candidate c : searchResult.candidates) {
            Ft4CandidateDecoder.Result result =
                    candidateDecoder.decodeCandidate(dd, c.freqHz, c.peak, nfqso, hashTable, first);
            first = false;
            if (!result.success) {
                continue;
            }
            if (seenMessages.contains(result.message)) {
                continue;
            }
            seenMessages.add(result.message);
            decodes.add(new Decode(result.freqHz, result.message, result.nSnr));
        }

        return decodes;
    }
}
