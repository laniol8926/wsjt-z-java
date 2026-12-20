package com.wsjtz.app;

/**
 * One decode produced by {@link SlotWavWatcher} from a single zbitxd slot
 * WAV. {@code dtSeconds} is {@code NaN} for FT4, since {@code
 * com.wsjtz.ft4.Ft4BatchDecoder.Decode} doesn't currently expose a DT
 * value (matches the existing {@code ft4decode} CLI, which doesn't print
 * one either).
 */
public final class SlotDecode {
    public final String hhmmss;
    public final String mode;
    public final double snrDb;
    public final double dtSeconds;
    public final double freqHz;
    public final String message;

    public SlotDecode(String hhmmss, String mode, double snrDb, double dtSeconds, double freqHz, String message) {
        this.hhmmss = hhmmss;
        this.mode = mode;
        this.snrDb = snrDb;
        this.dtSeconds = dtSeconds;
        this.freqHz = freqHz;
        this.message = message;
    }
}
