package com.wsjtz.fst4w;

import com.wsjtz.ft8.message.CallsignHashTable;
import com.wsjtz.ft8.message.Grid;
import com.wsjtz.ft8.message.Pack28;

/**
 * FST4W's message layer: the "WSPR Type 1" branch of {@code
 * packjt77.f90}'s {@code i3=0,n3=6} unpack (a plain "CALL GRID dBm"
 * message -- 28-bit callsign + 15-bit grid4 + 5-bit power, reusing
 * phase 2's {@link Pack28#unpack}/{@link Grid#fromCode} directly), plus
 * tone regeneration for the post-decode SNR estimate (ported from the
 * shared logic in {@code genfst4.f90}'s main body and its {@code
 * get_fst4_tones_from_bits} entry point -- identical Gray-mapping/
 * sync-interleaving to {@code com.wsjtz.fst4.Fst4Message}, just sourced
 * from {@link Ldpc240_74Encoder} instead of the (240,101) encoder).
 *
 * <p>No {@code rvec} whitening here (unlike FST4): {@code genfst4.f90}'s
 * {@code iwspr=1} branch reads the 50 message bits directly, with no
 * XOR step.
 */
final class Fst4wMessage {
    private Fst4wMessage() {}

    private static final int[] ISYNCWORD1 = {0, 1, 3, 2, 1, 0, 2, 3};
    private static final int[] ISYNCWORD2 = {2, 3, 1, 0, 3, 2, 0, 1};
    private static final int[] GRAYMAP = {0, 1, 3, 2};

    static final class UnpackResult {
        final boolean success;
        final String message;

        private UnpackResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }

        static UnpackResult failure() {
            return new UnpackResult(false, null);
        }
    }

    /**
     * @param message74 74 decoded bits (50 message bits + 24-bit CRC);
     *     only the first 50 are used here
     */
    static UnpackResult unpack(int[] message74) {
        // itype selector: bits at 1-indexed positions 48,49,50 of the
        // 50-bit message (0-indexed 47,48,49) -- j48 doubles as idbm's
        // own LSB.
        int j48 = message74[47];
        int j49 = message74[48];
        int j50 = message74[49];

        int itype;
        if (j50 == 1) {
            itype = 2;
        } else if (j49 == 0) {
            itype = 1;
        } else if (j48 == 0) {
            itype = 3;
        } else {
            return UnpackResult.failure();
        }

        if (itype != 1) {
            // WSPR Type 2 (prefix/suffix) and Type 3 (hashed callsign +
            // 6-char grid) are out of scope for this phase.
            return UnpackResult.failure();
        }

        int n28 = bitsToInt(message74, 0, 28);
        int igrid4 = bitsToInt(message74, 28, 15);
        int idbmRaw = bitsToInt(message74, 43, 5);
        int idbm = (int) Math.round(idbmRaw * 10.0 / 3.0);
        if (idbm < 0 || idbm > 60) {
            return UnpackResult.failure();
        }

        Pack28.UnpackResult call = Pack28.unpack(n28, new CallsignHashTable());
        if (!call.success) {
            return UnpackResult.failure();
        }
        String grid4 = Grid.fromCode(igrid4);
        if (grid4 == null) {
            return UnpackResult.failure();
        }

        return new UnpackResult(true, call.callsign + " " + grid4 + " " + idbm);
    }

    /** @param message74 74 decoded bits (50 message bits + 24-bit CRC) */
    static int[] tonesFromMessage74(int[] message74) {
        int[] codeword = Ldpc240_74Encoder.encode(message74);
        int[] itmp = new int[120];
        for (int i = 0; i < 120; i++) {
            int is = codeword[2 * i + 1] + 2 * codeword[2 * i];
            itmp[i] = GRAYMAP[is];
        }

        int[] itone = new int[160];
        System.arraycopy(ISYNCWORD1, 0, itone, 0, 8);
        System.arraycopy(itmp, 0, itone, 8, 30);
        System.arraycopy(ISYNCWORD2, 0, itone, 38, 8);
        System.arraycopy(itmp, 30, itone, 46, 30);
        System.arraycopy(ISYNCWORD1, 0, itone, 76, 8);
        System.arraycopy(itmp, 60, itone, 84, 30);
        System.arraycopy(ISYNCWORD2, 0, itone, 114, 8);
        System.arraycopy(itmp, 90, itone, 122, 30);
        System.arraycopy(ISYNCWORD1, 0, itone, 152, 8);
        return itone;
    }

    /** MSB-first bit extraction, matching Fortran's {@code b<n>.<n>} binary read edit descriptor. */
    private static int bitsToInt(int[] bits, int offset, int count) {
        int v = 0;
        for (int i = 0; i < count; i++) {
            v = (v << 1) | bits[offset + i];
        }
        return v;
    }
}
