package com.wsjtz.ft2;

import com.wsjtz.ft8.message.Packjt77;
import java.util.List;

/**
 * Top-level FT2 batch decoder: a raw sample buffer in, a decoded
 * message out. Mirrors {@code ft2.f90}'s own single-file CLI branch
 * (read a raw sample buffer, call {@code ft2_decode} once, done) --
 * candidate search ({@link Ft2CandidateSearch}) then one candidate
 * decode ({@link Ft2CandidateDecoder}).
 */
public final class Ft2BatchDecoder {
    private Ft2BatchDecoder() {}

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

    /** @param samples raw audio samples at 12000 Sa/s (as from a 16-bit PCM capture) */
    public static List<Decode> decode(double[] samples) {
        short[] iwave = new short[samples.length];
        for (int i = 0; i < samples.length; i++) {
            iwave[i] = (short) Math.round(samples[i]);
        }

        double f0 = Ft2CandidateSearch.findCandidate(iwave, 375.0, 3000.0);
        if (f0 < 0 || f0 >= 5000.0 - 375.0) {
            return List.of();
        }

        Ft2CandidateDecoder.Result result = Ft2CandidateDecoder.decode(iwave, f0, new Packjt77());
        if (!result.success) {
            return List.of();
        }

        return List.of(new Decode(result.message, result.freqHz, result.dtSeconds, result.snrDb));
    }
}
