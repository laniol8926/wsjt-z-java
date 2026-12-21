package com.wsjtz.ft8.decode;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Verifies {@link SpectrumBaseline} against a real golden vector captured
 * by compiling and running WSJT-Z's actual
 * {@code get_spectrum_baseline}/{@code baseline}/{@code polyfit}/
 * {@code determ}/{@code pctile}/{@code nuttal_window} with gfortran.
 */
class SpectrumBaselineTest {
    // baseline() fits a curve to a percentile-selected "lower envelope" of
    // points -- a discrete selection step that's inherently more sensitive
    // to float32-vs-double precision than a plain numeric computation (a
    // point right at the percentile threshold can flip in or out of the fit
    // on a tiny difference, nudging the whole curve slightly). 0.3 dB is
    // imperceptible for this value's actual purpose (approximate SNR
    // reporting, not decode correctness).
    private static final double TOLERANCE = 0.3;

    @Test
    void matchesTheRealImplementation() throws IOException {
        int nmax = 15 * 12000;
        double[] dd = new double[nmax];
        for (int i = 0; i < nmax; i++) {
            int k = i + 1;
            // Coefficients kept small enough that coefficient*nmax stays well
            // within single-precision's reliable range for sin/cos argument
            // reduction -- the real Fortran fixture this is verified against
            // computes dd in 32-bit float, and a term like sin(0.9*k) for k
            // up to 180000 has an argument around 162000 radians, well past
            // what float32 can accurately reduce mod 2*pi.
            dd[i] = Math.sin(0.0031 * k) + 0.6 * Math.cos(0.0067 * k) + 0.3 * Math.sin(0.0013 * k)
                    + 0.05 * Math.sin(0.0024 * k) * Math.sin(0.00017 * k);
        }

        double[] sbase = SpectrumBaseline.compute(dd, 200, 2900);

        List<Integer> expectedBins = new ArrayList<>();
        List<Double> expectedValues = new ArrayList<>();
        try (InputStream in = SpectrumBaselineTest.class.getResourceAsStream("/baseline_golden.txt")) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            for (String line : text.split("\n")) {
                if (line.startsWith("#") || line.isBlank()) {
                    continue;
                }
                String[] parts = line.trim().split("\\s+");
                expectedBins.add(Integer.parseInt(parts[0]));
                expectedValues.add(Double.parseDouble(parts[1]));
            }
        }

        for (int i = 0; i < expectedBins.size(); i++) {
            int bin = expectedBins.get(i); // 1-indexed, matches sbase's own 1-indexed-style layout
            double expected = expectedValues.get(i);
            assertEquals(expected, sbase[bin], TOLERANCE, "sbase[" + bin + "]");
        }
    }
}
