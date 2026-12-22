package com.wsjtz.ft8;

/**
 * Port of WSJT-Z's {@code lib/ft8/gen_ft8wave.f90}, real-waveform path only
 * ({@code icmplx=0} -- the actual audio-output path the real app uses to
 * key a Tx; the complex-IQ path exists in the original for internal signal
 * subtraction and has no caller here). Synthesizes the GFSK-modulated FT8
 * Tx waveform for a tone sequence.
 */
final class Ft8Wave {
    private Ft8Wave() {}

    /**
     * @param itone   79 channel tones (0-7)
     * @param nsps    samples per symbol (1920)
     * @param bt      Gaussian filter bandwidth-time product (2.0 for FT8)
     * @param fsample sample rate (Hz, 12000)
     * @param f0      carrier (audio) frequency (Hz)
     * @return real-valued mono wave, length {@code itone.length * nsps}
     *     (the dummy lead-in/lead-out symbols the original convolves
     *     against are absorbed into this via the extra dphi contributions
     *     below, not emitted as separate samples -- matching the
     *     original's {@code nwave = nsym*nsps} trimmed output).
     */
    static double[] synthesize(int[] itone, int nsps, double bt, double fsample, double f0) {
        int nsym = itone.length;
        double twopi = 2.0 * Math.PI;
        double dt = 1.0 / fsample;
        double hmod = 1.0;

        double[] pulse = new double[3 * nsps];
        for (int i = 1; i <= 3 * nsps; i++) {
            double tt = (i - 1.5 * nsps) / (double) nsps;
            pulse[i - 1] = GfskPulse.pulse(bt, tt);
        }

        double dphiPeak = twopi * hmod / nsps;
        int dphiLen = (nsym + 2) * nsps;
        double[] dphi = new double[dphiLen];
        for (int j = 0; j < nsym; j++) {
            int ib = j * nsps;
            for (int p = 0; p < 3 * nsps; p++) {
                dphi[ib + p] += dphiPeak * pulse[p] * itone[j];
            }
        }
        // Dummy symbols at beginning/end, tone equal to the 1st/last real symbol.
        for (int p = 0; p < 2 * nsps; p++) {
            dphi[p] += dphiPeak * itone[0] * pulse[nsps + p];
        }
        for (int p = 0; p < 2 * nsps; p++) {
            dphi[nsym * nsps + p] += dphiPeak * itone[nsym - 1] * pulse[p];
        }
        for (int k = 0; k < dphiLen; k++) {
            dphi[k] += twopi * f0 * dt;
        }

        int nwave = nsym * nsps;
        double[] wave = new double[nwave];
        double phi = 0.0;
        for (int j = nsps; j < nsps + nwave; j++) {
            wave[j - nsps] = Math.sin(phi);
            phi = (phi + dphi[j]) % twopi;
        }

        int nramp = (int) Math.round(nsps / 8.0);
        for (int i = 0; i < nramp; i++) {
            double ramp = (1.0 - Math.cos(twopi * i / (2.0 * nramp))) / 2.0;
            wave[i] *= ramp;
        }
        int k1 = nwave - nramp;
        for (int i = 0; i < nramp; i++) {
            double ramp = (1.0 + Math.cos(twopi * i / (2.0 * nramp))) / 2.0;
            wave[k1 + i] *= ramp;
        }

        return wave;
    }
}
