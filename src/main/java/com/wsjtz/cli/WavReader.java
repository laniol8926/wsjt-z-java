package com.wsjtz.cli;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Shared standard 16-bit PCM mono WAV reader for every mode's decode CLI,
 * at the real PCM int16 scale ({@code -32768..32767}) -- the same
 * convention every mode's own BatchDecoderTest uses, matching how real
 * WSJT-Z/jt9 reads samples (no normalization to {@code -1..1}). Parses
 * RIFF chunks properly (rather than assuming a fixed 44-byte header) so
 * it tolerates extra chunks some WAV writers add.
 */
public final class WavReader {
    private WavReader() {}

    public static double[] readAsDoubles(Path path) throws IOException {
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
