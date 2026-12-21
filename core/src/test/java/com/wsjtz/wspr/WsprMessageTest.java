package com.wsjtz.wspr;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Verifies {@link Nhash} and {@link WsprMessage}'s unpack helpers against
 * real compiled {@code nhash()}/{@code unpackcall}/{@code unpackgrid}/
 * {@code unpackpfx} output (see {@code message_golden.txt}), independent
 * of any encoder -- just the arithmetic itself, on hand-picked inputs.
 */
class WsprMessageTest {
    @Test
    void nhashMatchesRealOutput() {
        assertEquals(6521, Nhash.hash("K1ABC", 146));
        assertEquals(18391, Nhash.hash("W9XYZ", 146));
        assertEquals(19096, Nhash.hash("KA9Q", 146));
        assertEquals(28586, Nhash.hash("N0CALL", 146));
    }

    @Test
    void unpackcallMatchesRealOutput() {
        assertEquals("1Q7GCJ", WsprMessage.unpackcall(12345678));
    }

    @Test
    void unpackgridMatchesRealOutput() {
        assertEquals("PO20", WsprMessage.unpackgrid(640064));
    }

    @Test
    void unpackpfxMatchesRealOutput() {
        assertEquals("0XD/K1ABC ", WsprMessage.unpackpfx(1234, "K1ABC "));
    }
}
