package com.wsjtz.cli;

import com.wsjtz.msk144.Msk144BatchDecoder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone CLI driver for {@link Msk144BatchDecoder}, comparing this
 * project's MSK144 decode against the real {@code jt9 --msk144} on the
 * same 12000 Hz mono WAV file. Verification tool only, not part of the
 * ported application.
 *
 * <p>Usage: {@code msk144decode file1.wav [file2.wav ...]}
 */
public final class Msk144Decode {
    private Msk144Decode() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage: msk144decode file1.wav [file2.wav ...]");
            System.exit(2);
        }

        for (String arg : args) {
            Path path = Path.of(arg);
            double[] samples = WavReader.readAsDoubles(path);

            List<Msk144BatchDecoder.Decode> decodes = Msk144BatchDecoder.decode(samples, 50, 1500);
            decodes.sort((a, b) -> Double.compare(a.freqHz, b.freqHz));

            if (args.length > 1) {
                System.out.println("# " + path.getFileName());
            }
            for (Msk144BatchDecoder.Decode d : decodes) {
                System.out.printf("%5.1f %4.0f ~  %s%n", d.dtSeconds, d.freqHz, d.message);
            }
            System.out.println("<DecodeFinished> " + decodes.size());
        }
    }
}
