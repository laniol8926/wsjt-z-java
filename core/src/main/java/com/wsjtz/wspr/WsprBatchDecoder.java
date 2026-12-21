package com.wsjtz.wspr;

import java.util.ArrayList;
import java.util.List;

/**
 * Top-level batch WSPR decoder: a ~2-minute signal buffer (already
 * downsampled to 375 Sa/s, split into separate I/Q arrays -- see the
 * project README for why that resampling step itself isn't ported) in,
 * decoded messages out. Mirrors the shape of {@code Ft8BatchDecoder}/
 * {@code Ft4BatchDecoder}, though WSPR's real decoder has no equivalent
 * single-call entry point to mirror (it's the standalone {@code wsprd}
 * program's whole {@code main()}): this is this port's own design for
 * the single-pass, no-subtraction, no-OSD configuration described in the
 * README.
 */
public final class WsprBatchDecoder {
    private static final float FMIN = -110.0f;
    private static final float FMAX = 110.0f;
    private static final double MINSYNC2 = 0.12;

    private WsprBatchDecoder() {}

    public static final class Decode {
        public final float freqHz;
        public final String callLocPow;

        Decode(float freqHz, String callLocPow) {
            this.freqHz = freqHz;
            this.callLocPow = callLocPow;
        }
    }

    public static List<Decode> decode(float[] idat, float[] qdat, int npoints) {
        CandidateSearchWspr.Result searchResult = CandidateSearchWspr.search(idat, qdat, npoints, FMIN, FMAX);

        List<WsprCandidateDecoder.RefinedCandidate> refined = new ArrayList<>();
        for (CandidateSearchWspr.Candidate c : searchResult.candidates) {
            WsprCandidateDecoder.RefinedCandidate coarse =
                    WsprCandidateDecoder.coarseSearch(searchResult.ps, searchResult.nffts, c.freq);
            refined.add(WsprCandidateDecoder.refine(idat, qdat, npoints, coarse));
        }

        List<WsprCandidateDecoder.RefinedCandidate> watched = new ArrayList<>();
        for (WsprCandidateDecoder.RefinedCandidate candidate : refined) {
            int dupeIndex = -1;
            for (int k = 0; k < watched.size(); k++) {
                WsprCandidateDecoder.RefinedCandidate w = watched.get(k);
                if (Math.abs(candidate.freq - w.freq) < 0.05 && Math.abs(candidate.shift - w.shift) < 16) {
                    dupeIndex = k;
                    break;
                }
            }
            if (dupeIndex >= 0) {
                if (candidate.sync > watched.get(dupeIndex).sync) {
                    watched.set(dupeIndex, candidate);
                }
            } else if (candidate.sync > MINSYNC2) {
                watched.add(candidate);
            }
        }

        WsprHashTable hashTable = new WsprHashTable();
        List<Decode> decodes = new ArrayList<>();
        List<String> seenCallsigns = new ArrayList<>();
        List<Float> seenFreqs = new ArrayList<>();

        for (WsprCandidateDecoder.RefinedCandidate candidate : watched) {
            WsprCandidateDecoder.Decoded decoded = WsprCandidateDecoder.decode(idat, qdat, npoints, candidate,
                    hashTable);
            if (decoded == null || !decoded.unpacked.success) {
                continue;
            }

            boolean dupe = false;
            for (int i = 0; i < seenCallsigns.size(); i++) {
                if (seenCallsigns.get(i).equals(decoded.unpacked.callsign)
                        && Math.abs(decoded.freq - seenFreqs.get(i)) < 4.0f) {
                    dupe = true;
                    break;
                }
            }
            if (dupe) {
                continue;
            }
            seenCallsigns.add(decoded.unpacked.callsign);
            seenFreqs.add(decoded.freq);
            decodes.add(new Decode(decoded.freq, decoded.unpacked.callLocPow));
        }

        return decodes;
    }
}
