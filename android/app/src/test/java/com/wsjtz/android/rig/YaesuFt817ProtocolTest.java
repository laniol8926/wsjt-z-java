package com.wsjtz.android.rig;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class YaesuFt817ProtocolTest {

    @Test
    void setFrequencySendsBcdFrameMatchingTheRealManualsExample() throws Exception {
        // FT-817ND manual: "Set the VFO frequency to 439.70 MHz" -> 43 97 00 00 01
        FakeRigIo io = new FakeRigIo();
        io.queueResponse(new byte[] {0}); // ack
        new YaesuFt817Protocol(io).setFrequencyHz(439_700_000L);

        assertArrayEquals(
                new byte[] {0x43, (byte) 0x97, 0x00, 0x00, 0x01},
                io.written.toByteArray());
    }

    @Test
    void readFrequencyAndModeParsesBcdFreqAndModeByte() throws Exception {
        FakeRigIo io = new FakeRigIo();
        // 14.074.000 MHz / 10 = 1407400 -> BCD BE "01407400", mode byte 0x01 = USB
        io.queueResponse(new byte[] {0x01, 0x40, 0x74, 0x00, 0x01});

        FreqAndMode result = new YaesuFt817Protocol(io).readFrequencyAndMode();

        assertEquals(14_074_000L, result.freqHz);
        assertEquals("USB", result.mode);
        assertArrayEquals(new byte[] {0, 0, 0, 0, 0x03}, io.written.toByteArray());
    }

    @Test
    void readFrequencyAndModeMasksOffTheNarrowFlagBit() throws Exception {
        FakeRigIo io = new FakeRigIo();
        io.queueResponse(new byte[] {0x00, 0x00, 0x00, 0x00, (byte) 0x82}); // 0x80 narrow flag | 0x02 CW

        FreqAndMode result = new YaesuFt817Protocol(io).readFrequencyAndMode();

        assertEquals("CW", result.mode);
    }

    @Test
    void setPttSendsOnAndOffOpcodes() throws Exception {
        FakeRigIo io = new FakeRigIo();
        io.queueResponse(new byte[] {0});
        io.queueResponse(new byte[] {0});
        YaesuFt817Protocol protocol = new YaesuFt817Protocol(io);

        protocol.setPtt(true);
        protocol.setPtt(false);

        assertArrayEquals(
                new byte[] {0, 0, 0, 0, 0x08, 0, 0, 0, 0, (byte) 0x88},
                io.written.toByteArray());
    }
}
