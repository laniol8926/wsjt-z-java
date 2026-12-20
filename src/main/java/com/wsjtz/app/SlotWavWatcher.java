package com.wsjtz.app;

import com.wsjtz.cli.WavReader;
import com.wsjtz.ft4.Ft4BatchDecoder;
import com.wsjtz.ft8.decode.Ft8BatchDecoder;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Polls a directory for zbitxd's per-slot WAV dumps
 * ({@code zbitxd_jt9_slot_<toggle>_<HHMMSS>_<FT4|FT8>.wav}, confirmed
 * directly from {@code strings /usr/local/bin/zbitxd}: the format string
 * is {@code /tmp/zbitxd_jt9_slot_%d_%02d%02d%02d_%s.wav}) and decodes
 * each one in-process as it appears.
 *
 * <p>Measured directly on this hardware (the Quadra SBC), a single
 * full-band FT8 decode via this same code path (the {@code ft8decode}
 * CLI on an identical WAV) takes ~25s real time -- comparable to the
 * real Fortran {@code jt9}'s own measured 15-40s on the same class of
 * hardware (see {@code jt9_bridge.py}'s own comments), not the
 * near-instant case an earlier draft of this class assumed. So, exactly
 * like that script, new files are decoded on a small bounded thread
 * pool rather than synchronously in {@link #pollOnce()} -- otherwise a
 * single slow decode would stall discovery of every later slot, falling
 * permanently behind on a busy band.
 *
 * <p>Never deletes or renames the WAV itself: zbitxd's existing
 * {@code jt9_bridge.py} (or zbitxd itself) owns that file and is expected
 * to still be reading/deleting it independently -- this watcher is purely
 * an additional reader. A file open for reading is safe to read even if
 * another process unlinks it concurrently on Linux.
 */
public final class SlotWavWatcher {
    private static final Pattern FILENAME_PATTERN =
            Pattern.compile("zbitxd_jt9_slot_(\\d+)_(\\d{2})(\\d{2})(\\d{2})_(FT4|FT8)\\.wav");

    // Dedup memory bound, not a processing queue -- mirrors the spirit of
    // jt9_bridge.py's own MAX_PENDING_FILES backlog cap, just sized for
    // "don't grow forever" rather than "don't fall behind".
    private static final int MAX_SEEN = 2000;

    private final Path watchDir;
    private final Consumer<SlotDecode> listener;
    private final Set<String> seen = new LinkedHashSet<>();
    private final ExecutorService pool;
    private final AtomicInteger active = new AtomicInteger();

    public SlotWavWatcher(Path watchDir, Consumer<SlotDecode> listener) {
        this(watchDir, listener, Math.max(1, Runtime.getRuntime().availableProcessors() - 1));
    }

    /** @param maxConcurrentDecodes leaves headroom for zbitxd's own always-on native decode thread, same reasoning as jt9_bridge.py's MAX_CONCURRENT_JT9. */
    public SlotWavWatcher(Path watchDir, Consumer<SlotDecode> listener, int maxConcurrentDecodes) {
        this.watchDir = watchDir;
        this.listener = listener;
        this.pool = Executors.newFixedThreadPool(maxConcurrentDecodes);
    }

    /** Polls forever, sleeping {@code pollMillis} between passes. */
    public void run(long pollMillis) throws InterruptedException {
        while (true) {
            pollOnce();
            Thread.sleep(pollMillis);
        }
    }

    /** One poll pass: finds new slot WAVs and submits them for decoding; does not block on decode completion. */
    public void pollOnce() {
        List<Path> candidates = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(watchDir, "zbitxd_jt9_slot_*.wav")) {
            for (Path p : stream) {
                candidates.add(p);
            }
        } catch (IOException e) {
            return; // directory missing/unreadable this tick -- try again next tick
        }

        for (Path path : candidates) {
            String name = path.getFileName().toString();
            if (seen.contains(name)) {
                continue;
            }
            markSeen(name);

            Matcher m = FILENAME_PATTERN.matcher(name);
            if (!m.matches()) {
                continue;
            }
            submit(path, m);
        }
    }

    private void markSeen(String name) {
        seen.add(name);
        if (seen.size() > MAX_SEEN) {
            seen.remove(seen.iterator().next());
        }
    }

    private void submit(Path path, Matcher m) {
        active.incrementAndGet();
        pool.submit(() -> {
            try {
                processFile(path, m);
            } finally {
                active.decrementAndGet();
            }
        });
    }

    /** Test-only: blocks until every decode submitted so far has completed, up to timeoutMillis. */
    void awaitQuiescence(long timeoutMillis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (active.get() > 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
    }

    public void shutdown() {
        pool.shutdownNow();
    }

    private void processFile(Path path, Matcher m) {
        String hhmmss = m.group(2) + m.group(3) + m.group(4);
        String mode = m.group(5);

        double[] samples;
        try {
            samples = WavReader.readAsDoubles(path);
        } catch (IOException e) {
            // Most likely the real consumer (jt9_bridge.py/zbitxd) already
            // deleted it between the directory listing and this read --
            // not our file to begin with, so just skip it.
            return;
        }

        if ("FT8".equals(mode)) {
            for (Ft8BatchDecoder.Decode d : Ft8BatchDecoder.decode(samples, 100, 3000, 1.3, 1500, 100)) {
                listener.accept(new SlotDecode(hhmmss, mode, d.snr, d.dtSeconds, d.freqHz, d.message));
            }
        } else {
            for (Ft4BatchDecoder.Decode d : Ft4BatchDecoder.decode(samples, 300, 3000, 1.2, 1500, 100)) {
                listener.accept(new SlotDecode(hhmmss, mode, d.nSnr, Double.NaN, d.freqHz, d.message));
            }
        }
    }
}
