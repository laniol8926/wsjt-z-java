package com.wsjtz.android.rig;

import java.io.IOException;

/**
 * Yaesu FT-817 CAT protocol -- confirmed (via the FT-817ND manual and
 * Hamlib's ft817.c/ft857.c backends) to also cover the FT-857(D) for these
 * three operations (identical opcodes/frame shape), and to be what mcHF/
 * UHSDR firmware clones over its USB virtual COM port (Hamlib's own ft817.c
 * has a comment noting mcHF by name as a known "rig cloning the FT817
 * protocol"). Every command is a fixed 5-byte block: 4 data bytes, then the
 * opcode as the last byte.
 *
 * <p>FT-857 status-byte bit meanings differ from FT-817's (confirmed via
 * Hamlib source), but that only affects parsing the optional TX/RX status
 * opcodes (0xE7/0xF7), which this class doesn't use -- PTT ON/OFF (0x08/
 * 0x88) reads back a single ack byte whose value Hamlib itself documents as
 * meaningless ("don't know of any reject codes -- none documented"), so the
 * same PTT path is correct for both radios without needing a model flag.
 */
public final class YaesuFt817Protocol implements RigProtocol {
    private static final byte OP_SET_FREQ = 0x01;
    private static final byte OP_READ_FREQ_MODE = 0x03;
    private static final byte OP_SET_MODE = 0x07;
    private static final byte OP_PTT_ON = 0x08;
    private static final byte OP_PTT_OFF = (byte) 0x88;
    // Real FT-817/857 "mode set main" data bytes (confirmed against Hamlib's own ft817.c
    // ncmd[] table) -- DATA_PKT uses the rig's own "PKT" mode byte, distinct from USB.
    private static final byte MODE_BYTE_USB = 0x01;
    private static final byte MODE_BYTE_PKT = 0x0c;

    private final RigIo io;

    public YaesuFt817Protocol(RigIo io) {
        this.io = io;
    }

    @Override
    public void setFrequencyHz(long hz) throws IOException {
        byte[] frame = new byte[5];
        writeBcdBe(frame, 0, hz / 10, 8);
        frame[4] = OP_SET_FREQ;
        io.write(frame);
        io.readExactly(1); // ack; value documented as meaningless, same as Hamlib
    }

    @Override
    public FreqAndMode readFrequencyAndMode() throws IOException {
        io.write(new byte[] {0, 0, 0, 0, OP_READ_FREQ_MODE});
        byte[] resp = io.readExactly(5);
        long freqHz = readBcdBe(resp, 0, 8) * 10;
        String mode = modeName(resp[4] & 0x7f);
        return new FreqAndMode(freqHz, mode);
    }

    @Override
    public void setPtt(boolean on) throws IOException {
        io.write(new byte[] {0, 0, 0, 0, on ? OP_PTT_ON : OP_PTT_OFF});
        io.readExactly(1); // ack; value ignored, same as above
    }

    @Override
    public void setMode(String mode) throws IOException {
        byte modeByte;
        if ("USB".equals(mode)) {
            modeByte = MODE_BYTE_USB;
        } else if ("DATA_PKT".equals(mode)) {
            modeByte = MODE_BYTE_PKT;
        } else {
            throw new IOException("Unsupported mode: " + mode);
        }
        io.write(new byte[] {modeByte, 0, 0, 0, OP_SET_MODE});
        io.readExactly(1); // ack; value ignored, same as above
    }

    private static String modeName(int b) {
        switch (b) {
            case 0x00: return "LSB";
            case 0x01: return "USB";
            case 0x02: return "CW";
            case 0x03: return "CWR";
            case 0x04: return "AM";
            case 0x06: return "WFM";
            case 0x08: return "FM";
            case 0x0A: return "DIG";
            case 0x0C: return "PKT";
            default: return "?";
        }
    }

    /** Packs {@code value} as {@code digits} BCD decimal digits, 2 per byte, most significant byte first. */
    static void writeBcdBe(byte[] out, int offset, long value, int digits) {
        int bytes = digits / 2;
        for (int i = bytes - 1; i >= 0; i--) {
            int twoDigits = (int) (value % 100);
            value /= 100;
            out[offset + i] = (byte) (((twoDigits / 10) << 4) | (twoDigits % 10));
        }
    }

    /** Inverse of {@link #writeBcdBe}. */
    static long readBcdBe(byte[] in, int offset, int digits) {
        int bytes = digits / 2;
        long value = 0;
        for (int i = 0; i < bytes; i++) {
            int b = in[offset + i] & 0xFF;
            value = value * 100 + ((b >> 4) & 0xF) * 10 + (b & 0xF);
        }
        return value;
    }
}
