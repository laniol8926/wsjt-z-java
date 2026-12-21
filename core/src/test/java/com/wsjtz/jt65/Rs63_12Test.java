package com.wsjtz.jt65;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Self-contained round-trip sanity check for {@link Rs63_12} (encode then
 * decode, with and without injected errors), before verifying against
 * real compiled output. A (63,12) RS code with 51 parity symbols should
 * correct up to 25 symbol errors with no erasures.
 */
class Rs63_12Test {
    @Test
    void roundTripsCleanly() {
        Rs63_12 rs = new Rs63_12();
        int[] data = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};
        int[] parity = rs.encode(data);
        assertEquals(51, parity.length);

        int[] codeword = new int[63];
        System.arraycopy(parity, 0, codeword, 0, 51);
        System.arraycopy(data, 0, codeword, 51, 12);

        Rs63_12.Result result = rs.decode(codeword, new int[0], 0);
        assertEquals(0, result.nErr);
        assertArrayEquals(codeword, result.data);
    }

    @Test
    void correctsInjectedErrors() {
        Rs63_12 rs = new Rs63_12();
        int[] data = {5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55, 60};
        int[] parity = rs.encode(data);
        int[] codeword = new int[63];
        System.arraycopy(parity, 0, codeword, 0, 51);
        System.arraycopy(data, 0, codeword, 51, 12);

        int[] corrupted = codeword.clone();
        corrupted[0] ^= 7;
        corrupted[10] ^= 3;
        corrupted[30] ^= 15;
        corrupted[50] ^= 1;
        corrupted[62] ^= 9;

        Rs63_12.Result result = rs.decode(corrupted, new int[0], 0);
        assertEquals(5, result.nErr);
        assertArrayEquals(codeword, result.data);
    }

    @Test
    void reportsFailureWhenUncorrectable() {
        Rs63_12 rs = new Rs63_12();
        int[] data = new int[12];
        int[] parity = rs.encode(data);
        int[] codeword = new int[63];
        System.arraycopy(parity, 0, codeword, 0, 51);
        System.arraycopy(data, 0, codeword, 51, 12);

        int[] corrupted = codeword.clone();
        for (int i = 0; i < 40; i++) {
            corrupted[i] ^= (i % 63) + 1;
        }

        Rs63_12.Result result = rs.decode(corrupted, new int[0], 0);
        assertEquals(-1, result.nErr);
    }
}
