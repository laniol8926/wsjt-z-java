package com.wsjtz.ft2;

import com.wsjtz.fft.Fft;

/**
 * Downconverts and downsamples from 12000 Sa/s to 750 Sa/s (NMAX/16),
 * centered on the candidate frequency, ported from {@code
 * ft2_downsample} in {@code ft2_decode.f90}: a real-to-complex FFT of
 * the whole buffer, a Gaussian-windowed frequency-domain extraction
 * around the candidate bin, then an inverse complex FFT back to the
 * (now much shorter) time domain.
 */
final class Ft2Downsample {
    private Ft2Downsample() {}

    private static final double BW = 4.0 * 75; // 300 Hz

    /** @return c[0..NMAX/16-1], the downconverted/downsampled complex signal */
    static double[][] downsample(short[] iwave, double f0) {
        int nmax = Ft2Params.NMAX;
        int nfft2 = nmax / Ft2Params.NDOWN;
        double df = 12000.0 / nmax;

        double[] x = new double[nmax];
        for (int i = 0; i < nmax; i++) {
            x[i] = iwave[i];
        }
        double[][] spectrum = Fft.realForward(x);
        double[] cxRe = spectrum[0];
        double[] cxIm = spectrum[1];

        int i0 = (int) Math.round(f0 / df);

        // i0 is always well above NFFT2/2 for every candidate frequency in
        // this phase's search band (>=375 Hz, so i0 >= 375/df ~ 938 >
        // NFFT2/2 ~ 937), so i0-i never goes negative and both cx(i0+i)
        // and cx(i0-i) are plain positive-frequency bins -- no
        // negative-frequency mirroring is needed here.
        double[] c1Re = new double[nfft2];
        double[] c1Im = new double[nfft2];
        c1Re[0] = cxRe[i0];
        c1Im[0] = cxIm[i0];
        for (int i = 1; i <= nfft2 / 2; i++) {
            double arg = (i - 1) * df / BW;
            double win = Math.exp(-arg * arg);
            c1Re[i] = cxRe[i0 + i] * win;
            c1Im[i] = cxIm[i0 + i] * win;
            c1Re[nfft2 - i] = cxRe[i0 - i] * win;
            c1Im[nfft2 - i] = cxIm[i0 - i] * win;
        }

        double scale = 1.0 / nfft2;
        for (int i = 0; i < nfft2; i++) {
            c1Re[i] *= scale;
            c1Im[i] *= scale;
        }

        Fft.inverse(c1Re, c1Im);

        int outLen = nmax / 16;
        double[] outRe = new double[outLen];
        double[] outIm = new double[outLen];
        System.arraycopy(c1Re, 0, outRe, 0, outLen);
        System.arraycopy(c1Im, 0, outIm, 0, outLen);
        return new double[][] {outRe, outIm};
    }
}
