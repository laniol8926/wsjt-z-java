package com.wsjtz.cli;

import com.wsjtz.ft8.decode.Ft8BatchDecoder;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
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
            double[] samples = readWavAsDoubles(path);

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

    /**
     * Reads a standard 16-bit PCM mono WAV file into a double array at
     * the real PCM int16 scale ({@code -32768..32767}), the same
     * convention {@code Ft8BatchDecoder}'s own tests use -- real
     * WSJT-Z/jt9 reads samples the same way, no normalization to
     * {@code -1..1}.
     */
    static double[] readWavAsDoubles(Path path) throws IOException {
        byte[] bytes;
        try (InputStream in = Files.newInputStream(path)) {
            bytes = in.readAllBytes();
        }
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);

        if (bytes.length < 12 || buf.getInt(0) != 0x46464952 /* "RIFF" */) {
            throw new IOException(path + " is not a RIFF/WAV file");
        }

        int dataOffset = -1;
        int dataLength = -1;
        int pos = 12; // past "RIFF" + size(4) + "WAVE"
        while (pos + 8 <= bytes.length) {
            int chunkId = buf.getInt(pos);
            int chunkSize = buf.getInt(pos + 4);
            if (chunkId == 0x61746164 /* "data" */) {
                dataOffset = pos + 8;
                dataLength = chunkSize;
                break;
            }
            pos += 8 + chunkSize + (chunkSize & 1); // chunks are word-aligned
        }
        if (dataOffset < 0) {
            throw new IOException(path + ": no \"data\" chunk found");
        }

        int n = Math.min(dataLength, bytes.length - dataOffset) / 2;
        double[] samples = new double[n];
        for (int i = 0; i < n; i++) {
            samples[i] = buf.getShort(dataOffset + i * 2);
        }
        return samples;
    }
}
