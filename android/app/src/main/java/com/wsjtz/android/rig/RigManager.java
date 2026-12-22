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
    public enum ProtocolType { YAESU_FT817, KENWOOD, HAMLIB_FT817, HAMLIB_TS480, HAMLIB_MCHFQRP }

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

    private final Context appContext;
    private final UsbManager usbManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    private UsbSerialPort openPort;
    private volatile RigProtocol protocol; // read from TxEngine's own Tx thread, written on ioExecutor -- must be visible across both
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

    public void connect(UsbDevice device, ProtocolType protocolType, int baudRate, ResultCallback<Void> callback) {
        UsbSerialDriver driver = UsbSerialProber.getDefaultProber().probeDevice(device);
        if (driver == null) {
            callback.onError("No USB serial driver recognizes this device");
            return;
        }
        if (usbManager.hasPermission(device)) {
            openAndConnect(driver, protocolType, baudRate, callback);
        } else {
            requestPermissionThenConnect(device, driver, protocolType, baudRate, callback);
        }
    }

    private void requestPermissionThenConnect(UsbDevice device, UsbSerialDriver driver,
            ProtocolType protocolType, int baudRate, ResultCallback<Void> callback) {
        PendingIntent permissionIntent = PendingIntent.getBroadcast(
                appContext, 0, new Intent(ACTION_USB_PERMISSION), PendingIntent.FLAG_MUTABLE);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                appContext.unregisterReceiver(this);
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                    openAndConnect(driver, protocolType, baudRate, callback);
                } else {
                    callback.onError("USB permission denied");
                }
            }
        };
        ContextCompat.registerReceiver(appContext, receiver, new IntentFilter(ACTION_USB_PERMISSION),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        usbManager.requestPermission(device, permissionIntent);
    }

    private void openAndConnect(UsbSerialDriver driver, ProtocolType protocolType, int baudRate,
            ResultCallback<Void> callback) {
        ioExecutor.execute(() -> {
            try {
                UsbDeviceConnection connection = usbManager.openDevice(driver.getDevice());
                if (connection == null) {
                    postError(callback, "Could not open the USB connection");
                    return;
                }
                UsbSerialPort port = driver.getPorts().get(0);
                port.open(connection);
                port.setParameters(baudRate, UsbSerialPort.DATABITS_8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE);
                openPort = port;
                switch (protocolType) {
                    case YAESU_FT817:
                        protocol = new YaesuFt817Protocol(new UsbSerialRigIo(port));
                        break;
                    case KENWOOD:
                        protocol = new KenwoodProtocol(new UsbSerialRigIo(port));
                        break;
                    case HAMLIB_FT817:
                        protocol = new HamlibRigProtocol(HamlibNative.RIG_MODEL_FT817, port);
                        break;
                    case HAMLIB_TS480:
                        protocol = new HamlibRigProtocol(HamlibNative.RIG_MODEL_TS480, port);
                        break;
                    case HAMLIB_MCHFQRP:
                        protocol = new HamlibRigProtocol(HamlibNative.RIG_MODEL_MCHFQRP, port);
                        break;
                }
                postResult(callback, null);
            } catch (IOException e) {
                postError(callback, "Failed to open serial port: " + e.getMessage());
            }
        });
    }

    public void disconnect() {
        disarmPttWatchdog();
        ioExecutor.execute(() -> {
            if (protocol != null) {
                try {
                    protocol.setPtt(false); // never leave disconnecting while keyed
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

    /**
     * Keys PTT on, holds briefly, keys it back off -- CAT-verification only
     * (no Tx audio synthesizer exists yet to modulate the resulting
     * carrier). The watchdog is armed before the key-down write even goes
     * out, and disarmed only after the key-up write completes, so it covers
     * the entire keyed window regardless of what happens in between.
     */
    public void testPtt(ResultCallback<Void> callback) {
        RigProtocol current = protocol;
        if (current == null) {
            callback.onError("Not connected");
            return;
        }
        armPttWatchdog(current);
        ioExecutor.execute(() -> {
            try {
                current.setPtt(true);
                try {
                    Thread.sleep(PTT_TEST_KEY_DOWN_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                current.setPtt(false);
                disarmPttWatchdog();
                postResult(callback, null);
            } catch (IOException e) {
                // Key-down may have already gone out; try once more to unkey before reporting.
                try {
                    current.setPtt(false);
                } catch (IOException ignored) {
                }
                disarmPttWatchdog();
                postError(callback, "PTT test failed: " + e.getMessage());
            }
        });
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
        RigProtocol current = protocol;
        if (current == null) {
            return false;
        }
        current.setPtt(on);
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
        RigProtocol current = protocol;
        if (current == null) {
            return;
        }
        pttWatchdog = () -> ioExecutor.execute(() -> {
            try {
                current.setPtt(false);
            } catch (IOException ignored) {
            }
        });
        mainHandler.postDelayed(pttWatchdog, delayMs);
    }

    private void armPttWatchdog(RigProtocol current) {
        pttWatchdog = () -> ioExecutor.execute(() -> {
            try {
                current.setPtt(false);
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
