package com.wsjtz.android.rig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Kenwood TS-480-style ASCII CAT protocol, semicolon-terminated commands --
 * confirmed from QRP Labs' own QMX CAT manual ("QMX implements a subset of
 * the Kenwood TS-480/TS-440 CAT command set... old enough that it is widely
 * supported by most software packages") and from (tr)uSDX's Linux CAT driver
 * setup instructions (which tell host software to select a Kenwood TS-480
 * rig model). Those two rigs, plus any other rig cloning this very widely
 * reused Kenwood-style command family, are covered by this one class.
 *
 * <p>QMX's own manual frames FA/MD/TX/RX/ID specifically as the stable
 * baseline it keeps for WSJT-X/JS8Call interoperability, distinct from
 * QMX-specific extensions (the Q0-QC commands, ML/MM menu access) layered
 * on top -- this class only speaks that stable baseline.
 */
public final class KenwoodProtocol implements RigProtocol {
    private static final byte TERMINATOR = ';';

    private final RigIo io;

    public KenwoodProtocol(RigIo io) {
        this.io = io;
    }

    @Override
    public void setFrequencyHz(long hz) throws IOException {
        send("FA" + hz);
    }

    @Override
    public FreqAndMode readFrequencyAndMode() throws IOException {
        long hz = parseFreqResponse(query("FA"), "FA");
        String mode = parseModeResponse(query("MD"));
        return new FreqAndMode(hz, mode);
    }

    @Override
    public void setPtt(boolean on) throws IOException {
        send(on ? "TX" : "RX");
    }

    @Override
    public void setMode(String mode) throws IOException {
        // QMX manual's own MD table (see parseModeResponse) has no distinct Data/Pkt code --
        // USB (MD2) is what real digital-mode (FT8 etc.) operation on this rig family already
        // uses, so "USB" and "DATA_PKT" both mean the same command here.
        send("MD2");
    }

    private void send(String command) throws IOException {
        io.write((command + ";").getBytes(StandardCharsets.US_ASCII));
    }

    private String query(String command) throws IOException {
        io.write((command + ";").getBytes(StandardCharsets.US_ASCII));
        return new String(io.readUntil(TERMINATOR), StandardCharsets.US_ASCII);
    }

    /** {@code resp} is the command echoed back plus its value, e.g. "FA00007030000" (terminator already stripped). */
    static long parseFreqResponse(String resp, String prefix) {
        return Long.parseLong(resp.substring(prefix.length()));
    }

    /** {@code resp} is e.g. "MD2"; QMX manual's MD value table. */
    static String parseModeResponse(String resp) {
        char code = resp.charAt(resp.length() - 1);
        switch (code) {
            case '1': return "LSB";
            case '2': return "USB";
            case '3': return "CW";
            case '5': return "AM";
            case '6': return "FSK";
            case '7': return "CWR";
            case '8': return "TUNE";
            case '9': return "FSKR";
            default: return "?";
        }
    }
}
