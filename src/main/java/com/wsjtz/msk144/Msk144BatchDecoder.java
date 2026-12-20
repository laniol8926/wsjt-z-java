package com.wsjtz.msk144;

import com.wsjtz.ft8.message.CallsignHashTable;
import java.util.ArrayList;
import java.util.List;

/**
 * Top-level batch MSK144 decoder: mirrors {@code lib/decode_msk144.f90}'s
 * own block-slicing loop (7168-sample analysis blocks, stepped by 3584
 * -- already a plain {@code for} loop over a fixed buffer, not a
 * persistent real-time state machine, so this is a natural fit for a
 * batch decoder) and {@code lib/mskrtd.f90}'s per-block orchestration:
 * try the short-ping decoder ({@link Msk144Spd}) first, then fall back
 * to frame-averaging sync+decode ({@link Msk144Sync}/{@link
 * Msk144DecodeFrame}) restricted to the first two averaging patterns
 * ("Normal" depth -- see the project README).
 */
public final class Msk144BatchDecoder {
    private static final int NSPM = Msk144Params.NSPM;
    private static final double FS = Msk144Params.FS;
    private static final int[][] IAVPATTERNS = {
        {1, 1, 1, 1, 0, 0, 0, 0},
        {0, 0, 1, 1, 1, 1, 0, 0}
    };
    private static final double[] XMC = {2.0, 4.5};

    private Msk144BatchDecoder() {}

    public static final class Decode {
        public final String message;
        public final double freqHz;
        public final double dtSeconds;

        Decode(String message, double freqHz, double dtSeconds) {
            this.message = message;
            this.freqHz = freqHz;
            this.dtSeconds = dtSeconds;
        }
    }

    /** @param dd   real passband audio, 12000 Sa/s
     *  @param ntol frequency search tolerance, Hz
     *  @param fc   nominal center frequency, Hz */
    public static List<Decode> decode(double[] dd, double ntol, double fc) {
        List<Decode> decodes = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        CallsignHashTable hashTable = new CallsignHashTable();

        double tframe = (double) NSPM / FS;

        for (int position = 0; position + Msk144Params.NZ <= dd.length; position += Msk144Params.STEP) {
            double tsec = position / FS;
            double[] block = new double[Msk144Params.NZ];
            System.arraycopy(dd, position, block, 0, Msk144Params.NZ);

            double rms = 0;
            for (double v : block) {
                rms += v * v;
            }
            rms = Math.sqrt(rms / Msk144Params.NZ);
            if (rms < 1.0) {
                continue;
            }
            double fac = 1.0 / rms;
            for (int i = 0; i < block.length; i++) {
                block[i] *= fac;
            }

            double[][] analytic = Analytic.compute(block, Msk144Params.NZ);
            int np = 8 * NSPM;
            double[] cdatRe = new double[np];
            double[] cdatIm = new double[np];
            System.arraycopy(analytic[0], 0, cdatRe, 0, np);
            System.arraycopy(analytic[1], 0, cdatIm, 0, np);

            Msk144Spd.Result spdResult = Msk144Spd.decode(cdatRe, cdatIm, np, ntol, fc, hashTable);
            if (spdResult.success) {
                recordDecode(decodes, seen, spdResult.message, spdResult.fret, tsec + spdResult.tret);
                continue;
            }

            boolean decodedViaAveraging = false;
            for (int iavg = 0; iavg < IAVPATTERNS.length && !decodedViaAveraging; iavg++) {
                int[] iavmask = IAVPATTERNS[iavg];
                int navg = 0;
                for (int m : iavmask) {
                    navg += m;
                }
                double deltaf = 10.0 / navg;
                int npeaks = 2;

                Msk144Sync.Result syncResult = Msk144Sync.sync(cdatRe, cdatIm, 8, ntol, deltaf, iavmask, npeaks, fc);
                if (!syncResult.success) {
                    continue;
                }

                for (int ipk = 0; ipk < npeaks && !decodedViaAveraging; ipk++) {
                    for (int is = 1; is <= 3 && !decodedViaAveraging; is++) {
                        int ic0 = syncResult.npkloc[ipk];
                        if (is == 2) {
                            ic0 = Math.max(1, ic0 - 1);
                        }
                        if (is == 3) {
                            ic0 = Math.min(NSPM, ic0 + 1);
                        }
                        double[][] shifted = cshift(syncResult.cRe, syncResult.cIm, ic0 - 1);
                        Msk144DecodeFrame.Result frame = Msk144DecodeFrame.decode(shifted[0], shifted[1], hashTable);
                        if (frame.success) {
                            double tdec = tsec + XMC[iavg] * tframe;
                            recordDecode(decodes, seen, frame.message, syncResult.fest, tdec);
                            decodedViaAveraging = true;
                        }
                    }
                }
            }
        }

        return decodes;
    }

    private static void recordDecode(List<Decode> decodes, List<String> seen, String message, double freq,
            double dt) {
        if (seen.contains(message)) {
            return;
        }
        seen.add(message);
        decodes.add(new Decode(message, freq, dt));
    }

    private static double[][] cshift(double[] re, double[] im, int shift) {
        int n = re.length;
        double[] outRe = new double[n];
        double[] outIm = new double[n];
        for (int i = 0; i < n; i++) {
            int src = ((i + shift) % n + n) % n;
            outRe[i] = re[src];
            outIm[i] = im[src];
        }
        return new double[][] {outRe, outIm};
    }
}
