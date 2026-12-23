package com.wsjtz.android;

import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

import com.wsjtz.android.rig.RigManager;
import com.wsjtz.ft4.Ft4TxEncoder;
import com.wsjtz.ft8.Ft8TxEncoder;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Real FT8/FT4 Tx: message text in, synthesized GFSK audio out through the
 * device's audio output, PTT keyed via the connected rig's CAT (if any) for
 * the exact playback window, with a hard watchdog that force-unkeys PTT
 * regardless of what happens in between -- same failure class, same fix, as
 * {@link RigManager#testPtt}. No rig connected is not an error: Tx still
 * plays the synthesized audio (a VOX-keyed radio keys itself off that), it
 * just skips the CAT key/unkey calls.
 *
 * <p>Tx always starts at the next UTC slot boundary for the active mode
 * ({@link SlotTiming}), the same scheduling {@link SlotCaptureEngine} uses
 * for Rx. Only one Tx runs at a time; a second {@link #send} call while one
 * is in flight is rejected rather than queued. {@link #startTune} shares
 * that same "only one at a time" slot -- Tune and message Tx can never
 * overlap -- but is otherwise a different kind of Tx: a continuous,
 * unmodulated tone rather than a scheduled, fixed-duration message.
 */
final class TxEngine {
    interface Listener {
        /** Main thread, once scheduled -- before the keyed window starts. */
        void onTxScheduled(String message, long startAtEpochMillis);
        /** Main thread, when the keyed window ends (normally or via watchdog). */
        void onTxFinished(String message, boolean watchdogTriggered);
        /** Main thread, if encoding failed or a configured rig couldn't be keyed -- nothing was transmitted. */
        void onTxError(String reason);
    }

    interface TuneListener {
        /** Main thread, when tuning stops (abort()/Halt Tx, or the watchdog firing). */
        void onTuneFinished(boolean watchdogTriggered);
        /** Main thread, if a configured rig couldn't be keyed -- nothing was transmitted. */
        void onTuneError(String reason);
    }

    private final RigManager rigManager; // nullable -- no rig configured
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService txExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean transmitting = new AtomicBoolean(false);
    private volatile Thread txThread;
    private volatile boolean abortRequested;
    private volatile AudioDeviceInfo preferredOutputDevice;
    private volatile int outputChannel = StationSettings.AUDIO_OUTPUT_CHANNEL_MONO;
    private volatile int powerPercent = 100;
    private volatile Runnable activeWatchdogForceStop;
    private volatile long activeWatchdogDelayMs;

    TxEngine(RigManager rigManager) {
        this.rigManager = rigManager;
    }

    boolean isTransmitting() {
        return transmitting.get();
    }

    /** Null means system default output routing. Same "resolve by id, re-apply every call" shape as
     * {@link SlotCaptureEngine#setPreferredAudioDevice}, since a USB interface can be unplugged/replugged
     * between calls. Without this, the synthesized Tx tone plays out of the phone's own speaker/earpiece
     * instead of the interface wired into the radio -- CAT still keys PTT fine (a separate path), so that
     * symptom alone ("rig keys but no RF") doesn't point at CAT at all. */
    void setPreferredOutputDevice(AudioDeviceInfo device) {
        this.preferredOutputDevice = device;
    }

    /** One of {@code StationSettings.AUDIO_OUTPUT_CHANNEL_*} -- which physical channel(s) the
     * synthesized tone actually comes out of. Mono relies on the OS to route a single-channel
     * stream appropriately; Left/Right/Both instead build a real discrete stereo frame, needed on
     * interfaces/cables that only wire one channel through to the radio's actual audio input (a
     * Mono request that gets silently upmixed/downmixed differently than expected is exactly the
     * kind of "CAT keys the radio but no RF comes out" symptom this exists to rule out). */
    void setOutputChannel(int channel) {
        this.outputChannel = channel;
    }

    /** RF Pwr, 0-100% -- on rigs/backends with no working CAT power-level command (confirmed the
     * common case in this port: the hand-rolled Yaesu/Kenwood dialects don't implement it at all,
     * and even a connected Hamlib backend may not -- e.g. the mcHF's own backend only supports
     * RIG_LEVEL_BAND_SELECT, nothing else), this is the only thing that actually controls RF
     * output: it scales the synthesized tone/waveform's own amplitude, i.e. the Tx audio drive
     * level fed to the radio's mic/data input, the same real mechanism a user would otherwise have
     * to reach for the phone's own hardware volume buttons to get (confirmed as the user's actual
     * workaround prior to this). Applied unconditionally alongside whatever CAT command also gets
     * attempted -- harmless on a rig where CAT power control does work (100% leaves full-scale
     * drive unchanged), a real fix everywhere else. */
    void setPowerPercent(int percent) {
        this.powerPercent = Math.max(0, Math.min(100, percent));
    }

    /**
     * Postpones Tune's open-ended keyed-window watchdog back out to its full delay from right
     * now, in both this engine's own main-thread force-stop and the rig's independent hard
     * failsafe ({@link RigManager#armExternalPttWatchdog}) -- called from any screen tap while
     * transmitting (see MainActivity's dispatchTouchEvent) as evidence the user is actually there
     * watching, the same reasoning a VOX/manual Tune session relies on a human to babysit it in
     * the first place. Deliberately only wired up from {@link #runTune}, not {@link #runTx}: a
     * message Tx is already self-limiting (its watchdog ceiling is its own short expected
     * duration, see runTx's own comment) -- letting incidental taps extend that is exactly the
     * "stuck Tx stays keyed longer than it should" failure class the ceiling exists to catch, not
     * something to paper over. A no-op when nothing is currently keyed, or during a message Tx.
     */
    void resetWatchdog() {
        Runnable forceStop = activeWatchdogForceStop;
        long delayMs = activeWatchdogDelayMs;
        if (forceStop == null) {
            return;
        }
        mainHandler.removeCallbacks(forceStop);
        mainHandler.postDelayed(forceStop, delayMs);
        if (rigManager != null) {
            rigManager.armExternalPttWatchdog(delayMs + 2_000);
        }
    }

    /** Immediately stops any in-progress Tx: unkeys PTT, stops audio. Safe to call when not transmitting. */
    void abort() {
        abortRequested = true;
        Thread t = txThread;
        if (t != null) {
            t.interrupt();
        }
    }

    void send(String mode, String message, int f0Hz, int watchdogMinutes, Listener listener) {
        send(mode, message, f0Hz, watchdogMinutes, null, listener);
    }

    /** {@code wantEvenSlot}: the main screen's "Tx even/1st" checkbox; null means no constraint (used by {@link #startTune}, which has no message content to sequence). */
    void send(String mode, String message, int f0Hz, int watchdogMinutes, Boolean wantEvenSlot, Listener listener) {
        if (!transmitting.compareAndSet(false, true)) {
            listener.onTxError("Already transmitting");
            return;
        }

        int[] tones;
        double[] wave;
        double durationSeconds;
        try {
            if ("FT4".equals(mode)) {
                tones = Ft4TxEncoder.tonesForMessage(message);
                wave = Ft4TxEncoder.synthesizeWave(tones, f0Hz);
                durationSeconds = Ft4TxEncoder.TX_DURATION_SECONDS;
            } else {
                tones = Ft8TxEncoder.tonesForMessage(message);
                wave = Ft8TxEncoder.synthesizeWave(tones, f0Hz);
                durationSeconds = Ft8TxEncoder.TX_DURATION_SECONDS;
            }
        } catch (RuntimeException e) {
            transmitting.set(false);
            listener.onTxError("Could not encode \"" + message + "\": " + e.getMessage());
            return;
        }

        double periodSeconds = SlotTiming.periodSecondsForMode(mode);
        long startAt = SlotTiming.nextSlotBoundaryMillis(System.currentTimeMillis(), periodSeconds, wantEvenSlot);
        mainHandler.post(() -> listener.onTxScheduled(message, startAt));

        abortRequested = false;
        double finalDurationSeconds = durationSeconds;
        txExecutor.execute(() -> {
            txThread = Thread.currentThread();
            TxOutcome outcome = runTx(wave, finalDurationSeconds, startAt, watchdogMinutes);
            transmitting.set(false);
            txThread = null;
            mainHandler.post(() -> {
                if (outcome.error != null) {
                    listener.onTxError(outcome.error);
                } else {
                    listener.onTxFinished(message, outcome.watchdogTriggered);
                }
            });
        });
    }

    /**
     * Real Tune: a continuous, unmodulated tone at f0Hz -- matching the real
     * app's own Tune behavior (mainwindow.cpp's {@code on_tuneButton_clicked}
     * sends a steady single tone, {@code itone[0]=0}, rather than a modulated
     * message), used for antenna-tuner adjustment. Keys PTT for as long as
     * tuning runs; runs until {@link #abort()} is called or the watchdog
     * fires -- there is no fixed duration, so watchdogMinutes is the only
     * bound here, not just a sanity ceiling like it is for {@link #send}.
     */
    void startTune(int f0Hz, int watchdogMinutes, TuneListener listener) {
        if (!transmitting.compareAndSet(false, true)) {
            listener.onTuneError("Already transmitting");
            return;
        }
        abortRequested = false;
        txExecutor.execute(() -> {
            txThread = Thread.currentThread();
            TxOutcome outcome = runTune(f0Hz, watchdogMinutes);
            transmitting.set(false);
            txThread = null;
            mainHandler.post(() -> {
                if (outcome.error != null) {
                    listener.onTuneError(outcome.error);
                } else {
                    listener.onTuneFinished(outcome.watchdogTriggered);
                }
            });
        });
    }

    private TxOutcome runTune(int f0Hz, int watchdogMinutes) {
        long watchdogMs = Math.max(1, watchdogMinutes) * 60_000L;
        boolean keyed = false;
        AtomicBoolean watchdogFired = new AtomicBoolean(false);
        Runnable forceStop = () -> {
            watchdogFired.set(true);
            abort();
        };
        mainHandler.postDelayed(forceStop, watchdogMs);
        if (rigManager != null) {
            rigManager.armExternalPttWatchdog(watchdogMs + 2_000);
        }
        activeWatchdogForceStop = forceStop;
        activeWatchdogDelayMs = watchdogMs;

        try {
            if (rigManager != null) {
                try {
                    keyed = rigManager.setPttForTx(true);
                } catch (IOException e) {
                    // See the matching comment in runTx: the key-on command may
                    // already have reached the rig even though reading its ack
                    // failed, so always try once more to unkey before reporting.
                    try {
                        rigManager.setPttForTx(false);
                    } catch (IOException ignored) {
                    }
                    return new TxOutcome(false, "PTT key failed: " + e.getMessage());
                }
            }
            playToneLoopUntilAborted(f0Hz);
        } finally {
            activeWatchdogForceStop = null;
            mainHandler.removeCallbacks(forceStop);
            if (rigManager != null) {
                rigManager.disarmExternalPttWatchdog();
                if (keyed) {
                    try {
                        rigManager.setPttForTx(false);
                    } catch (IOException ignored) {
                    }
                }
            }
        }
        return new TxOutcome(watchdogFired.get(), null);
    }

    private void playToneLoopUntilAborted(int f0Hz) {
        int sampleRateHz = SlotTiming.SAMPLE_RATE_HZ;
        int frameCount = sampleRateHz; // exactly 1 second -- always a whole number of cycles of an integer-Hz tone, so the hardware loop point is glitch-free
        short[] pcm = new short[frameCount];
        double radiansPerSample = 2.0 * Math.PI * f0Hz / sampleRateHz;
        double amplitude = Short.MAX_VALUE * (powerPercent / 100.0);
        for (int i = 0; i < frameCount; i++) {
            pcm[i] = (short) Math.round(Math.sin(radiansPerSample * i) * amplitude);
        }

        short[] frames = toOutputFrames(pcm);
        AudioTrack track = new AudioTrack.Builder()
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRateHz)
                        .setChannelMask(outputChannelMask())
                        .build())
                .setBufferSizeInBytes(frames.length * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build();
        if (preferredOutputDevice != null) {
            track.setPreferredDevice(preferredOutputDevice);
        }
        try {
            track.write(frames, 0, frames.length);
            track.setLoopPoints(0, frameCount, -1);
            track.play();
            reapplyPreferredDeviceAfterPlay(track);
            while (!abortRequested) {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        } finally {
            track.stop();
            track.release();
        }
    }

    /**
     * AudioTrack can silently die and get recreated internally mid-session (Android's own
     * "restoreTrack_l(...): dead IAudioTrack, PCM, creating a new one from start()" recovery
     * path, confirmed live against this port's own USB audio interface right at the moment a
     * Tune/Tx keyed) -- on some audio HALs that recreation doesn't reliably keep the previously
     * set preferred output device, silently falling back to the phone's own speaker: PTT still
     * keys correctly (a separate CAT path), but no actual modulating audio reaches the radio.
     * Reasserting the preference immediately after play() is cheap insurance against exactly
     * that -- setPreferredDevice() is documented safe to call at any point, including mid-playback.
     */
    private void reapplyPreferredDeviceAfterPlay(AudioTrack track) {
        if (preferredOutputDevice != null) {
            track.setPreferredDevice(preferredOutputDevice);
        }
    }

    private int outputChannelMask() {
        return outputChannel == StationSettings.AUDIO_OUTPUT_CHANNEL_MONO
                ? AudioFormat.CHANNEL_OUT_MONO
                : AudioFormat.CHANNEL_OUT_STEREO;
    }

    /** {@code monoPcm} unchanged for Mono; otherwise interleaved into real discrete stereo frames
     * (silence in the unused channel for Left/Right) -- see {@link #setOutputChannel}. */
    private short[] toOutputFrames(short[] monoPcm) {
        if (outputChannel == StationSettings.AUDIO_OUTPUT_CHANNEL_MONO) {
            return monoPcm;
        }
        short[] stereo = new short[monoPcm.length * 2];
        for (int i = 0; i < monoPcm.length; i++) {
            short sample = monoPcm[i];
            switch (outputChannel) {
                case StationSettings.AUDIO_OUTPUT_CHANNEL_LEFT:
                    stereo[i * 2] = sample;
                    break;
                case StationSettings.AUDIO_OUTPUT_CHANNEL_RIGHT:
                    stereo[i * 2 + 1] = sample;
                    break;
                default: // BOTH
                    stereo[i * 2] = sample;
                    stereo[i * 2 + 1] = sample;
                    break;
            }
        }
        return stereo;
    }

    private static final class TxOutcome {
        final boolean watchdogTriggered;
        final String error;

        TxOutcome(boolean watchdogTriggered, String error) {
            this.watchdogTriggered = watchdogTriggered;
            this.error = error;
        }
    }

    private TxOutcome runTx(double[] wave, double durationSeconds, long startAtEpochMillis, int watchdogMinutes) {
        if (!sleepUntil(startAtEpochMillis)) {
            return new TxOutcome(false, null); // aborted before even keying -- not an error, just cancelled
        }

        long watchdogMs = Math.max(1, watchdogMinutes) * 60_000L;
        // Bounds this single Tx to its own expected duration plus a safety
        // margin, regardless of any bug in the playback path below -- the
        // real app's full "N minutes of unattended auto-Tx" watchdog
        // semantics apply once this port has an auto-sequencer that
        // re-transmits on its own; every single Tx here is already well
        // under a minute, so watchdogMinutes is mostly a sanity ceiling.
        long perTxDeadlineMs = Math.min(watchdogMs, Math.round(durationSeconds * 1000) + 5_000);

        boolean keyed = false;
        AtomicBoolean watchdogFired = new AtomicBoolean(false);
        Runnable forceStop = () -> {
            watchdogFired.set(true);
            abort();
        };
        mainHandler.postDelayed(forceStop, perTxDeadlineMs);
        if (rigManager != null) {
            rigManager.armExternalPttWatchdog(perTxDeadlineMs + 2_000);
        }

        try {
            if (rigManager != null) {
                try {
                    keyed = rigManager.setPttForTx(true);
                } catch (IOException e) {
                    // The key-on command may already have reached the rig even though
                    // reading its ack failed (e.g. a rig that doesn't ack the same way
                    // the protocol expects) -- try once more to unkey before reporting,
                    // same defensive pattern as RigManager.testPtt. Never trust "the ack
                    // read threw" to mean "the rig didn't key".
                    try {
                        rigManager.setPttForTx(false);
                    } catch (IOException ignored) {
                    }
                    return new TxOutcome(false, "PTT key failed: " + e.getMessage());
                }
            }
            playBlocking(wave);
        } finally {
            mainHandler.removeCallbacks(forceStop);
            if (rigManager != null) {
                rigManager.disarmExternalPttWatchdog();
                if (keyed) {
                    try {
                        rigManager.setPttForTx(false);
                    } catch (IOException ignored) {
                    }
                }
            }
        }
        return new TxOutcome(watchdogFired.get(), null);
    }

    private void playBlocking(double[] wave) {
        short[] pcm = new short[wave.length];
        double amplitude = Short.MAX_VALUE * (powerPercent / 100.0);
        for (int i = 0; i < wave.length; i++) {
            double clamped = Math.max(-1.0, Math.min(1.0, wave[i]));
            pcm[i] = (short) Math.round(clamped * amplitude);
        }

        int sampleRateHz = SlotTiming.SAMPLE_RATE_HZ;
        short[] frames = toOutputFrames(pcm);
        AudioTrack track = new AudioTrack.Builder()
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRateHz)
                        .setChannelMask(outputChannelMask())
                        .build())
                .setBufferSizeInBytes(frames.length * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build();
        if (preferredOutputDevice != null) {
            track.setPreferredDevice(preferredOutputDevice);
        }
        try {
            track.write(frames, 0, frames.length);
            track.play();
            reapplyPreferredDeviceAfterPlay(track);
            long durationMs = Math.round(pcm.length * 1000.0 / sampleRateHz);
            sleepUpToUnlessAborted(durationMs);
        } finally {
            track.stop();
            track.release();
        }
    }

    /** Sleeps up to durationMs, returning early (without throwing) if abort()/interrupt fires. */
    private void sleepUpToUnlessAborted(long durationMs) {
        long deadline = System.currentTimeMillis() + durationMs;
        while (!abortRequested) {
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0) {
                return;
            }
            try {
                Thread.sleep(Math.min(remaining, 200));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** Returns false if aborted before reaching targetMillis. */
    private boolean sleepUntil(long targetMillis) {
        while (!abortRequested) {
            long remaining = targetMillis - System.currentTimeMillis();
            if (remaining <= 0) {
                return true;
            }
            try {
                Thread.sleep(Math.min(remaining, 200));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }
}
