package com.wsjtz.android.rig;

import android.util.Log;

import com.hoho.android.usbserial.driver.UsbSerialPort;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Hamlib wants a real serial port; Android has no raw device node for a
 * USB-serial chip without root. Hamlib's own frontend auto-detects a
 * "host:port"-shaped rig_pathname and switches to its network transport
 * transparently to every CAT backend (confirmed by reading Hamlib's own
 * src/rig.c / src/iofunc.c), so instead of any native PTY/forkpty glue,
 * this just listens on 127.0.0.1 (loopback only, never reachable off-device)
 * and relays raw bytes between the one connection Hamlib's native
 * network_open() makes and the already-working {@link UsbSerialPort}.
 *
 * <p>Two relay threads run for the bridge's lifetime (socket-to-serial and
 * serial-to-socket) since both directions block independently on I/O;
 * {@link #close()} tears down the socket and port sides, which unblocks
 * both threads' reads with an IOException.
 */
final class HamlibLoopbackBridge implements AutoCloseable {
    private static final String TAG = "HamlibBridge";
    private static final int READ_CHUNK_TIMEOUT_MS = 300;
    private static final int WRITE_TIMEOUT_MS = 500;

    private final ServerSocket serverSocket;
    private final int port;
    private volatile Socket client;
    private volatile boolean closed;

    HamlibLoopbackBridge() throws IOException {
        // Bind the literal IPv4 loopback, not InetAddress.getLoopbackAddress()
        // (resolves to the IPv6 ::1 on this device): hamlib_jni.c's
        // nativeOpen hands Hamlib the literal string "127.0.0.1:<port>", and
        // a client connecting to 127.0.0.1 can't reach a server listening
        // only on ::1 -- confirmed on-device via rig_set_debug_callback
        // logging, which showed network_open() getting ECONNREFUSED against
        // a port this class had just bound and was already listening on.
        serverSocket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        port = serverSocket.getLocalPort();
    }

    int port() {
        return port;
    }

    /** Blocks until Hamlib's rig_open() connects, then starts the two relay threads. Call off the main thread. */
    void acceptAndRelay(UsbSerialPort serialPort) throws IOException {
        client = serverSocket.accept();

        Thread socketToSerial = new Thread(() -> pump(socketReader(), serialWriter(serialPort)), "hamlib-bridge-rx");
        Thread serialToSocket = new Thread(() -> pump(serialReader(serialPort), socketWriter()), "hamlib-bridge-tx");
        socketToSerial.setDaemon(true);
        serialToSocket.setDaemon(true);
        socketToSerial.start();
        serialToSocket.start();
    }

    private interface ByteReader {
        int read(byte[] buf) throws IOException;
    }

    private interface ByteWriter {
        void write(byte[] buf, int len) throws IOException;
    }

    private ByteReader socketReader() {
        return buf -> client.getInputStream().read(buf);
    }

    private ByteWriter socketWriter() {
        return (buf, len) -> client.getOutputStream().write(buf, 0, len);
    }

    private ByteReader serialReader(UsbSerialPort serialPort) {
        return buf -> {
            int n = serialPort.read(buf, READ_CHUNK_TIMEOUT_MS);
            if (n > 0) {
                Log.d(TAG, "serial -> hamlib: " + hex(java.util.Arrays.copyOf(buf, n)));
            }
            return n;
        };
    }

    private ByteWriter serialWriter(UsbSerialPort serialPort) {
        return (buf, len) -> {
            byte[] exact = len == buf.length ? buf : java.util.Arrays.copyOf(buf, len);
            Log.d(TAG, "serial <- hamlib: " + hex(exact));
            serialPort.write(exact, WRITE_TIMEOUT_MS);
            Log.d(TAG, "serial <- hamlib: write() returned (no exception)");
        };
    }

    private static String hex(byte[] buf) {
        StringBuilder sb = new StringBuilder();
        for (byte b : buf) {
            sb.append(String.format("%02X ", b));
        }
        return sb.toString();
    }

    private void pump(ByteReader reader, ByteWriter writer) {
        byte[] buf = new byte[256];
        try {
            while (!closed) {
                int n = reader.read(buf);
                if (n > 0) {
                    writer.write(buf, n);
                }
            }
        } catch (IOException e) {
            // Normally expected once close() tears down the socket/port this
            // thread is blocked on -- but logged (not swallowed) since a
            // write()/read() failure *during* a live session (e.g. a USB
            // bulk-transfer timeout) would otherwise silently kill this pump
            // thread with no trace, permanently breaking CAT for the rest of
            // the connection without any error ever surfacing to the user.
            Log.w(TAG, "pump thread exiting: " + e, e);
        }
    }

    @Override
    public void close() {
        closed = true;
        try {
            serverSocket.close();
        } catch (IOException ignored) {
        }
        if (client != null) {
            try {
                client.close();
            } catch (IOException ignored) {
            }
        }
    }
}
