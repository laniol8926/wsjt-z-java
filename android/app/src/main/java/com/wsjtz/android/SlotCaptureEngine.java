package com.wsjtz.android;

import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import com.wsjtz.ft4.Ft4BatchDecoder;
import com.wsjtz.ft8.decode.Ft8BatchDecoder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Live audio capture + UTC-aligned FT8/FT4 slot scheduler for the Android
 * app -- the Java-on-Android counterpart to the desktop Python port's
 * live_capture.py, adapted for android.media.AudioRecord. Unlike that
 * desktop path (which shells out to the ft8decode/ft4decode CLIs), this
 * calls Ft8BatchDecoder/Ft4BatchDecoder in-process directly -- no
 * subprocess, no WAV file round-trip, since decode()'s own entry point
 * already takes a double[] of samples.
 */
final class SlotCaptureEngine {
    private final Consumer<SlotDecode> listener;
    private final ShortRingBuffer ring;
    private final int poolThreads;
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile String mode;
    private volatile AudioDeviceInfo preferredDevice;
    private volatile Consumer<double[]> waterfallListener;
    private volatile boolean singleDecode;
    private volatile int rxFrequencyHz = 1500;
    private AudioRecord audioRecord;
    private Thread captureThread;
    private Thread schedulerThread;
    private Thread waterfallThread;
    private ExecutorService pool;

    // Real app's waterfall scrolls roughly several times a second even
    // mid-slot (it redraws from the live FFT power spectrum used for
    // decoding, not once per 15s FT8 cycle); this port's decode path only
    // computes that once per slot in decodeAndDispatch, so a dedicated
    // ticker samples the tail of the ring buffer on its own cadence instead
    // of waiting on the slot scheduler.
    private static final long WATERFALL_TICK_MS = 300;

    SlotCaptureEngine(Consumer<SlotDecode> listener, String initialMode) {
        SlotTiming.periodSecondsForMode(initialMode); // validates
        this.listener = listener;
        this.mode = initialMode;

        double maxPeriod = Math.max(
                SlotTiming.periodSecondsForMode("FT8"), SlotTiming.periodSecondsForMode("FT4"));
        // Headroom beyond one full period, same reasoning as the Python port.
        this.ring = new ShortRingBuffer(SlotTiming.samplesForPeriod(maxPeriod) * 2);

        this.poolThreads = Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
    }

    void setMode(String mode) {
        SlotTiming.periodSecondsForMode(mode); // validates before switching
        this.mode = mode;
    }

    /** Null means system default input routing (this port's original behavior). */
    void setPreferredAudioDevice(AudioDeviceInfo device) {
        this.preferredDevice = device;
    }

    /** View > Waterfall: called roughly every {@link #WATERFALL_TICK_MS} with a dB-per-bin spectrum row, independent of slot boundaries or decode results. Null to stop receiving rows. */
    void setWaterfallListener(Consumer<double[]> listener) {
        this.waterfallListener = listener;
    }

    /** Settings > General > "Single decode": narrows decoding to a window around rxFrequencyHz instead of the whole passband (real app: Configuration::single_decode()). */
    void setSingleDecode(boolean enabled, int rxFrequencyHz) {
        this.singleDecode = enabled;
        this.rxFrequencyHz = rxFrequencyHz;
    }

    /** Lets MainActivity resync the Monitor toggle's checked state after re-inflating it (e.g. a rotation), without re-triggering start()/stop(). */
    boolean isRunning() {
        return running.get();
    }

    @SuppressWarnings("MissingPermission") // caller (MainActivity) checks RECORD_AUDIO first
    void start() {
        int minBufferBytes = AudioRecord.getMinBufferSize(
                SlotTiming.SAMPLE_RATE_HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufferBytes = Math.max(minBufferBytes, SlotTiming.SAMPLE_RATE_HZ * 2);
        audioRecord = new AudioRecord(MediaRecorder.AudioSource.MIC, SlotTiming.SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferBytes);
        if (preferredDevice != null) {
            audioRecord.setPreferredDevice(preferredDevice);
        }
        audioRecord.startRecording();

        // A fresh pool each start(): the previous one (if any) was shut down
        // for good by stop() and can never accept tasks again.
        pool = Executors.newFixedThreadPool(poolThreads);

        running.set(true);
        captureThread = new Thread(this::captureLoop, "slot-capture-audio");
        captureThread.start();
        schedulerThread = new Thread(this::schedulerLoop, "slot-capture-scheduler");
        schedulerThread.start();
        waterfallThread = new Thread(this::waterfallLoop, "slot-capture-waterfall");
        waterfallThread.start();
    }

    void stop() {
        running.set(false);
        if (captureThread != null) {
            captureThread.interrupt();
        }
        if (schedulerThread != null) {
            schedulerThread.interrupt();
        }
        if (waterfallThread != null) {
            waterfallThread.interrupt();
        }
        if (audioRecord != null) {
            audioRecord.stop();
            audioRecord.release();
            audioRecord = null;
        }
        if (pool != null) {
            pool.shutdownNow();
        }
    }

    private void captureLoop() {
        short[] buf = new short[2048];
        while (running.get()) {
            int n = audioRecord.read(buf, 0, buf.length);
            if (n > 0) {
                ring.append(buf, n);
            }
        }
    }

    /** Pushes one waterfall row every {@link #WATERFALL_TICK_MS} from whatever audio has
     * landed in the ring buffer so far, independent of the slot scheduler -- see the field's
     * own comment for why decodeAndDispatch's one-row-per-slot cadence isn't enough on its own. */
    private void waterfallLoop() {
        while (running.get()) {
            try {
                Thread.sleep(WATERFALL_TICK_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            Consumer<double[]> waterfall = waterfallListener;
            if (waterfall == null) {
                continue;
            }
            short[] tail = ring.snapshotLast(WaterfallSpectrum.NFFT);
            double[] samples = new double[tail.length];
            for (int i = 0; i < tail.length; i++) {
                samples[i] = tail[i];
            }
            waterfall.accept(WaterfallSpectrum.computeDb(samples, 3000.0));
        }
    }

    private void schedulerLoop() {
        while (running.get()) {
            double period = SlotTiming.periodSecondsForMode(mode);
            long boundary = SlotTiming.nextSlotBoundaryMillis(System.currentTimeMillis(), period);
            if (!sleepUntil(boundary)) {
                return;
            }

            String activeMode = mode;
            int nSamples = SlotTiming.samplesForPeriod(SlotTiming.periodSecondsForMode(activeMode));
            short[] snapshot = ring.snapshotLast(nSamples);
            String hhmmss = formatHhmmss(boundary);
            try {
                pool.submit(() -> decodeAndDispatch(snapshot, activeMode, hhmmss));
            } catch (RejectedExecutionException e) {
                // stop() shut the pool down concurrently with this submit --
                // we're on our way out anyway, so just drop this slot.
                return;
            }
        }
    }

    /** Returns false if interrupted/stopped before reaching targetMillis. */
    private boolean sleepUntil(long targetMillis) {
        while (running.get()) {
            long remaining = targetMillis - System.currentTimeMillis();
            if (remaining <= 0) {
                return true;
            }
            try {
                Thread.sleep(Math.min(remaining, 500));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private void decodeAndDispatch(short[] snapshot, String activeMode, String hhmmss) {
        double[] samples = new double[snapshot.length];
        for (int i = 0; i < snapshot.length; i++) {
            samples[i] = snapshot[i];
        }

        boolean single = singleDecode;
        int rxFreq = rxFrequencyHz;
        // Real app (Configuration::single_decode()): decode just a window around
        // the Rx frequency instead of the whole passband, for a faster single-
        // signal-focused pass during a QSO rather than a full-band scan.
        double ft8Nfa = single ? Math.max(100, rxFreq - 100) : 100;
        double ft8Nfb = single ? Math.min(3000, rxFreq + 100) : 3000;
        double ft4Nfa = single ? Math.max(300, rxFreq - 100) : 300;
        double ft4Nfb = single ? Math.min(3000, rxFreq + 100) : 3000;

        if ("FT8".equals(activeMode)) {
            List<Ft8BatchDecoder.Decode> decodes =
                    Ft8BatchDecoder.decode(samples, ft8Nfa, ft8Nfb, 1.3, rxFreq, 100);
            for (Ft8BatchDecoder.Decode d : decodes) {
                listener.accept(new SlotDecode(hhmmss, activeMode, d.snr, d.dtSeconds, d.freqHz, d.message));
            }
        } else {
            List<Ft4BatchDecoder.Decode> decodes =
                    Ft4BatchDecoder.decode(samples, ft4Nfa, ft4Nfb, 1.2, rxFreq, 100);
            for (Ft4BatchDecoder.Decode d : decodes) {
                listener.accept(new SlotDecode(hhmmss, activeMode, d.nSnr, null, d.freqHz, d.message));
            }
        }
    }

    private static String formatHhmmss(long epochMillis) {
        SimpleDateFormat fmt = new SimpleDateFormat("HHmmss", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return fmt.format(new Date(epochMillis));
    }
}
