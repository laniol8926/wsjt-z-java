package com.wsjtz.android.rig;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import com.hoho.android.usbserial.driver.UsbSerialDriver;
import com.hoho.android.usbserial.driver.UsbSerialPort;
import com.hoho.android.usbserial.driver.UsbSerialProber;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Settings/Radio tab's Android-side USB/CAT orchestration: device
 * enumeration, the USB permission dialog, connect/disconnect, and the two
 * operations the Radio tab actually exposes (read freq+mode, PTT test).
 * All I/O happens on this class's own single background thread (one serial
 * port is inherently sequential anyway); every callback is posted back to
 * the main thread, same division of labor as {@code SlotCaptureEngine}.
 *
 * <p><b>PTT safety</b>: {@link #testPtt} always arms a hard watchdog before
 * keying, which force-sends PTT OFF after {@link #PTT_WATCHDOG_MS}
 * regardless of what the key-down/key-up sequence itself does -- this is
 * the same failure class as the stuck-TX incidents hit elsewhere in this
 * project, and there is no Tx audio synthesizer yet to modulate the carrier
 * this keys, so a hung key-down would be a silent, real, unattended
 * transmission.
 */
public final class RigManager {
    /** HAMLIB carries whichever {@code RIG_MODEL_*} id the user picked from {@link #listHamlibRigs}, not a fixed choice -- see {@link #connect}. */
    public enum ProtocolType { YAESU_FT817, KENWOOD, HAMLIB }

    /** How PTT is actually keyed -- independent of which CAT dialect (if any) controls frequency. VOX: no
     * action at all, the radio's own VOX keys off the audio. CAT: the connected {@link RigProtocol}'s own
     * {@code setPtt} (this port's original, only behavior). DTR/RTS: toggle that RS-232 control line on the
     * same open serial port directly -- real hardware interface units commonly wire PTT this way instead of
     * (or in addition to) a CAT command. */
    public enum PttMethod { VOX, CAT, DTR, RTS }

    /** Real app: Handshake dropdown (Default/None/XonXoff/Hardware) -- Default here just means None, since
     * there's no OS-level serial default distinct from an explicit choice on Android/USB. */
    public enum Handshake { NONE, XONXOFF, HARDWARE }

    /** A permanent idle-state override for a control line, independent of PTT method -- real app's "Force
     * Control Lines": some interfaces need DTR or RTS held at a fixed level the whole session (e.g. as a
     * bias/power line for a level converter), separate from whichever line (if any) is also toggled for PTT. */
    public enum ForceLine { DEFAULT, HIGH, LOW }

    /** Everything about the serial port itself, as opposed to which CAT dialect/model runs over it. */
    public static final class SerialConfig {
        public final int baudRate;
        public final int dataBits;
        public final int stopBits;
        public final Handshake handshake;
        public final ForceLine forceDtr;
        public final ForceLine forceRts;
        public final PttMethod pttMethod;

        public SerialConfig(int baudRate, int dataBits, int stopBits, Handshake handshake,
                ForceLine forceDtr, ForceLine forceRts, PttMethod pttMethod) {
            this.baudRate = baudRate;
            this.dataBits = dataBits;
            this.stopBits = stopBits;
            this.handshake = handshake;
            this.forceDtr = forceDtr;
            this.forceRts = forceRts;
            this.pttMethod = pttMethod;
        }
    }

    private static final String ACTION_USB_PERMISSION = "com.wsjtz.android.rig.USB_PERMISSION";
    private static final long PTT_TEST_KEY_DOWN_MS = 1000;
    private static final long PTT_WATCHDOG_MS = 2500;

    public interface ResultCallback<T> {
        void onResult(T value);
        void onError(String message);
    }

    public static final class DeviceInfo {
        public final UsbDevice device;
        public final String label;

        DeviceInfo(UsbDevice device, String label) {
            this.device = device;
            this.label = label;
        }
    }

    /** One entry from Hamlib's own rig registry -- every backend it was built with, not a hand-picked subset. */
    public static final class HamlibRigInfo {
        public final int modelId;
        public final String label;

        HamlibRigInfo(int modelId, String label) {
            this.modelId = modelId;
            this.label = label;
        }
    }

    /**
     * Every rig Hamlib itself knows about (~300+), straight from
     * {@code rig_list_foreach} -- deliberately not a curated subset, so a
     * rig this project's own two authors never anticipated still shows up
     * here. Safe to call repeatedly / without a live connection; loads the
     * native lib and Hamlib's backend registry on first call.
     */
    public static List<HamlibRigInfo> listHamlibRigs() {
        List<HamlibRigInfo> result = new ArrayList<>();
        for (String entry : HamlibNative.nativeListRigs()) {
            int sep = entry.indexOf('|');
            if (sep < 0) {
                continue;
            }
            try {
                int id = Integer.parseInt(entry.substring(0, sep));
                result.add(new HamlibRigInfo(id, entry.substring(sep + 1)));
            } catch (NumberFormatException ignored) {
            }
        }
        result.sort((a, b) -> a.label.compareToIgnoreCase(b.label));
        return result;
    }

    private final Context appContext;
    private final UsbManager usbManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    private UsbSerialPort openPort;
    private volatile RigProtocol protocol; // read from TxEngine's own Tx thread, written on ioExecutor -- must be visible across both
    private volatile PttMethod pttMethod = PttMethod.CAT; // same visibility need as protocol -- read from TxEngine's thread
    private volatile UsbDevice connectedDevice; // read from SettingsActivity to restore the checked USB-device row across a rebuild of its own page
    private Runnable pttWatchdog;

    public RigManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.usbManager = (UsbManager) appContext.getSystemService(Context.USB_SERVICE);
    }

    public List<DeviceInfo> listAvailableDevices() {
        List<DeviceInfo> result = new ArrayList<>();
        for (UsbSerialDriver driver : UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)) {
            UsbDevice device = driver.getDevice();
            String name = device.getProductName();
            String label = String.format("%s (VID %04X / PID %04X)",
                    name != null && !name.isEmpty() ? name : "USB serial device",
                    device.getVendorId(), device.getProductId());
            result.add(new DeviceInfo(device, label));
        }
        return result;
    }

    public boolean isConnected() {
        return protocol != null;
    }

    /** The USB device last successfully connected to, if any, even if a later page rebuild in
     * SettingsActivity re-lists devices from scratch -- RigConnectionHolder keeps this instance (and the
     * live connection) alive across that rebuild, this just lets the UI reflect it. Null when not connected. */
    public UsbDevice connectedDevice() {
        return connectedDevice;
    }

    public void connect(UsbDevice device, ProtocolType protocolType, SerialConfig config, ResultCallback<Void> callback) {
        connect(device, protocolType, config, 0, callback);
    }

    /** @param hamlibModelId one of {@link #listHamlibRigs}'s {@code modelId}s -- ignored unless {@code protocolType} is {@link ProtocolType#HAMLIB}. */
    public void connect(UsbDevice device, ProtocolType protocolType, SerialConfig config, int hamlibModelId, ResultCallback<Void> callback) {
        UsbSerialDriver driver = UsbSerialProber.getDefaultProber().probeDevice(device);
        if (driver == null) {
            callback.onError("No USB serial driver recognizes this device");
            return;
        }
        if (usbManager.hasPermission(device)) {
            openAndConnect(driver, protocolType, config, hamlibModelId, callback);
        } else {
            requestPermissionThenConnect(device, driver, protocolType, config, hamlibModelId, callback);
        }
    }

    private void requestPermissionThenConnect(UsbDevice device, UsbSerialDriver driver,
            ProtocolType protocolType, SerialConfig config, int hamlibModelId, ResultCallback<Void> callback) {
        PendingIntent permissionIntent = PendingIntent.getBroadcast(
                appContext, 0, new Intent(ACTION_USB_PERMISSION), PendingIntent.FLAG_MUTABLE);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                appContext.unregisterReceiver(this);
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                    openAndConnect(driver, protocolType, config, hamlibModelId, callback);
                } else {
                    callback.onError("USB permission denied");
                }
            }
        };
        ContextCompat.registerReceiver(appContext, receiver, new IntentFilter(ACTION_USB_PERMISSION),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        usbManager.requestPermission(device, permissionIntent);
    }

    private void openAndConnect(UsbSerialDriver driver, ProtocolType protocolType, SerialConfig config,
            int hamlibModelId, ResultCallback<Void> callback) {
        ioExecutor.execute(() -> {
            try {
                UsbDeviceConnection connection = usbManager.openDevice(driver.getDevice());
                if (connection == null) {
                    postError(callback, "Could not open the USB connection");
                    return;
                }
                UsbSerialPort port = driver.getPorts().get(0);
                port.open(connection);
                int dataBits = config.dataBits == 7 ? UsbSerialPort.DATABITS_7 : UsbSerialPort.DATABITS_8;
                int stopBits = config.stopBits == 2 ? UsbSerialPort.STOPBITS_2 : UsbSerialPort.STOPBITS_1;
                port.setParameters(config.baudRate, dataBits, stopBits, UsbSerialPort.PARITY_NONE);
                try {
                    port.setFlowControl(toFlowControl(config.handshake));
                } catch (UnsupportedOperationException | IOException ignored) {
                    // Not every USB-serial chipset supports every flow control mode -- same
                    // looseness the real app has here (Handshake is a best-effort request).
                }
                if (config.forceDtr != ForceLine.DEFAULT) {
                    port.setDTR(config.forceDtr == ForceLine.HIGH);
                }
                if (config.forceRts != ForceLine.DEFAULT) {
                    port.setRTS(config.forceRts == ForceLine.HIGH);
                }
                openPort = port;
                connectedDevice = driver.getDevice();
                pttMethod = config.pttMethod;
                switch (protocolType) {
                    case YAESU_FT817:
                        protocol = new YaesuFt817Protocol(new UsbSerialRigIo(port));
                        break;
                    case KENWOOD:
                        protocol = new KenwoodProtocol(new UsbSerialRigIo(port));
                        break;
                    case HAMLIB:
                        protocol = new HamlibRigProtocol(hamlibModelId, port);
                        break;
                }
                postResult(callback, null);
            } catch (IOException e) {
                postError(callback, "Failed to open serial port: " + e.getMessage());
            }
        });
    }

    private static UsbSerialPort.FlowControl toFlowControl(Handshake handshake) {
        switch (handshake) {
            case XONXOFF:
                return UsbSerialPort.FlowControl.XON_XOFF;
            case HARDWARE:
                return UsbSerialPort.FlowControl.RTS_CTS;
            default:
                return UsbSerialPort.FlowControl.NONE;
        }
    }

    public void disconnect() {
        disarmPttWatchdog();
        ioExecutor.execute(() -> {
            if (protocol != null) {
                try {
                    applyPtt(false); // never leave disconnecting while keyed, whatever the PTT method
                } catch (IOException ignored) {
                }
                protocol.close();
            }
            if (openPort != null) {
                try {
                    openPort.close();
                } catch (IOException ignored) {
                }
                openPort = null;
            }
            protocol = null;
            connectedDevice = null;
        });
    }

    /** Retunes the rig's dial frequency (e.g. on a Band change) -- a no-op from the caller's perspective when no rig is connected, same "proceed audio-only" treatment as {@link #setPttForTx}. */
    public void setFrequencyAsync(long hz, ResultCallback<Void> callback) {
        RigProtocol current = protocol;
        if (current == null) {
            callback.onError("Not connected");
            return;
        }
        ioExecutor.execute(() -> {
            try {
                current.setFrequencyHz(hz);
                postResult(callback, null);
            } catch (IOException e) {
                postError(callback, "Set frequency failed: " + e.getMessage());
            }
        });
    }

    /** {@code mode} is {@code "USB"} or {@code "DATA_PKT"} -- see {@link RigProtocol#setMode}. A
     * no-op from the caller's perspective when no rig is connected. */
    public void setModeAsync(String mode, ResultCallback<Void> callback) {
        RigProtocol current = protocol;
        if (current == null) {
            callback.onError("Not connected");
            return;
        }
        ioExecutor.execute(() -> {
            try {
                current.setMode(mode);
                postResult(callback, null);
            } catch (IOException e) {
                postError(callback, "Set mode failed: " + e.getMessage());
            }
        });
    }

    public void readFrequencyAndModeAsync(ResultCallback<FreqAndMode> callback) {
        RigProtocol current = protocol;
        if (current == null) {
            callback.onError("Not connected");
            return;
        }
        ioExecutor.execute(() -> {
            try {
                postResult(callback, current.readFrequencyAndMode());
            } catch (IOException e) {
                postError(callback, "Read failed: " + e.getMessage());
            }
        });
    }

    /** RF output power, 0-100% -- Hamlib-only (see {@link RigProtocol#setPowerPercent}); a no-op from the caller's perspective when no rig is connected. */
    public void setPowerPercentAsync(int percent, ResultCallback<Void> callback) {
        RigProtocol current = protocol;
        if (current == null) {
            callback.onError("Not connected");
            return;
        }
        ioExecutor.execute(() -> {
            try {
                current.setPowerPercent(percent);
                postResult(callback, null);
            } catch (IOException e) {
                postError(callback, "Set power failed: " + e.getMessage());
            }
        });
    }

    public void getPowerPercentAsync(ResultCallback<Integer> callback) {
        RigProtocol current = protocol;
        if (current == null) {
            callback.onError("Not connected");
            return;
        }
        ioExecutor.execute(() -> {
            try {
                postResult(callback, current.getPowerPercent());
            } catch (IOException e) {
                postError(callback, "Read power failed: " + e.getMessage());
            }
        });
    }

    /**
     * Keys PTT on, holds briefly, keys it back off -- CAT-verification only
     * (no Tx audio synthesizer exists yet to modulate the resulting
     * carrier). The watchdog is armed before the key-down write even goes
     * out, and disarmed only after the key-up write completes, so it covers
     * the entire keyed window regardless of what happens in between.
     */
    public void testPtt(ResultCallback<Void> callback) {
        if (protocol == null) {
            callback.onError("Not connected");
            return;
        }
        armPttWatchdog();
        ioExecutor.execute(() -> {
            try {
                applyPtt(true);
                try {
                    Thread.sleep(PTT_TEST_KEY_DOWN_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                applyPtt(false);
                disarmPttWatchdog();
                postResult(callback, null);
            } catch (IOException e) {
                // Key-down may have already gone out; try once more to unkey before reporting.
                try {
                    applyPtt(false);
                } catch (IOException ignored) {
                }
                disarmPttWatchdog();
                postError(callback, "PTT test failed: " + e.getMessage());
            }
        });
    }

    /** Dispatches a key/unkey to whichever {@link PttMethod} the current connection was configured
     * with -- VOX does nothing at all (the radio's own VOX keys off the audio alone), CAT delegates
     * to the connected {@link RigProtocol}, DTR/RTS toggle that control line on the same open port. */
    private void applyPtt(boolean on) throws IOException {
        switch (pttMethod) {
            case VOX:
                break;
            case DTR:
                if (openPort != null) {
                    openPort.setDTR(on);
                }
                break;
            case RTS:
                if (openPort != null) {
                    openPort.setRTS(on);
                }
                break;
            case CAT:
            default:
                RigProtocol current = protocol;
                if (current != null) {
                    current.setPtt(on);
                }
                break;
        }
    }

    /**
     * Synchronous key/unkey for {@code TxEngine}'s own dedicated Tx thread
     * (never the main thread -- this blocks on serial I/O). Unlike {@link
     * #testPtt}, real Tx needs PTT held for the exact duration of a
     * synthesized audio buffer rather than a fixed 1s test pulse, so the
     * watchdog here is armed/disarmed by the caller around its own actual
     * playback window instead of a fixed delay baked into this method.
     * Returns {@code false} (not connected) when no rig is configured --
     * callers should treat that as "proceed audio-only" (VOX-keyed radios),
     * not as an error.
     */
    public boolean setPttForTx(boolean on) throws IOException {
        if (protocol == null) {
            return false;
        }
        applyPtt(on);
        return true;
    }

    /** Arms the same hard watchdog {@link #testPtt} uses, for {@code TxEngine} to cover its own (longer, variable-length) keyed window. */
    public void armExternalPttWatchdog(long delayMs) {
        armPttWatchdogDelay(delayMs);
    }

    public void disarmExternalPttWatchdog() {
        disarmPttWatchdog();
    }

    private void armPttWatchdogDelay(long delayMs) {
        if (protocol == null) {
            return;
        }
        disarmPttWatchdog(); // a reset re-arm (see TxEngine.resetWatchdog) must replace the pending callback, not stack a second one alongside it
        pttWatchdog = () -> ioExecutor.execute(() -> {
            try {
                applyPtt(false); // whatever the PTT method -- a stuck DTR/RTS key-down is the same failure class this guards against
            } catch (IOException ignored) {
            }
        });
        mainHandler.postDelayed(pttWatchdog, delayMs);
    }

    private void armPttWatchdog() {
        pttWatchdog = () -> ioExecutor.execute(() -> {
            try {
                applyPtt(false);
            } catch (IOException ignored) {
            }
        });
        mainHandler.postDelayed(pttWatchdog, PTT_WATCHDOG_MS);
    }

    private void disarmPttWatchdog() {
        if (pttWatchdog != null) {
            mainHandler.removeCallbacks(pttWatchdog);
            pttWatchdog = null;
        }
    }

    private <T> void postResult(ResultCallback<T> callback, T value) {
        mainHandler.post(() -> callback.onResult(value));
    }

    private <T> void postError(ResultCallback<T> callback, String message) {
        mainHandler.post(() -> callback.onError(message));
    }
}
