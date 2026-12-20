package com.wsjtz.q65;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wsjtz.ft8.message.Packjt77;
import org.junit.jupiter.api.Test;

class Q65MessageTest {
    @Test
    void unpacksTheGoldenMessageSymbols() {
        int[] message = {2, 27, 55, 35, 20, 6, 5, 9, 55, 0, 33, 22, 18};
        Packjt77.UnpackResult result = Q65Message.unpack(message, new Packjt77());
        assertTrue(result.success);
        assertEquals("K1ABC W9XYZ EN37", result.message);
    }
}
