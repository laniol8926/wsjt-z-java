package com.wsjtz.android.rig;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;

/** Canned-response test double: queue up what the "rig" writes back, record what it was sent. */
final class FakeRigIo implements RigIo {
    final ByteArrayOutputStream written = new ByteArrayOutputStream();
    private final Deque<byte[]> responses = new ArrayDeque<>();

    void queueResponse(byte[] bytes) {
        responses.add(bytes);
    }

    void queueResponse(String ascii) {
        responses.add(ascii.getBytes(StandardCharsets.US_ASCII));
    }

    @Override
    public void write(byte[] data) {
        written.write(data, 0, data.length);
    }

    @Override
    public byte[] readExactly(int len) throws IOException {
        byte[] next = responses.poll();
        if (next == null || next.length != len) {
            throw new IOException("no queued response of length " + len);
        }
        return next;
    }

    @Override
    public byte[] readUntil(byte terminator) throws IOException {
        byte[] next = responses.poll();
        if (next == null) {
            throw new IOException("no queued response");
        }
        return next;
    }
}
