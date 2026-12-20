package com.wsjtz.fst4;

import com.wsjtz.fft.Fft;

/**
 * Downconverts and downsamples a slice of the full-buffer spectrum
 * centered on a candidate frequency, ported from {@code
 * fst4_downsample.f90}: a brick-wall (no window) frequency-domain
 * extraction, then an inverse complex FFT back to the time domain.
 * Public: {@code iwspr}-independent, reused unmodified by {@code
 * com.wsjtz.fst4w} (FST4W).
 */
public final class Fst4Downsample {
    private Fst4Downsample() {}

    /**
     * @param bigFftRe real part of the full real-to-complex FFT of the raw buffer (bins 0..nfft1/2)
     * @param bigFftIm imag part, same layout
     * @param nfft1 the original FFT length
     * @param ndown downsample factor
     * @param f0 candidate center frequency (Hz)
     * @param sigbw signal bandwidth (Hz), used only to size the brick-wall cutoff
     * @return c[0..nfft1/ndown-1], the downconverted/downsampled complex signal
     */
    public static double[][] downsample(
            double[] bigFftRe, double[] bigFftIm, int nfft1, int ndown, double f0, double sigbw) {
        double df = 12000.0 / nfft1;
        int i0 = (int) Math.round(f0 / df);
        int ih = (int) Math.round((f0 + 1.3 * sigbw / 2.0) / df);
        int nbw = ih - i0 + 1;
        int nfft2 = nfft1 / ndown;

        double[] c1Re = new double[nfft2];
        double[] c1Im = new double[nfft2];
        c1Re[0] = bigFftRe[i0];
        c1Im[0] = bigFftIm[i0];
        for (int i = 1; i <= nbw; i++) {
            if (i0 + i <= nfft1 / 2) {
                c1Re[i] = bigFftRe[i0 + i];
                c1Im[i] = bigFftIm[i0 + i];
            }
            if (i0 - i >= 0) {
                c1Re[nfft2 - i] = bigFftRe[i0 - i];
                c1Im[nfft2 - i] = bigFftIm[i0 - i];
            }
        }

        double scale = 1.0 / nfft2;
        for (int i = 0; i < nfft2; i++) {
            c1Re[i] *= scale;
            c1Im[i] *= scale;
        }

        Fft.inverse(c1Re, c1Im);
        return new double[][] {c1Re, c1Im};
    }
}
