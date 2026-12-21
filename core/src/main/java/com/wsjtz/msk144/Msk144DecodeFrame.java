package com.wsjtz.msk144;

import com.wsjtz.ft8.message.CallsignHashTable;
import com.wsjtz.ft8.message.Packjt77;

/**
 * Port of {@code lib/msk144decodeframe.f90}: carrier-phase estimation
 * from the two sync words, matched-filter soft-bit demodulation,
 * sync-word hard-error gating, LDPC(128,90) decode (phase 15 added an
 * OSD fallback here via {@link Ldpc128_90Decoder#decodeWithOsd} -- see
 * its class doc comment), and {@code unpack77} -- reusing phase 2's
 * {@link Packjt77} directly. The
 * message-type reject filter the original applies before calling
 * {@code unpack77} (rejecting DXpedition/contest/RTTY/telemetry i3/n3
 * combinations) is not replicated separately: {@code Packjt77.unpack}
 * already only accepts free text and standard (i3=1,2) messages, a
 * strict subset of what that filter lets through, so it rejects
 * everything the filter would have rejected and more (matching phase
 * 2's own already-narrower scope).
 */
final class Msk144DecodeFrame {
    private static final int NSPM = Msk144Params.NSPM;

    private Msk144DecodeFrame() {}

    static final class Result {
        final boolean success;
        final String message;
        final double[] softbits; // length 144, for signal-quality reporting upstream

        Result(boolean success, String message, double[] softbits) {
            this.success = success;
            this.message = message;
            this.softbits = softbits;
        }
    }

    /** @param cRe/cIm one 864-sample frame (already time/frequency synced) */
    static Result decode(double[] cRe, double[] cIm, CallsignHashTable hashTable) {
        double ccaRe = 0;
        double ccaIm = 0;
        double ccbRe = 0;
        double ccbIm = 0;
        for (int k = 0; k < 42; k++) {
            double cbRe = Msk144Params.CB_RE[k];
            double cbIm = Msk144Params.CB_IM[k];
            // sum(c * conjg(cb))
            ccaRe += cRe[k] * cbRe + cIm[k] * cbIm;
            ccaIm += cIm[k] * cbRe - cRe[k] * cbIm;
            int j = 336 + k;
            ccbRe += cRe[j] * cbRe + cIm[j] * cbIm;
            ccbIm += cIm[j] * cbRe - cRe[j] * cbIm;
        }
        double phase0 = Math.atan2(ccaIm + ccbIm, ccaRe + ccbRe);
        double cfacRe = Math.cos(phase0);
        double cfacIm = Math.sin(phase0);
        // c = c * conjg(cfac)
        double[] re = new double[NSPM];
        double[] im = new double[NSPM];
        for (int i = 0; i < NSPM; i++) {
            re[i] = cRe[i] * cfacRe + cIm[i] * cfacIm;
            im[i] = cIm[i] * cfacRe - cRe[i] * cfacIm;
        }

        double[] pp = Msk144Params.PP;
        double[] softbits = new double[145]; // 1-indexed-style

        double s1 = 0;
        for (int i = 0; i < 6; i++) {
            s1 += im[i] * pp[6 + i];
        }
        for (int i = 0; i < 6; i++) {
            s1 += im[858 + i] * pp[i];
        }
        softbits[1] = s1;

        double s2 = 0;
        for (int i = 0; i < 12; i++) {
            s2 += re[i] * pp[i];
        }
        softbits[2] = s2;

        for (int i = 2; i <= 72; i++) {
            int base1 = (1 + (i - 1) * 12 - 6) - 1; // 0-indexed start for imag window
            double sumOdd = 0;
            for (int k = 0; k < 12; k++) {
                sumOdd += im[base1 + k] * pp[k];
            }
            softbits[2 * i - 1] = sumOdd;

            int base2 = (7 + (i - 1) * 12 - 6) - 1;
            double sumEven = 0;
            for (int k = 0; k < 12; k++) {
                sumEven += re[base2 + k] * pp[k];
            }
            softbits[2 * i] = sumEven;
        }

        int[] hardbits = new int[145];
        for (int i = 1; i <= 144; i++) {
            hardbits[i] = softbits[i] >= 0.0 ? 1 : 0;
        }
        int nbadsync1 = 0;
        int nbadsync2 = 0;
        for (int i = 0; i < 8; i++) {
            nbadsync1 += (2 * hardbits[1 + i] - 1) * Msk144Params.S8[i];
            nbadsync2 += (2 * hardbits[57 + i] - 1) * Msk144Params.S8[i];
        }
        nbadsync1 = (8 - nbadsync1) / 2;
        nbadsync2 = (8 - nbadsync2) / 2;
        if (nbadsync1 + nbadsync2 > 4) {
            return new Result(false, null, null);
        }

        double sav = 0;
        double s2av = 0;
        for (int i = 1; i <= 144; i++) {
            sav += softbits[i];
            s2av += softbits[i] * softbits[i];
        }
        sav /= 144.0;
        s2av /= 144.0;
        double ssig = Math.sqrt(s2av - sav * sav);
        for (int i = 1; i <= 144; i++) {
            softbits[i] /= ssig;
        }

        double sigma = 0.60;
        double[] llr = new double[128];
        for (int i = 0; i < 48; i++) {
            llr[i] = softbits[9 + i];
        }
        for (int i = 0; i < 80; i++) {
            llr[48 + i] = softbits[65 + i];
        }
        for (int i = 0; i < 128; i++) {
            llr[i] = 2.0 * llr[i] / (sigma * sigma);
        }

        int[] apmask = new int[128];
        Ldpc128_90Decoder.Result decoded = Ldpc128_90Decoder.decodeWithOsd(llr, apmask, 10);
        if (!decoded.success || decoded.nHardError < 0 || decoded.nHardError >= 18) {
            double[] softbitsOut = new double[144];
            System.arraycopy(softbits, 1, softbitsOut, 0, 144);
            return new Result(false, null, softbitsOut);
        }

        Packjt77 codec = new Packjt77(hashTable);
        Packjt77.UnpackResult unpacked = codec.unpack(decoded.message77);
        double[] softbitsOut = new double[144];
        System.arraycopy(softbits, 1, softbitsOut, 0, 144);
        if (!unpacked.success) {
            return new Result(false, null, softbitsOut);
        }
        return new Result(true, unpacked.message, softbitsOut);
    }
}
