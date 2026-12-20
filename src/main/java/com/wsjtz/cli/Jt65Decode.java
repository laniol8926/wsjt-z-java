package com.wsjtz.cli;

import com.wsjtz.jt65.Jt65BatchDecoder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone CLI driver for {@link Jt65BatchDecoder}, comparing this
 * project's JT65 decode against the real {@code jt9 -6}/{@code --jt65}
 * on the same ~52-second, 12000 Hz mono WAV file. Verification tool
 * only, not part of the ported application.
 *
 * <p>Usage: {@code jt65decode file1.wav [file2.wav ...]}
 */
public final class Jt65Decode {
    private Jt65Decode() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage: jt65decode file1.wav [file2.wav ...]");
            System.exit(2);
        }

        for (String arg : args) {
            Path path = Path.of(arg);
            double[] samples = WavReader.readAsDoubles(path);

            List<Jt65BatchDecoder.Decode> decodes =
                    Jt65BatchDecoder.decode(samples, samples.length, 1400, 1600);
            decodes.sort((a, b) -> Double.compare(a.freqHz, b.freqHz));

            if (args.length > 1) {
                System.out.println("# " + path.getFileName());
            }
            for (Jt65BatchDecoder.Decode d : decodes) {
                System.out.printf("%4.0f %5.1f %4.0f ~  %s%n", d.snr, d.dtSeconds, d.freqHz, d.message);
            }
            System.out.println("<DecodeFinished> " + decodes.size());
        }
    }
}
