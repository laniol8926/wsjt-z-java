package com.wsjtz.cli;

import com.wsjtz.ft4.Ft4BatchDecoder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone CLI driver for {@link Ft4BatchDecoder}, comparing this
 * project's FT4 decode against the real {@code jt9 -5}/{@code --ft4} on
 * the same 7.5-second, 12000 Hz mono WAV file. Verification tool only,
 * not part of the ported application.
 *
 * <p>Usage: {@code ft4decode file1.wav [file2.wav ...]}
 */
public final class Ft4Decode {
    private Ft4Decode() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage: ft4decode file1.wav [file2.wav ...]");
            System.exit(2);
        }

        for (String arg : args) {
            Path path = Path.of(arg);
            double[] samples = WavReader.readAsDoubles(path);

            List<Ft4BatchDecoder.Decode> decodes = Ft4BatchDecoder.decode(samples, 300, 3000, 1.2, 1500, 100);
            decodes.sort((a, b) -> Double.compare(a.freqHz, b.freqHz));

            if (args.length > 1) {
                System.out.println("# " + path.getFileName());
            }
            for (Ft4BatchDecoder.Decode d : decodes) {
                System.out.printf("%4d %4.0f ~  %s%n", d.nSnr, d.freqHz, d.message);
            }
            System.out.println("<DecodeFinished> " + decodes.size());
        }
    }
}
