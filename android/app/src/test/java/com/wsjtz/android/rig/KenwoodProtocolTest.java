package com.wsjtz.android.rig;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KenwoodProtocolTest {

    @Test
    void setFrequencySendsPlainDecimalHz() throws Exception {
        // QMX manual's own example: "FA7030000;" sets VFO A to 7.030MHz
        FakeRigIo io = new FakeRigIo();
        new KenwoodProtocol(io).setFrequencyHz(7_030_000L);

        assertEquals("FA7030000;", new String(io.written.toByteArray(), StandardCharsets.US_ASCII));
    }

    @Test
    void readFrequencyAndModeParsesZeroPaddedFaResponseAndMdCode() throws Exception {
        FakeRigIo io = new FakeRigIo();
        // QMX manual: "FA;" returns "FA00007030000;" (11-digit Hz, terminator already stripped by readUntil)
        io.queueResponse("FA00007030000");
        io.queueResponse("MD2"); // 2 = USB per the manual's MD table

        FreqAndMode result = new KenwoodProtocol(io).readFrequencyAndMode();

        assertEquals(7_030_000L, result.freqHz);
        assertEquals("USB", result.mode);
        assertEquals("FA;MD;", new String(io.written.toByteArray(), StandardCharsets.US_ASCII));
    }

    @Test
    void setPttSendsTxAndRx() throws Exception {
        FakeRigIo io = new FakeRigIo();
        KenwoodProtocol protocol = new KenwoodProtocol(io);

        protocol.setPtt(true);
        protocol.setPtt(false);

        assertEquals("TX;RX;", new String(io.written.toByteArray(), StandardCharsets.US_ASCII));
    }
}
