package com.wsjtz.ft4;

import com.wsjtz.ft8.message.CallsignHashTable;
import java.util.ArrayList;
import java.util.List;

/**
 * Top-level batch FT4 decoder: a complete signal buffer in, decoded
 * messages out. Not the real application's live-streaming orchestrator,
 * but -- since phase 13 -- the real decoder's own {@code ndepth=3}
 * multi-pass structure: up to 3 {@link CandidateSearch4}/{@link
 * Ft4CandidateDecoder} passes against the same mutable buffer, with a
 * successful decode subtracting its signal out ({@link SubtractFt4}, inside
 * {@link Ft4CandidateDecoder}) so a later pass can find weaker candidates
 * that were being masked. Defensively clones its input (the original's own
 * {@code dd=iwave} local-copy semantics -- now load-bearing, since
 * subtraction mutates the working buffer). Matches {@code
 * ft4_decode.f90}'s {@code nd1}/{@code nd2} early-exit exactly: skip pass 2
 * if pass 1 decoded nothing; skip pass 3 if pass 2 added no new decodes.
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
     * de-duplicating repeated decodes of the same message, across up to 3
     * subtraction passes (phase 13's {@code ndepth=3} scope). {@code dd} is
     * not mutated -- a working copy is subtracted from internally.
     */
    public static List<Decode> decode(double[] dd, double fa, double fb, double syncMin, double nfqso,
            int maxCand) {
        double[] working = dd.clone();

        Ft4CandidateDecoder candidateDecoder = new Ft4CandidateDecoder();
        CallsignHashTable hashTable = new CallsignHashTable();
        List<Decode> decodes = new ArrayList<>();
        List<String> seenMessages = new ArrayList<>();

        int nd1 = 0;
        for (int isp = 1; isp <= 3; isp++) {
            if (isp == 2) {
                if (decodes.isEmpty()) {
                    break;
                }
                nd1 = decodes.size();
            } else if (isp == 3) {
                int nd2 = decodes.size() - nd1;
                if (nd2 == 0) {
                    break;
                }
            }

            CandidateSearch4.Result searchResult =
                    CandidateSearch4.search(working, fa, fb, syncMin, nfqso, maxCand);

            boolean first = true;
            for (CandidateSearch4.Candidate c : searchResult.candidates) {
                Ft4CandidateDecoder.Result result =
                        candidateDecoder.decodeCandidate(working, c.freqHz, c.peak, nfqso, hashTable, first);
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
        }

        return decodes;
    }
}
