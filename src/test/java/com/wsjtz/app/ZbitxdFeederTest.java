package com.wsjtz.app;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import org.junit.jupiter.api.Test;

/**
 * {@link ZbitxdFeeder} must behave like {@code jt9_bridge.py}'s own
 * {@code send_ft8continue}: report failure gracefully (no exception) when
 * zbitxd isn't reachable, and succeed against anything that accepts the
 * connection.
 */
class ZbitxdFeederTest {
    @Test
    void returnsFalseWhenNothingIsListening() {
        ZbitxdFeeder feeder = new ZbitxdFeeder("127.0.0.1", 1); // port 1: nothing listens here
        assertFalse(feeder.send("K1ABC W9XYZ EN37"));
    }

    @Test
    void returnsTrueWhenTheConnectionIsAccepted() throws IOException {
        try (ServerSocket server = new ServerSocket(0)) {
            ZbitxdFeeder feeder = new ZbitxdFeeder("127.0.0.1", server.getLocalPort());
            assertTrue(feeder.send("K1ABC W9XYZ EN37"));
        }
    }
}
