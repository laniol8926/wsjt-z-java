package com.wsjtz.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercises {@link SlotWavWatcher} end to end without needing zbitxd
 * running: drops a real, already-verified "K1ABC W9XYZ EN37" FT8 signal
 * (the same float32 buffer {@code Ft8BatchDecoderTest} uses, from
 * {@code /sync8_signal.bin}) into a temp directory under zbitxd's real
 * slot-WAV filename convention, and confirms the watcher finds it,
 * decodes it, and never reprocesses the same filename again.
 *
 * <p>Decoding happens on a background pool (see {@link SlotWavWatcher}'s
 * own class comment on why), so these tests call {@code awaitQuiescence}
 * after each {@code pollOnce()} -- and, since a real full-band FT8 decode
 * measures ~25s on this hardware (same class of machine {@code
 * jt9_bridge.py} measured 15-40s real {@code jt9} runs on), with a
 * generous timeout rather than a tight one.
 */
class SlotWavWatcherTest {
    private static final long DECODE_TIMEOUT_MILLIS = 90_000;

    @Test
    void decodesANewSlotWavAndNeverReprocessesIt(@TempDir Path dir) throws IOException, InterruptedException {
        writeSlotWav(dir, "zbitxd_jt9_slot_0_123456_FT8.wav", readFloatSignal("/sync8_signal.bin"));

        List<SlotDecode> decodes = new ArrayList<>();
        SlotWavWatcher watcher = new SlotWavWatcher(dir, decodes::add);
        try {
            watcher.pollOnce();
            watcher.awaitQuiescence(DECODE_TIMEOUT_MILLIS);

            assertEquals(1, decodes.stream().filter(d -> d.message.equals("K1ABC W9XYZ EN37")).count(),
                    "expected the planted message among: " + decodes.stream().map(d -> d.message).toList());
            SlotDecode found =
                    decodes.stream().filter(d -> d.message.equals("K1ABC W9XYZ EN37")).findFirst().get();
            assertEquals("123456", found.hhmmss);
            assertEquals("FT8", found.mode);

            int countAfterFirstPoll = decodes.size();
            watcher.pollOnce();
            watcher.awaitQuiescence(DECODE_TIMEOUT_MILLIS);
            assertEquals(countAfterFirstPoll, decodes.size(), "same filename must not be decoded twice");
        } finally {
            watcher.shutdown();
        }
    }

    @Test
    void ignoresFilesNotMatchingTheZbitxdNamingConvention(@TempDir Path dir) throws IOException, InterruptedException {
        writeSlotWav(dir, "not_a_zbitxd_slot.wav", readFloatSignal("/sync8_signal.bin"));

        List<SlotDecode> decodes = new ArrayList<>();
        SlotWavWatcher watcher = new SlotWavWatcher(dir, decodes::add);
        try {
            watcher.pollOnce();
            watcher.awaitQuiescence(DECODE_TIMEOUT_MILLIS);
            assertTrue(decodes.isEmpty());
        } finally {
            watcher.shutdown();
        }
    }

    private static double[] readFloatSignal(String resource) throws IOException {
        byte[] bytes;
        try (InputStream in = SlotWavWatcherTest.class.getResourceAsStream(resource)) {
            bytes = in.readAllBytes();
        }
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int n = bytes.length / 4;
        double[] dd = new double[n];
        for (int i = 0; i < n; i++) {
            dd[i] = buf.getFloat(i * 4);
        }
        return dd;
    }

    /** Writes a minimal valid 12000 Hz mono 16-bit PCM WAV, matching what zbitxd really dumps. */
    private static void writeSlotWav(Path dir, String filename, double[] samples) throws IOException {
        int dataLen = samples.length * 2;
        ByteBuffer buf = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(0x46464952); // "RIFF"
        buf.putInt(36 + dataLen);
        buf.putInt(0x45564157); // "WAVE"
        buf.putInt(0x20746d66); // "fmt "
        buf.putInt(16);
        buf.putShort((short) 1); // PCM
        buf.putShort((short) 1); // mono
        buf.putInt(12000);
        buf.putInt(12000 * 2);
        buf.putShort((short) 2);
        buf.putShort((short) 16);
        buf.putInt(0x61746164); // "data"
        buf.putInt(dataLen);
        for (double s : samples) {
            buf.putShort((short) Math.round(s));
        }
        Files.write(dir.resolve(filename), buf.array());
    }
}
