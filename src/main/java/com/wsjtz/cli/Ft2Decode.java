package com.wsjtz.cli;

import com.wsjtz.ft2.Ft2BatchDecoder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone CLI driver for {@link Ft2BatchDecoder}, comparing this
 * project's FT2 decode against the real {@code jt9 -2}/{@code --ft2}
 * on the same 12000 Hz mono WAV file. Verification tool only, not part
 * of the ported application.
 *
 * <p>Usage: {@code ft2decode file1.wav [file2.wav ...]}
 */
public final class Ft2Decode {
    private Ft2Decode() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage: ft2decode file1.wav [file2.wav ...]");
            System.exit(2);
        }

        for (String arg : args) {
            Path path = Path.of(arg);
            double[] samples = WavReader.readAsDoubles(path);

            List<Ft2BatchDecoder.Decode> decodes = Ft2BatchDecoder.decode(samples);
            decodes.sort((a, b) -> Double.compare(a.freqHz, b.freqHz));

            if (args.length > 1) {
                System.out.println("# " + path.getFileName());
            }
            for (Ft2BatchDecoder.Decode d : decodes) {
                System.out.printf("%4.0f %5.1f %4.0f ~  %s%n", d.snrDb, d.dtSeconds, d.freqHz, d.message);
            }
            System.out.println("<DecodeFinished> " + decodes.size());
        }
    }
}
