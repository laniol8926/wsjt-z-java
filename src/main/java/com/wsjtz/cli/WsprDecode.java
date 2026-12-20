package com.wsjtz.cli;

import com.wsjtz.wspr.WsprBatchDecoder;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone CLI driver for {@link WsprBatchDecoder}, comparing this
 * project's WSPR decode against the real {@code wsprd} on the same
 * signal. Unlike every other mode's CLI here, this one reads a real
 * {@code .c2} file (wsprd's own format: a 14-byte filename, a 4-byte
 * {@code ntrmin}, an 8-byte dial frequency, then 45000 interleaved
 * complex (I,Q) float32 samples already downsampled to 375 Sa/s -- see
 * {@code readc2file} in {@code wsprd.c}) rather than a plain WAV file:
 * this project's own WSPR port starts from that same already-downsampled
 * {@code idat}/{@code qdat}, since wsprd's wav-to-iq front end
 * ({@code readwavfile}) is out of this port's scope. A real {@code .c2}
 * file is produced by running the real {@code wsprd -c} on a WAV file.
 *
 * <p>Usage: {@code wsprdecode file1.c2 [file2.c2 ...]}
 */
public final class WsprDecode {
    private static final int NPOINTS = 45000;

    private WsprDecode() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage: wsprdecode file1.c2 [file2.c2 ...]");
            System.exit(2);
        }

        for (String arg : args) {
            Path path = Path.of(arg);
            float[][] iq = readC2File(path);

            List<WsprBatchDecoder.Decode> decodes = WsprBatchDecoder.decode(iq[0], iq[1], NPOINTS);
            decodes.sort((a, b) -> Double.compare(a.freqHz, b.freqHz));

            if (args.length > 1) {
                System.out.println("# " + path.getFileName());
            }
            for (WsprBatchDecoder.Decode d : decodes) {
                System.out.printf("%8.1f ~  %s%n", d.freqHz, d.callLocPow);
            }
            System.out.println("<DecodeFinished> " + decodes.size());
        }
    }

    private static float[][] readC2File(Path path) throws IOException {
        byte[] bytes;
        try (InputStream in = Files.newInputStream(path)) {
            bytes = in.readAllBytes();
        }
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);

        int headerSize = 14 + 4 + 8; // filename(14) + ntrmin(int) + dial freq(double)
        if (bytes.length < headerSize + 2 * NPOINTS * 4) {
            throw new IOException(path + ": too short to be a wsprd .c2 file");
        }

        float[] idat = new float[NPOINTS];
        float[] qdat = new float[NPOINTS];
        for (int i = 0; i < NPOINTS; i++) {
            idat[i] = buf.getFloat(headerSize + (2 * i) * 4);
            qdat[i] = -buf.getFloat(headerSize + (2 * i + 1) * 4); // wsprd's own Q-negation
        }
        return new float[][] {idat, qdat};
    }
}
