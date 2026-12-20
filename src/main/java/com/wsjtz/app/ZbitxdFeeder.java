package com.wsjtz.app;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Sends a decoded message into zbitxd's local, no-auth remote-command TCP
 * port the same way {@code jt9_bridge.py} does: one fresh connection per
 * line (that script's own comment explains why -- zbitxd's {@code recv()}
 * loop truncates at the first {@code \r}/{@code \n} it sees in a single
 * {@code recv()} call and silently drops the rest, so several lines on one
 * connection can lose data depending on OS/network timing; a connection
 * per line sidesteps that entirely).
 *
 * <p>{@code FT8CONTINUE} is confirmed (via {@code strings
 * /usr/local/bin/zbitxd}) to be the only such command in the live binary
 * -- no {@code FT4CONTINUE} variant exists, so it's used for both modes,
 * same as {@code jt9_bridge.py} assumes.
 */
public final class ZbitxdFeeder {
    private final String host;
    private final int port;

    public ZbitxdFeeder(String host, int port) {
        this.host = host;
        this.port = port;
    }

    /** Returns true if the message was sent, false if zbitxd couldn't be reached. */
    public boolean send(String message) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 5000);
            try (OutputStream out = socket.getOutputStream()) {
                out.write(("FT8CONTINUE " + message + "\r\n").getBytes(StandardCharsets.US_ASCII));
            }
        } catch (IOException e) {
            return false;
        }
        return true;
    }
}
