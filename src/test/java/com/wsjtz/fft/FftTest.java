package com.wsjtz.fft;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Verifies the hand-rolled {@link Fft} against real golden vectors captured
 * by compiling and running WSJT-Z's actual {@code four2a.f90} (a thin
 * wrapper around the real FFTW C library) via gfortran, for every FFT size
 * and direction this project actually uses: a 32-point complex forward
 * transform (per-symbol demodulation), a 3840-point real-to-complex
 * forward transform (symbol-rate spectra), a 192000-point real-to-complex
 * forward transform (downsampling), and a 3200-point complex inverse
 * transform (downsampling).
 */
class FftTest {
    private static final double TOLERANCE = 1e-2; // FFTW uses single precision

    private static final Map<String, List<double[]>> SECTIONS = readFixture();

    @Test
    void complexForwardSize32MatchesFftw() {
        assertMatches("c2c forward size=32", vals -> {
            double[] re = new double[32];
            double[] im = new double[32];
            for (int i = 0; i < 32; i++) {
                re[i] = Math.sin(0.37 * (i + 1)) + 0.5 * Math.cos(1.3 * (i + 1));
                im[i] = Math.cos(0.21 * (i + 1)) - 0.3 * Math.sin(0.9 * (i + 1));
            }
            Fft.forward(re, im);
            return pairUp(re, im);
        });
    }

    @Test
    void realForwardSize3840MatchesFftw() {
        assertMatches("r2c forward size=3840", vals -> {
            double[] x = new double[3840];
            for (int i = 0; i < 3840; i++) {
                int k = i + 1;
                x[i] = Math.sin(0.017 * k) + 0.3 * Math.cos(0.11 * k) - 0.1 * Math.sin(0.003 * k * k);
            }
            double[][] result = Fft.realForward(x);
            return pairUp(result[0], result[1]);
        });
    }

    @Test
    void realForwardSize192000MatchesFftwAtRepresentativeBins() {
        double[] x = new double[192000];
        for (int i = 0; i < 192000; i++) {
            int k = i + 1;
            x[i] = Math.sin(0.017 * k) + 0.3 * Math.cos(0.11 * k)
                    - 0.2 * Math.sin(0.0031 * k) + 0.15 * Math.cos(0.0053 * k);
        }
        double[][] result = Fft.realForward(x);

        List<double[]> expected = SECTIONS.get("r2c forward size=192000");
        int[] indices = representativeIndices192000();
        for (int i = 0; i < indices.length; i++) {
            int bin = indices[i];
            double[] exp = expected.get(i);
            assertEquals(exp[0], result[0][bin], TOLERANCE, "re at bin " + bin);
            assertEquals(exp[1], result[1][bin], TOLERANCE, "im at bin " + bin);
        }
    }

    @Test
    void complexInverseSize3200MatchesFftwAtRepresentativeIndices() {
        double[] re = new double[3200];
        double[] im = new double[3200];
        for (int i = 0; i < 3200; i++) {
            int k = i + 1;
            re[i] = Math.sin(0.013 * k) + 0.2 * Math.cos(0.07 * k);
            im[i] = Math.cos(0.011 * k) - 0.4 * Math.sin(0.05 * k);
        }
        Fft.inverse(re, im);

        List<double[]> expected = SECTIONS.get("c2c inverse size=3200");
        int[] indices = representativeIndices3200();
        for (int i = 0; i < indices.length; i++) {
            int idx = indices[i];
            double[] exp = expected.get(i);
            assertEquals(exp[0], re[idx], TOLERANCE, "re at index " + idx);
            assertEquals(exp[1], im[idx], TOLERANCE, "im at index " + idx);
        }
    }

    private static int[] representativeIndices192000() {
        int[] indices = new int[60];
        int p = 0;
        for (int i = 0; i < 20; i++) indices[p++] = i;
        for (int i = 48000; i < 48020; i++) indices[p++] = i;
        for (int i = 95981; i < 96001; i++) indices[p++] = i;
        return indices;
    }

    private static int[] representativeIndices3200() {
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < 20; i++) indices.add(i); // Fortran 1..20 -> Java 0..19
        for (int i = 1589; i < 1610; i++) indices.add(i); // Fortran 1590..1610
        for (int i = 3180; i < 3200; i++) indices.add(i); // Fortran 3181..3200
        int[] result = new int[indices.size()];
        for (int i = 0; i < result.length; i++) result[i] = indices.get(i);
        return result;
    }

    private interface Computation {
        List<double[]> compute(List<double[]> fixtureValues);
    }

    private static void assertMatches(String section, Computation computation) {
        List<double[]> expected = SECTIONS.get(section);
        List<double[]> actual = computation.compute(expected);
        assertEquals(expected.size(), actual.size(), section + ": length");
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(expected.get(i)[0], actual.get(i)[0], TOLERANCE, section + " re[" + i + "]");
            assertEquals(expected.get(i)[1], actual.get(i)[1], TOLERANCE, section + " im[" + i + "]");
        }
    }

    private static List<double[]> pairUp(double[] re, double[] im) {
        List<double[]> result = new ArrayList<>();
        for (int i = 0; i < re.length; i++) {
            result.add(new double[] {re[i], im[i]});
        }
        return result;
    }

    private static Map<String, List<double[]>> readFixture() {
        Map<String, List<double[]>> sections = new HashMap<>();
        List<String> lines;
        try (InputStream in = FftTest.class.getResourceAsStream("/fft_golden.txt")) {
            if (in == null) {
                throw new IllegalStateException("missing test resource fft_golden.txt");
            }
            lines = List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        String current = null;
        List<double[]> values = null;
        for (String line : lines) {
            if (line.startsWith("### ")) {
                if (current != null) {
                    sections.put(current, values);
                }
                current = line.substring(4).trim();
                values = new ArrayList<>();
            } else if (!line.isBlank()) {
                String[] parts = line.trim().split("\\s+");
                double re = Double.parseDouble(parts[0]);
                double im = Double.parseDouble(parts[1]);
                values.add(new double[] {re, im});
            }
        }
        if (current != null) {
            sections.put(current, values);
        }
        return sections;
    }
}
