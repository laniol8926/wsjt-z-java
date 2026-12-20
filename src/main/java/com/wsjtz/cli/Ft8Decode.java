package com.wsjtz.cli;

import com.wsjtz.ft8.decode.Ft8BatchDecoder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone CLI driver for {@link Ft8BatchDecoder}, for comparing this
 * project's FT8 decode against the real WSJT-Z/WSJT-X {@code jt9 -8}
 * binary on the same 15-second, 12000 Hz mono WAV file. Not part of the
 * ported application itself (no real WSJT-Z source file corresponds to
 * this) -- a verification tool only, printing one line per decode in a
 * format deliberately close to {@code jt9}'s own stdout line
 * ({@code <snr> <dt> <freq> ~ <message>}) for easy side-by-side diffing.
 *
 * <p>Usage: {@code ft8decode file1.wav [file2.wav ...]}
 */
public final class Ft8Decode {
    private Ft8Decode() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage: ft8decode file1.wav [file2.wav ...]");
            System.exit(2);
        }

        for (String arg : args) {
            Path path = Path.of(arg);
            double[] samples = WavReader.readAsDoubles(path);

            List<Ft8BatchDecoder.Decode> decodes = Ft8BatchDecoder.decode(samples, 100, 3000, 1.3, 1500, 100);
            decodes.sort((a, b) -> Double.compare(a.freqHz, b.freqHz));

            if (args.length > 1) {
                System.out.println("# " + path.getFileName());
            }
            for (Ft8BatchDecoder.Decode d : decodes) {
                System.out.printf(
                        "%4.0f %4.1f %4.0f ~  %s%n", d.snr, d.dtSeconds, d.freqHz, d.message);
            }
            System.out.println("<DecodeFinished> " + decodes.size());
        }
    }
}
