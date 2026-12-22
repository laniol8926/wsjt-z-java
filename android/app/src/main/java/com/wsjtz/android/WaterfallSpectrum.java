package com.wsjtz.android;

import com.wsjtz.ft8.decode.SpectrumBaseline;
import com.wsjtz.fft.Fft;

/**
 * One waterfall row per decode slot: a power spectrum of the slot's audio,
 * in dB, one bin per {@link #binHz()} Hz across [0, maxHz). Reuses the same
 * windowed-FFT building blocks as {@link SpectrumBaseline} (Nuttall window,
 * {@code Fft.realForward}), averaged across a handful of time slices across
 * the slot for a less noisy snapshot than a single FFT window would give --
 * this is a display aid, not a decode input, so it doesn't need to match
 * the real app's own get_spectrum_baseline.f90 bin-for-bin.
 */
final class WaterfallSpectrum {
    private WaterfallSpectrum() {}

    private static final int NFFT = 3840; // matches SpectrumBaseline's NFFT1: 2*NSPS @ 12kHz
    private static final double SAMPLE_RATE_HZ = 12000.0;
    static final double BIN_HZ = SAMPLE_RATE_HZ / NFFT; // ~3.125 Hz/bin

    /** Number of usable bins covering [0, maxHz). */
    static int binsFor(double maxHz) {
        return (int) Math.round(maxHz / BIN_HZ);
    }

    /**
     * dB power per bin across [0, binsFor(maxHz) * BIN_HZ), averaged over
     * however many non-overlapping NFFT-sample windows fit in {@code
     * samples} (at least one, even for a short FT4 slot).
     */
    static double[] computeDb(double[] samples, double maxHz) {
        int nbins = binsFor(maxHz);
        double[] sumPower = new double[nbins];
        double[] window = SpectrumBaseline.nuttallWindow(NFFT);

        int windows = 0;
        for (int start = 0; start + NFFT <= samples.length; start += NFFT) {
            double[] x = new double[NFFT];
            for (int i = 0; i < NFFT; i++) {
                x[i] = samples[start + i] * window[i];
            }
            double[][] spec = Fft.realForward(x);
            for (int bin = 0; bin < nbins && bin < spec[0].length; bin++) {
                double re = spec[0][bin];
                double im = spec[1][bin];
                sumPower[bin] += re * re + im * im;
            }
            windows++;
        }
        if (windows == 0) {
            // Slot shorter than one FFT window (shouldn't happen at 12kHz/15s,
            // but FT4's 7.5s slot still has plenty of room) -- avoid /0.
            windows = 1;
        }

        double[] db = new double[nbins];
        for (int bin = 0; bin < nbins; bin++) {
            double avgPower = sumPower[bin] / windows;
            db[bin] = 10.0 * Math.log10(Math.max(avgPower, 1e-12));
        }
        return db;
    }
}
