package com.wsjtz.msk144;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Verifies {@link Crc13} against real compiled {@code crc13.cpp} output. */
class Crc13Test {
    @Test
    void matchesRealOutput() {
        assertEquals(0, Crc13.compute(bytes(12)));

        byte[] bit0 = bytes(12);
        bit0[0] = (byte) 0x80;
        assertEquals(4822, Crc13.compute(bit0));

        byte[] bit76 = bytes(12);
        bit76[9] = 0x08;
        assertEquals(7029, Crc13.compute(bit76));

        byte[] allOnesMsg = new byte[12];
        for (int i = 0; i < 12; i++) {
            allOnesMsg[i] = (byte) 0xFF;
        }
        allOnesMsg[9] &= (byte) 0xF8;
        allOnesMsg[10] = 0;
        allOnesMsg[11] = 0;
        assertEquals(5559, Crc13.compute(allOnesMsg));

        byte[] pattern = {
            0x12, 0x34, 0x56, 0x78, (byte) 0x9A, (byte) 0xBC, (byte) 0xDE, (byte) 0xF0, 0x11, 0x00, 0x00, 0x00
        };
        pattern[9] &= (byte) 0xF8;
        assertEquals(6963, Crc13.compute(pattern));
    }

    private static byte[] bytes(int n) {
        return new byte[n];
    }
}
