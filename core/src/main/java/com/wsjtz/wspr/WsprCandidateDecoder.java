package com.wsjtz.wspr;

/**
 * Port of the per-candidate decode logic in {@code lib/wsprd/wsprd.c}'s
 * {@code main()}: the coarse (frequency, time, drift) search over the
 * pre-computed power spectrum, the {@code sync_and_demodulate}-based
 * refinement sequence, the jittered-shift retry loop feeding the Fano
 * decoder, and message unpacking. Scoped to a single decode pass
 * (`ipass=0`'s parameters: `maxdrift=4`, `minsync2=0.12`, `nblocksize=1`),
 * no signal subtraction -- see the project README.
 *
 * <p>Phase 14 added an OSD fallback matching {@code wsprd.c}'s own wiring
 * exactly: when Fano fails, {@link OsdWspr} (at {@code ndeep=4}, the real
 * WSJT-X GUI's own default) is tried on the centered symbols, and its
 * corrected codeword -- re-expressed as saturated soft symbols
 * ({@code 255*cw[i]}) -- is fed back through {@link FanoDecoder} (which
 * then trivially succeeds) to produce the final decoded data, exactly as
 * {@code wsprd.c} does.
 */
final class WsprCandidateDecoder {
    private static final int IIFAC = 8;
    private static final int SYMFAC = 50;
    private static final int DELTA = 60;
    private static final double BIAS = 0.45;
    private static final long MAXCYCLES = 10000;
    private static final double MINSYNC1 = 0.10;
    private static final double MINRMS = 52.0 * (SYMFAC / 64.0);
    private static final int MAXDRIFT = 4;

    private static final int[][] METTAB = FanoMetricTable.build(BIAS);

    private WsprCandidateDecoder() {}

    static final class RefinedCandidate {
        float freq;
        int shift;
        float drift;
        float sync;

        RefinedCandidate(float freq, int shift, float drift, float sync) {
            this.freq = freq;
            this.shift = shift;
            this.drift = drift;
            this.sync = sync;
        }
    }

    /** The coarse (freq, time, drift) search, using the pre-computed power
     * spectrum from {@link CandidateSearchWspr#search}. */
    static RefinedCandidate coarseSearch(double[][] ps, int nffts, float freq) {
        double df = WsprParams.SPECTRUM_DF;
        int if0 = (int) (freq / df) + 256;
        float smax = -1e30f;
        int bestShift = 0;
        float bestDrift = 0;
        float bestFreq = freq;

        for (int ifr = if0 - 2; ifr <= if0 + 2; ifr++) {
            for (int k0 = -10; k0 < 22; k0++) {
                for (int idrift = -MAXDRIFT; idrift <= MAXDRIFT; idrift++) {
                    double ss = 0.0;
                    double pow = 0.0;
                    for (int k = 0; k < WsprParams.NN; k++) {
                        int ifd = (int) (ifr + ((double) k - 81.0) / 81.0 * idrift / (2.0 * df));
                        int kindex = k0 + 2 * k;
                        if (kindex >= 0 && kindex < nffts) {
                            double p0 = Math.sqrt(ps[ifd - 3][kindex]);
                            double p1 = Math.sqrt(ps[ifd - 1][kindex]);
                            double p2 = Math.sqrt(ps[ifd + 1][kindex]);
                            double p3 = Math.sqrt(ps[ifd + 3][kindex]);
                            ss += (2 * WsprParams.PR3[k] - 1) * ((p1 + p3) - (p0 + p2));
                            pow += p0 + p1 + p2 + p3;
                        }
                    }
                    double sync1 = ss / pow;
                    if (sync1 > smax) {
                        smax = (float) sync1;
                        bestShift = 128 * (k0 + 1);
                        bestDrift = idrift;
                        bestFreq = (float) ((ifr - 256) * df);
                    }
                }
            }
        }
        return new RefinedCandidate(bestFreq, bestShift, bestDrift, smax);
    }

    /** The {@code sync_and_demodulate}-based refinement sequence. Mutates
     * and returns an updated {@link RefinedCandidate} (or the same one,
     * unchanged, if its sync never clears {@code minsync1}). */
    static RefinedCandidate refine(float[] idat, float[] qdat, int npoints, RefinedCandidate coarse) {
        float f1 = coarse.freq;
        int shift1 = coarse.shift;
        float drift1 = coarse.drift;

        int lagmin = shift1 - 128;
        int lagmax = shift1 + 128;
        int lagstep = 64;
        SyncAndDemodulate.Result r0 = SyncAndDemodulate.run(idat, qdat, npoints, f1, 0, 0, 0,
                shift1, lagmin, lagmax, lagstep, drift1, SYMFAC, 0);
        shift1 = r0.shift1;
        float sync1 = r0.sync;

        SyncAndDemodulate.Result r1 = SyncAndDemodulate.run(idat, qdat, npoints, f1, -2, 2, 0.25f,
                shift1, lagmin, lagmax, lagstep, drift1, SYMFAC, 1);
        f1 = r1.f1;
        sync1 = r1.sync;

        // Refine drift estimate (always in scope: this phase only ever
        // runs the original's ipass<2 configuration).
        float driftp = drift1 + 0.5f;
        SyncAndDemodulate.Result rp = SyncAndDemodulate.run(idat, qdat, npoints, f1, -2, 2, 0.25f,
                shift1, lagmin, lagmax, lagstep, driftp, SYMFAC, 1);
        float driftm = drift1 - 0.5f;
        SyncAndDemodulate.Result rm = SyncAndDemodulate.run(idat, qdat, npoints, f1, -2, 2, 0.25f,
                shift1, lagmin, lagmax, lagstep, driftm, SYMFAC, 1);
        if (rp.sync > sync1) {
            drift1 = driftp;
            sync1 = rp.sync;
        } else if (rm.sync > sync1) {
            drift1 = driftm;
            sync1 = rm.sync;
        }

        if (sync1 <= MINSYNC1) {
            return new RefinedCandidate(f1, shift1, drift1, sync1);
        }

        lagmin = shift1 - 32;
        lagmax = shift1 + 32;
        lagstep = 16;
        SyncAndDemodulate.Result r2 = SyncAndDemodulate.run(idat, qdat, npoints, f1, 0, 0, 0,
                shift1, lagmin, lagmax, lagstep, drift1, SYMFAC, 0);
        shift1 = r2.shift1;
        sync1 = r2.sync;

        SyncAndDemodulate.Result r3 = SyncAndDemodulate.run(idat, qdat, npoints, f1, -2, 2, 0.05f,
                shift1, lagmin, lagmax, lagstep, drift1, SYMFAC, 1);
        f1 = r3.f1;
        sync1 = r3.sync;

        return new RefinedCandidate(f1, shift1, drift1, sync1);
    }

    static final class Decoded {
        final WsprMessage.Unpacked unpacked;
        final float freq;

        Decoded(WsprMessage.Unpacked unpacked, float freq) {
            this.unpacked = unpacked;
            this.freq = freq;
        }
    }

    /** The jittered-shift retry loop, Fano decode, and message unpack. */
    static Decoded decode(float[] idat, float[] qdat, int npoints, RefinedCandidate refined,
            WsprHashTable hashTable) {
        float f1 = refined.freq;
        int shift1 = refined.shift;
        float drift1 = refined.drift;

        for (int idt = 0; idt <= 128 / IIFAC; idt++) {
            int ii = (idt + 1) / 2;
            if (idt % 2 == 1) {
                ii = -ii;
            }
            ii = IIFAC * ii;
            int jitteredShift = shift1 + ii;

            SyncAndDemodulate.Result r = SyncAndDemodulate.run(idat, qdat, npoints, f1, 0, 0, 0,
                    jitteredShift, jitteredShift, jitteredShift, 1, drift1, SYMFAC, 2);
            int[] symbols = r.symbols;

            double sq = 0;
            for (int i = 0; i < WsprParams.NN; i++) {
                double y = symbols[i] - 128.0;
                sq += y * y;
            }
            double rms = Math.sqrt(sq / WsprParams.NN);

            if (rms > MINRMS) {
                WsprInterleave.deinterleave(symbols);
                FanoDecoder.Result fano = FanoDecoder.decode(symbols, 81, METTAB, DELTA, MAXCYCLES);
                if (!fano.success) {
                    double[] fsymbs = new double[WsprParams.NN];
                    for (int i = 0; i < WsprParams.NN; i++) {
                        fsymbs[i] = symbols[i] - 128.0;
                    }
                    OsdWspr.Result osd = OsdWspr.decode(fsymbs, new int[WsprParams.NN], 4);
                    int[] correctedSymbols = new int[WsprParams.NN];
                    for (int i = 0; i < WsprParams.NN; i++) {
                        correctedSymbols[i] = 255 * osd.codeword[i];
                    }
                    fano = FanoDecoder.decode(correctedSymbols, 81, METTAB, DELTA, MAXCYCLES);
                }
                if (fano.success) {
                    WsprMessage.Unpacked unpacked = WsprMessage.unpack(fano.data, hashTable);
                    return new Decoded(unpacked, f1);
                }
            }
        }
        return null;
    }
}
