package com.wsjtz.ft8.ldpc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link Ldpc174_91Decoder}'s hybrid bp+OSD overload against a real
 * compiled {@code decode174_91} run on a signal weak enough that belief
 * propagation alone (the real decoder's {@code maxosd=-1}, matching this
 * class's existing 2-argument {@code decode(llr,apmask)}) fails to converge
 * to a valid-CRC codeword, but the hybrid call ({@code maxosd=2,norder=2},
 * the real decoder's unconditional default whenever {@code ndepth != 1})
 * recovers it via OSD on its second saved bp snapshot -- the exact scenario
 * {@link Osd174_91Test#recoversMessageFromBpCleanedLlr} already verifies
 * directly, now exercised end-to-end through the full bp loop.
 */
class Ldpc174_91HybridDecodeTest {
    private static final int[] MESSAGE91 = parseBits(
            "10011101001011010011001001001111011000100111101000100000101001010010100100000010"
                    + "01001010100");
    private static final int[] CODEWORD = parseBits(
            "10011101001011010011001001001111011000100111101000100000101001010010100100000010"
                    + "01001010100110000111110001100101111100100010110011010000100110111010101100110001"
                    + "10011111100000");

    private static final double[] RAW_LLR = {
        1.783717, -1.444977, -1.453896, 1.587701, 1.489374, 1.287803, -1.423140, 1.772662,
        -1.430915, -1.606732, 1.362906, -1.383382, 1.379948, 1.489946, -1.283201, 1.591126,
        -1.481857, -1.662444, 1.585047, 1.456313, -1.701790, -1.393181, 1.702773, -1.401499,
        -1.697519, 1.693031, -1.910307, -1.550996, 1.682454, 2.143224, 1.568882, 1.615886,
        -1.494944, 1.221370, 1.359531, -1.534724, -1.762035, -1.751264, 1.943251, -2.110396,
        -1.302131, 1.307507, 1.325916, 1.750311, 1.541940, -1.578603, 1.403248, -1.144512,
        -1.705653, -1.992644, 1.401824, -1.586161, -1.301958, -1.520808, -1.146829, -1.393304,
        1.485265, -1.690727, 1.459240, -1.580674, -1.555305, 1.326306, -1.422022, 1.432294,
        -1.612217, -1.444211, 1.427668, -1.467353, 1.524965, -1.521870, -1.431968, 1.571682,
        -1.544839, -1.649413, -1.735871, -1.738069, -1.512480, -1.792846, 1.838381, -1.455787,
        -1.669720, 1.473291, -1.472614, -1.604133, 1.520555, -1.735469, 1.506225, -1.694968,
        -3.000000, -1.751570, -1.195746, 1.264729, 1.922484, -1.864282, -1.811659, -2.026338,
        -1.805041, 1.391515, 1.712657, 1.716383, 1.824343, 1.641159, -1.736006, -1.819131,
        -1.628983, 1.337167, 1.583939, -1.616101, -1.349518, 1.748864, -1.255756, 1.825745,
        1.594827, 1.570855, 1.664815, 1.652748, -1.538326, -1.448264, 1.528281, -1.708851,
        -1.694794, -1.529273, 1.377131, -1.454648, -3.000000, 1.516218, -1.652919, -1.584878,
        1.707287, 1.768969, -1.726769, 1.371914, -1.392184, -1.322316, 3.000000, -1.513124,
        1.756341, -2.084810, -1.347994, 1.743269, 1.780993, -2.083307, 1.262827, 1.903444,
        1.435156, -1.558937, 1.584307, -1.461313, 1.616226, -1.584935, 1.545683, 1.561422,
        -1.646584, -1.812174, 1.622759, 1.635496, -1.648278, -1.713880, -1.513600, 2.131129,
        1.590578, -1.514399, -1.671890, 1.769717, 1.660718, 1.734051, 1.215027, 2.024819,
        1.626370, -1.415082, -1.503904, -1.803549, -2.075689, -1.447690,
    };

    @Test
    void bpAloneFailsOnThisSignal() {
        Ldpc174_91Decoder.Result result = Ldpc174_91Decoder.decode(RAW_LLR, new int[174]);
        assertFalse(result.success);
    }

    @Test
    void hybridBpPlusOsdRecoversTheMessage() {
        Ldpc174_91Decoder.Result result = Ldpc174_91Decoder.decode(RAW_LLR, new int[174], 2, 2);
        assertTrue(result.success);
        assertEquals(3, result.nHardError);
        assertArrayEquals(MESSAGE91, result.message91);
        assertArrayEquals(CODEWORD, result.codeword);
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
