package com.wsjtz.cli;

import com.wsjtz.fst4w.Fst4wBatchDecoder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone CLI driver for {@link Fst4wBatchDecoder}, comparing this
 * project's FST4W decode against the real {@code jt9 -W}/{@code --fst4w}
 * on the same 15-second (this port's scoped {@code ntrperiod=15}),
 * 12000 Hz mono WAV file. Verification tool only, not part of the
 * ported application.
 *
 * <p>Usage: {@code fst4wdecode file1.wav [file2.wav ...]}
 */
public final class Fst4wDecode {
    private Fst4wDecode() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage: fst4wdecode file1.wav [file2.wav ...]");
            System.exit(2);
        }

        for (String arg : args) {
            Path path = Path.of(arg);
            double[] samples = WavReader.readAsDoubles(path);

            List<Fst4wBatchDecoder.Decode> decodes = Fst4wBatchDecoder.decode(samples, 1500, 300);
            decodes.sort((a, b) -> Double.compare(a.freqHz, b.freqHz));

            if (args.length > 1) {
                System.out.println("# " + path.getFileName());
            }
            for (Fst4wBatchDecoder.Decode d : decodes) {
                System.out.printf("%4.0f %5.1f %4.0f ~  %s%n", d.snrDb, d.dtSeconds, d.freqHz, d.message);
            }
            System.out.println("<DecodeFinished> " + decodes.size());
        }
    }
}
