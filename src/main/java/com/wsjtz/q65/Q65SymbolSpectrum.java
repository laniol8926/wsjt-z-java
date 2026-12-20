package com.wsjtz.q65;

import com.wsjtz.fft.Fft;

/**
 * Computes Q65's oversampled (NSTEP=8 time-steps per symbol) power
 * spectrum from the raw waveform, ported from {@code q65_symspec} in
 * {@code q65.f90}.
 *
 * <p>The original stores each window's {@code nsps} raw samples two at a
 * time via {@code c0(k)=cmplx(xx,yy)} and calls {@code four2a} with
 * {@code iform=0} ("real" input) -- despite appearances, this is a plain
 * real-to-complex FFT of the {@code nsps} samples in their original
 * order: {@code cmplx(xx,yy)} is just a storage convenience (a Fortran
 * COMPLEX's real and imaginary parts sit consecutively in memory, so
 * writing pairs this way is equivalent to writing the samples in a flat
 * real array), and {@code four2a}'s own real-to-complex path (confirmed
 * by reading {@code four2a.f90}: {@code iform=0} maps to {@code
 * sfftw_plan_dft_r2c_1d}) reads that memory back as {@code nsps} plain
 * reals. (Verified: matching a plain real-to-complex FFT of the window
 * against real {@code q65_symspec} output, confirming the complex
 * packing is not a pack-two-reals-as-one-complex-sample trick.) The
 * squared magnitude of bins 1..iz (1-indexed) becomes that time-step's
 * spectrum. Only odd 1-indexed time-steps are computed directly; even
 * ones are filled by linear interpolation between their neighbors (an
 * approximation the original makes to halve the FFT work, since
 * adjacent steps overlap heavily).
 */
final class Q65SymbolSpectrum {
    private Q65SymbolSpectrum() {}

    static final int NSTEP = 8;

    /**
     * @param iwave raw samples, length >= (jz-1)*istep + nsps
     * @param nsps samples per symbol at 12000 Sa/s
     * @param iz number of frequency bins to keep (1..iz, 1-indexed in the original)
     * @param jz number of time steps
     * @param nsmo smoothing passes requested by the caller; per the
     *     original, values &lt;=1 are treated as 0 (no smoothing) --
     *     true for every Q65 submode A-D, since {@code nsmo =
     *     floor(0.5*mode_q65^2)} clamped to >=1 never exceeds 1 until
     *     submode E
     * @return s1[iz][jz] (0-indexed; s1[i][j] is bin i+1, time step j+1 in
     *     the original's 1-indexing)
     */
    static float[][] compute(short[] iwave, int nsps, int iz, int jz, int istep, int nsmo) {
        float[][] s1 = new float[iz][jz];
        double fac = 1.0 / 32767.0;
        int effectiveSmo = nsmo <= 1 ? 0 : nsmo;

        for (int j = 1; j <= jz; j += 2) {
            int i1 = (j - 1) * istep;
            double[] window = new double[nsps];
            for (int i = 0; i < nsps; i++) {
                window[i] = fac * iwave[i1 + i];
            }

            double[][] spectrum = Fft.realForward(window);
            double[] re = spectrum[0];
            double[] im = spectrum[1];

            float[] col = new float[iz];
            for (int i = 1; i <= iz; i++) {
                col[i - 1] = (float) (re[i] * re[i] + im[i] * im[i]);
            }
            for (int s = 0; s < effectiveSmo; s++) {
                smo121(col);
            }
            for (int i = 0; i < iz; i++) {
                s1[i][j - 1] = col[i];
            }

            if (j >= 3) {
                for (int i = 0; i < iz; i++) {
                    s1[i][j - 2] = 0.5f * (s1[i][j - 3] + s1[i][j - 1]);
                }
            }
        }
        return s1;
    }

    /** Ported from {@code smo121.f90}: in-place triangular smoothing, endpoints unchanged. */
    private static void smo121(float[] x) {
        float x0 = x[0];
        for (int i = 1; i < x.length - 1; i++) {
            float x1 = x[i];
            x[i] = 0.5f * x[i] + 0.25f * (x0 + x[i + 1]);
            x0 = x1;
        }
    }
}
