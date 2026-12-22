package com.wsjtz.android.rig;

import java.io.IOException;

/**
 * The byte-level transport a {@link RigProtocol} runs over -- just enough to
 * cover both protocol families' very different framing (Yaesu's fixed
 * 5-byte binary blocks vs. Kenwood's variable-length semicolon-terminated
 * ASCII), without either protocol knowing anything about USB. The real
 * implementation ({@code UsbSerialRigIo}) wraps a UsbSerialPort; tests use a
 * fake with canned bytes, so the protocol encode/decode logic is verifiable
 * without real hardware.
 */
public interface RigIo {
    void write(byte[] data) throws IOException;

    /** Blocks until exactly {@code len} bytes arrive, or throws on timeout/short read. */
    byte[] readExactly(int len) throws IOException;

    /** Blocks until {@code terminator} arrives; returns the bytes read, excluding the terminator. */
    byte[] readUntil(byte terminator) throws IOException;
}
