package com.wsjtz.msk144;

/** MSK144 constants: frame/block sizes and the sync-word waveform, from
 * {@code lib/msk144sync.f90}/{@code lib/msk144decodeframe.f90}. */
final class Msk144Params {
    private Msk144Params() {}

    static final int NSPM = 864; // samples per message frame
    static final double FS = 12000.0;
    static final int NZ = 7168; // analysis block size (decode_msk144.f90)
    static final int STEP = NZ / 2; // 3584

    /** The 8-bit sync word, as +/-1 (from {@code data s8/0,1,1,1,0,0,1,0/},
     * then {@code s8=2*s8-1}). */
    static final int[] S8 = {-1, 1, 1, 1, -1, -1, 1, -1};

    /** 12-point half-sine pulse shape: {@code sin((i-1)*pi/12)} for i=1..12,
     * 0-indexed here. */
    static final double[] PP = buildHalfSinePulse();

    /** The complex sync-word waveform (42 samples: I from {@link #PP}
     * scaled by alternating {@link #S8} values, Q similarly offset) used
     * by both {@code msk144sync.f90} and {@code msk144decodeframe.f90}. */
    static final double[] CB_RE = new double[42];
    static final double[] CB_IM = new double[42];

    static {
        buildSyncWaveform();
    }

    private static double[] buildHalfSinePulse() {
        double[] pp = new double[12];
        for (int i = 0; i < 12; i++) {
            pp[i] = Math.sin(i * Math.PI / 12.0);
        }
        return pp;
    }

    private static void buildSyncWaveform() {
        // cbq(1:6)=pp(7:12)*s8(1); cbq(7:18)=pp*s8(3); cbq(19:30)=pp*s8(5);
        // cbq(31:42)=pp*s8(7)
        double[] cbq = new double[42];
        for (int i = 0; i < 6; i++) {
            cbq[i] = PP[6 + i] * S8[0];
        }
        for (int i = 0; i < 12; i++) {
            cbq[6 + i] = PP[i] * S8[2];
        }
        for (int i = 0; i < 12; i++) {
            cbq[18 + i] = PP[i] * S8[4];
        }
        for (int i = 0; i < 12; i++) {
            cbq[30 + i] = PP[i] * S8[6];
        }
        // cbi(1:12)=pp*s8(2); cbi(13:24)=pp*s8(4); cbi(25:36)=pp*s8(6);
        // cbi(37:42)=pp(1:6)*s8(8)
        double[] cbi = new double[42];
        for (int i = 0; i < 12; i++) {
            cbi[i] = PP[i] * S8[1];
        }
        for (int i = 0; i < 12; i++) {
            cbi[12 + i] = PP[i] * S8[3];
        }
        for (int i = 0; i < 12; i++) {
            cbi[24 + i] = PP[i] * S8[5];
        }
        for (int i = 0; i < 6; i++) {
            cbi[36 + i] = PP[i] * S8[7];
        }
        System.arraycopy(cbi, 0, CB_RE, 0, 42);
        System.arraycopy(cbq, 0, CB_IM, 0, 42);
    }
}
