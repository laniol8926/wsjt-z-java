package com.wsjtz.cli;

import com.wsjtz.fst4.Fst4BatchDecoder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone CLI driver for {@link Fst4BatchDecoder}, comparing this
 * project's FST4 decode against the real {@code jt9 -7}/{@code --fst4}
 * on the same 15-second (this port's scoped {@code ntrperiod=15}),
 * 12000 Hz mono WAV file. Verification tool only, not part of the
 * ported application.
 *
 * <p>Usage: {@code fst4decode file1.wav [file2.wav ...]}
 */
public final class Fst4Decode {
    private Fst4Decode() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage: fst4decode file1.wav [file2.wav ...]");
            System.exit(2);
        }

        for (String arg : args) {
            Path path = Path.of(arg);
            double[] samples = WavReader.readAsDoubles(path);

            List<Fst4BatchDecoder.Decode> decodes = Fst4BatchDecoder.decode(samples, 1500, 300);
            decodes.sort((a, b) -> Double.compare(a.freqHz, b.freqHz));

            if (args.length > 1) {
                System.out.println("# " + path.getFileName());
            }
            for (Fst4BatchDecoder.Decode d : decodes) {
                System.out.printf("%4.0f %5.1f %4.0f ~  %s%n", d.snrDb, d.dtSeconds, d.freqHz, d.message);
            }
            System.out.println("<DecodeFinished> " + decodes.size());
        }
    }
}
