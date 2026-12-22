package com.wsjtz.ft4;

import com.wsjtz.ft8.message.Packjt77;

/**
 * Public FT4 Tx entry point: message text in, synthesized audio out. Packs
 * via {@link Packjt77} (same pack77 format FT8 uses), maps to the 103
 * channel tones via {@link Ft4Message#tonesFromMessage77} (already ported
 * for {@link SubtractFt4}'s reference-signal needs), then synthesizes the
 * GFSK Tx waveform via {@link Ft4Wave}.
 *
 * <p>{@link Ft4Wave#genFt4Wave} always computes the complex-IQ path
 * ({@code re[]=cos(phi)}, {@code im[]=sin(phi)}); the real app's actual
 * mono audio-output path is the same {@code phi} accumulation's {@code
 * sin(phi)} alone (see {@code gen_ft4wave.f90}'s {@code icmplx=0}
 * branch), i.e. exactly {@code im[]} -- so no separate real-only
 * synthesis path is needed here.
 */
public final class Ft4TxEncoder {
    public static final int NSYM = 103;
    public static final int NSPS = 576;
    public static final double FSAMPLE_HZ = 12000.0;
    /** Includes the lead-in/lead-out symbol the GFSK pulse's convolution tails carry real signal into -- not silence. */
    public static final double TX_DURATION_SECONDS = (NSYM + 2) * NSPS / FSAMPLE_HZ;

    private Ft4TxEncoder() {}

    /** Packs {@code message} and returns its 103 channel tones (0-3). */
    public static int[] tonesForMessage(String message) {
        Packjt77.PackResult packed = new Packjt77().pack(message);
        return Ft4Message.tonesFromMessage77(packed.bits);
    }

    /** Synthesizes the real-valued (mono) GFSK Tx waveform for a tone sequence, offset to audio frequency {@code f0Hz}. */
    public static double[] synthesizeWave(int[] itone, double f0Hz) {
        double[][] riq = Ft4Wave.genFt4Wave(itone, NSPS, FSAMPLE_HZ, f0Hz);
        return riq[1]; // im[] == sin(phi), the real mono wave
    }
}
