package com.wsjtz.cli;

import com.wsjtz.q65.Q65BatchDecoder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone CLI driver for {@link Q65BatchDecoder}, comparing this
 * project's Q65 decode against the real {@code jt9 -3}/{@code --q65}
 * on the same 12000 Hz mono WAV file. Verification tool only, not part
 * of the ported application.
 *
 * <p>Usage: {@code q65decode file1.wav [file2.wav ...]}
 */
public final class Q65Decode {
    private Q65Decode() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage: q65decode file1.wav [file2.wav ...]");
            System.exit(2);
        }

        for (String arg : args) {
            Path path = Path.of(arg);
            double[] samples = WavReader.readAsDoubles(path);

            List<Q65BatchDecoder.Decode> decodes = Q65BatchDecoder.decode(samples, 60, 0, 1500, 100);
            decodes.sort((a, b) -> Double.compare(a.freqHz, b.freqHz));

            if (args.length > 1) {
                System.out.println("# " + path.getFileName());
            }
            for (Q65BatchDecoder.Decode d : decodes) {
                System.out.printf("%4.0f %5.1f %4.0f ~  %s%n", d.snrDb, d.dtSeconds, d.freqHz, d.message);
            }
            System.out.println("<DecodeFinished> " + decodes.size());
        }
    }
}
