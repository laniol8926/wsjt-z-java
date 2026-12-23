package com.wsjtz.android.rig;

import com.hoho.android.usbserial.driver.UsbSerialPort;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * {@link RigProtocol} backed by real Hamlib (via {@link HamlibNative}) rather
 * than a hand-rolled command set. Owns a {@link HamlibLoopbackBridge} that
 * relays Hamlib's "serial" I/O to the real {@link UsbSerialPort}; {@link
 * #close()} tears both down.
 *
 * <p>The win over the hand-rolled {@code YaesuFt817Protocol} is specifically
 * Hamlib's own retry logic in {@code ft817_set_ptt} (resend + verify the TX
 * status, up to 6 attempts) added there for "slower rigs cloning FT817
 * protocol (e.g. MCHF)" -- confirmed from Hamlib's own source. For the QMX,
 * this build (Hamlib 4.7.2's release tarball) has no dedicated backend
 * (rigs/kenwood/qmx.c exists only in a newer, unreleased git checkout), so
 * it falls back to the same generic Kenwood TS-480 family the hand-rolled
 * {@code KenwoodProtocol} already targets -- no CAT-level improvement for
 * that rig specifically from this path yet.
 */
final class HamlibRigProtocol implements RigProtocol {
    private final ExecutorService bridgeExecutor = Executors.newSingleThreadExecutor();
    private final HamlibLoopbackBridge bridge;
    private final long handle;

    /** Blocks (network connect + Hamlib's rig_open handshake) -- construct off the main thread. */
    HamlibRigProtocol(int model, UsbSerialPort serialPort) throws IOException {
        bridge = new HamlibLoopbackBridge();
        bridgeExecutor.execute(() -> {
            try {
                bridge.acceptAndRelay(serialPort);
            } catch (IOException ignored) {
                // Only happens if close() races the connect; nativeOpen below will itself fail/timeout.
            }
        });
        long opened = HamlibNative.nativeOpen(model, "127.0.0.1", bridge.port());
        if (opened == 0) {
            bridge.close();
            bridgeExecutor.shutdownNow();
            throw new IOException("Hamlib rig_open failed (model " + model + ")");
        }
        handle = opened;
    }

    @Override
    public void setFrequencyHz(long hz) throws IOException {
        if (HamlibNative.nativeSetFreqHz(handle, hz) != 0) {
            throw new IOException("Hamlib rig_set_freq failed");
        }
    }

    @Override
    public FreqAndMode readFrequencyAndMode() throws IOException {
        long freqHz = HamlibNative.nativeGetFreqHz(handle);
        if (freqHz < 0) {
            throw new IOException("Hamlib rig_get_freq failed");
        }
        String mode = HamlibNative.nativeGetMode(handle);
        return new FreqAndMode(freqHz, mode);
    }

    @Override
    public void setPtt(boolean on) throws IOException {
        if (HamlibNative.nativeSetPtt(handle, on) != 0) {
            throw new IOException("Hamlib rig_set_ptt failed");
        }
    }

    @Override
    public void setPowerPercent(int percent) throws IOException {
        if (HamlibNative.nativeSetPowerPercent(handle, percent) != 0) {
            throw new IOException("Hamlib rig_set_level(RFPOWER) failed -- this rig's backend may not support it");
        }
    }

    @Override
    public void setMode(String mode) throws IOException {
        String hamlibMode = "DATA_PKT".equals(mode) ? "PKTUSB" : "USB";
        if (HamlibNative.nativeSetMode(handle, hamlibMode) != 0) {
            throw new IOException("Hamlib rig_set_mode(" + hamlibMode + ") failed -- this rig's backend may not support it");
        }
    }

    @Override
    public int getPowerPercent() throws IOException {
        int percent = HamlibNative.nativeGetPowerPercent(handle);
        if (percent < 0) {
            throw new IOException("Hamlib rig_get_level(RFPOWER) failed -- this rig's backend may not support it");
        }
        return percent;
    }

    @Override
    public void close() {
        HamlibNative.nativeClose(handle);
        bridge.close();
        bridgeExecutor.shutdownNow();
    }
}
