package com.wsjtz.fft;

/**
 * A general-purpose complex FFT, written from scratch (not a port of any
 * single Fortran file -- WSJT-Z's {@code four2a.f90} is a thin wrapper
 * around the FFTW C library, not an algorithm). Used in place of FFTW for
 * this Java port, verified against real FFTW output (via {@code four2a}
 * compiled and run with gfortran) for every size this project actually
 * needs.
 *
 * <p>Implementation: an iterative radix-2 Cooley-Tukey FFT for
 * power-of-two lengths, wrapped in Bluestein's algorithm (the chirp
 * z-transform) for arbitrary lengths -- the sizes this project needs
 * (3840, 192000, 3200) are not powers of two.
 *
 * <p>Matches FFTW's (and so {@code four2a}'s) own convention exactly:
 * {@link #forward} uses {@code exp(-2*pi*i*k*n/N)} and {@link #inverse}
 * uses {@code exp(+2*pi*i*k*n/N)}, and neither normalizes by {@code N} --
 * every real caller in this codebase applies its own scale factor
 * afterward, same as the original Fortran does.
 */
public final class Fft {
    private Fft() {}

    /** In-place forward complex-to-complex transform. */
    public static void forward(double[] re, double[] im) {
        transform(re, im, -1);
    }

    /** In-place inverse complex-to-complex transform (unnormalized). */
    public static void inverse(double[] re, double[] im) {
        transform(re, im, 1);
    }

    /**
     * Forward transform of a real-valued signal, returning only the first
     * {@code n/2 + 1} complex bins (the rest is the conjugate-symmetric
     * mirror of a real input's spectrum, same convention as {@code four2a}'s
     * {@code iform=0} real-to-complex mode).
     */
    public static double[][] realForward(double[] x) {
        int n = x.length;
        double[] re = x.clone();
        double[] im = new double[n];
        forward(re, im);
        int half = n / 2 + 1;
        double[] outRe = new double[half];
        double[] outIm = new double[half];
        System.arraycopy(re, 0, outRe, 0, half);
        System.arraycopy(im, 0, outIm, 0, half);
        return new double[][] {outRe, outIm};
    }

    private static void transform(double[] re, double[] im, int sign) {
        int n = re.length;
        if (n == 0) {
            return;
        }
        if ((n & (n - 1)) == 0) {
            transformPow2(re, im, sign);
        } else {
            transformBluestein(re, im, sign);
        }
    }

    /** Standard iterative radix-2 Cooley-Tukey, in place. */
    private static void transformPow2(double[] re, double[] im, int sign) {
        int n = re.length;
        int bits = Integer.numberOfTrailingZeros(n);
        for (int i = 0; i < n; i++) {
            int j = Integer.reverse(i) >>> (32 - bits);
            if (j > i) {
                double tr = re[i];
                re[i] = re[j];
                re[j] = tr;
                double ti = im[i];
                im[i] = im[j];
                im[j] = ti;
            }
        }
        for (int size = 2; size <= n; size *= 2) {
            int half = size / 2;
            double angleStep = sign * 2 * Math.PI / size;
            for (int start = 0; start < n; start += size) {
                for (int k = 0; k < half; k++) {
                    double angle = angleStep * k;
                    double wr = Math.cos(angle);
                    double wi = Math.sin(angle);
                    int i0 = start + k;
                    int i1 = i0 + half;
                    double tr = re[i1] * wr - im[i1] * wi;
                    double ti = re[i1] * wi + im[i1] * wr;
                    re[i1] = re[i0] - tr;
                    im[i1] = im[i0] - ti;
                    re[i0] += tr;
                    im[i0] += ti;
                }
            }
        }
    }

    /**
     * Bluestein's algorithm (chirp z-transform): expresses an arbitrary-length
     * DFT as a linear convolution, computed via a power-of-two FFT. Derivation
     * uses {@code k*n = (k^2 + n^2 - (k-n)^2) / 2} to turn the DFT's
     * {@code exp(sign*2*pi*i*k*n/N)} kernel into a product of a per-index
     * "chirp" factor and a convolution kernel depending only on {@code k-n}.
     */
    private static void transformBluestein(double[] re, double[] im, int sign) {
        int n = re.length;
        int m = 1;
        while (m < 2 * n - 1) {
            m *= 2;
        }

        double[] chirpRe = new double[n];
        double[] chirpIm = new double[n];
        for (int i = 0; i < n; i++) {
            long j = (long) i * i % (2L * n);
            double angle = sign * Math.PI * j / n;
            chirpRe[i] = Math.cos(angle);
            chirpIm[i] = Math.sin(angle);
        }

        double[] aRe = new double[m];
        double[] aIm = new double[m];
        for (int i = 0; i < n; i++) {
            aRe[i] = re[i] * chirpRe[i] - im[i] * chirpIm[i];
            aIm[i] = re[i] * chirpIm[i] + im[i] * chirpRe[i];
        }

        double[] bRe = new double[m];
        double[] bIm = new double[m];
        bRe[0] = chirpRe[0];
        bIm[0] = -chirpIm[0];
        for (int i = 1; i < n; i++) {
            bRe[i] = chirpRe[i];
            bIm[i] = -chirpIm[i];
            bRe[m - i] = chirpRe[i];
            bIm[m - i] = -chirpIm[i];
        }

        transformPow2(aRe, aIm, -1);
        transformPow2(bRe, bIm, -1);
        for (int i = 0; i < m; i++) {
            double tr = aRe[i] * bRe[i] - aIm[i] * bIm[i];
            double ti = aRe[i] * bIm[i] + aIm[i] * bRe[i];
            aRe[i] = tr;
            aIm[i] = ti;
        }
        transformPow2(aRe, aIm, 1);
        for (int i = 0; i < m; i++) {
            aRe[i] /= m;
            aIm[i] /= m;
        }

        for (int k = 0; k < n; k++) {
            re[k] = chirpRe[k] * aRe[k] - chirpIm[k] * aIm[k];
            im[k] = chirpRe[k] * aIm[k] + chirpIm[k] * aRe[k];
        }
    }
}
