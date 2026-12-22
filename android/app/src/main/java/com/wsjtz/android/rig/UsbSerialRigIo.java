package com.wsjtz.android.rig;

import com.hoho.android.usbserial.driver.UsbSerialPort;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Adapts an open {@link UsbSerialPort} to {@link RigIo}, looping {@code read()} (which can return partial data) until enough bytes arrive or the overall deadline passes. */
final class UsbSerialRigIo implements RigIo {
    private static final int WRITE_TIMEOUT_MS = 500;
    private static final int READ_CHUNK_TIMEOUT_MS = 300;
    private static final int OVERALL_READ_TIMEOUT_MS = 2000;

    private final UsbSerialPort port;

    UsbSerialRigIo(UsbSerialPort port) {
        this.port = port;
    }

    @Override
    public void write(byte[] data) throws IOException {
        port.write(data, WRITE_TIMEOUT_MS);
    }

    @Override
    public byte[] readExactly(int len) throws IOException {
        byte[] out = new byte[len];
        int filled = 0;
        long deadline = System.currentTimeMillis() + OVERALL_READ_TIMEOUT_MS;
        while (filled < len) {
            if (System.currentTimeMillis() >= deadline) {
                throw new IOException("Timed out waiting for " + len + " bytes (got " + filled + ")");
            }
            byte[] chunk = new byte[len - filled];
            int n = port.read(chunk, READ_CHUNK_TIMEOUT_MS);
            System.arraycopy(chunk, 0, out, filled, n);
            filled += n;
        }
        return out;
    }

    @Override
    public byte[] readUntil(byte terminator) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        long deadline = System.currentTimeMillis() + OVERALL_READ_TIMEOUT_MS;
        byte[] chunk = new byte[64];
        while (true) {
            if (System.currentTimeMillis() >= deadline) {
                throw new IOException("Timed out waiting for terminator 0x" + Integer.toHexString(terminator & 0xFF));
            }
            int n = port.read(chunk, READ_CHUNK_TIMEOUT_MS);
            for (int i = 0; i < n; i++) {
                if (chunk[i] == terminator) {
                    return out.toByteArray();
                }
                out.write(chunk[i]);
            }
        }
    }
}
