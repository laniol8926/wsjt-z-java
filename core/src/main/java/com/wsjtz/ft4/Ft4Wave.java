package com.wsjtz.ft4;

/**
 * Port of WSJT-Z's {@code lib/ft4/gen_ft4wave.f90} (complex-waveform path
 * only, {@code icmplx=1} -- the real-waveform path has no caller in this
 * project's scope): synthesizes the GFSK-modulated complex reference
 * waveform for a tone sequence, needed by {@link SubtractFt4} to correlate
 * against and subtract a decoded signal. Reuses {@link GfskPulse} for the
 * smoothed frequency-deviation pulse table.
 */
final class Ft4Wave {
    private Ft4Wave() {}

    /**
     * @param itone   103 channel tones (0-3)
     * @param nsps    samples per symbol (576)
     * @param fsample sample rate (Hz)
     * @param f0      carrier frequency (Hz)
     * @return {re[], im[]}, each of length {@code (itone.length + 2) * nsps}
     */
    static double[][] genFt4Wave(int[] itone, int nsps, double fsample, double f0) {
        int nsym = itone.length;
        int nwave = (nsym + 2) * nsps;
        double twopi = 2.0 * Math.PI;
        double dt = 1.0 / fsample;
        double hmod = 1.0;

        double[] pulse = new double[3 * nsps];
        for (int i = 1; i <= 3 * nsps; i++) {
            double tt = (i - 1.5 * nsps) / (double) nsps;
            pulse[i - 1] = GfskPulse.pulse(1.0, tt);
        }

        double dphiPeak = twopi * hmod / nsps;
        double[] dphi = new double[nwave];
        for (int j = 0; j < nsym; j++) {
            int ib = j * nsps;
            for (int p = 0; p < 3 * nsps; p++) {
                dphi[ib + p] += dphiPeak * pulse[p] * itone[j];
            }
        }
        for (int k = 0; k < nwave; k++) {
            dphi[k] += twopi * f0 * dt;
        }

        double[] re = new double[nwave];
        double[] im = new double[nwave];
        double phi = 0.0;
        for (int j = 0; j < nwave; j++) {
            re[j] = Math.cos(phi);
            im[j] = Math.sin(phi);
            phi = (phi + dphi[j]) % twopi;
        }

        for (int i = 0; i < nsps; i++) {
            double ramp = (1.0 - Math.cos(twopi * i / (2.0 * nsps))) / 2.0;
            re[i] *= ramp;
            im[i] *= ramp;
        }
        int k1 = (nsym + 1) * nsps;
        for (int i = 0; i < nsps; i++) {
            double ramp = (1.0 + Math.cos(twopi * i / (2.0 * nsps))) / 2.0;
            re[k1 + i] *= ramp;
            im[k1 + i] *= ramp;
        }

        return new double[][] {re, im};
    }
}
