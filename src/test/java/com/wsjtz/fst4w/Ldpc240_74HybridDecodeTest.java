package com.wsjtz.fst4w;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link Ldpc240_74Decoder}'s hybrid bp+OSD overload against a
 * real signal (a real {@code encode240_74} codeword with 4 confidently-
 * wrong injected bits, magnitude 5.0) where bp alone fails exactly as
 * the real BP-only path does, and the hybrid call ({@code
 * maxOsd=2,norder=3} -- the real decoder's own unconditional values)
 * recovers it via OSD's second saved bp snapshot, matching real
 * compiled {@code decode240_74} output exactly -- including its
 * recompute of {@code nHardError} from the original channel llr after
 * the successful OSD attempt (5 -> 4 here, a real change, not a
 * rounding artifact).
 */
class Ldpc240_74HybridDecodeTest {
    private static final int[] MESSAGE74 = parseBits("10011111111001011001111111111011011111000000100000111010011000110101001010");

    private static final double[] LLR = {
        2.1335, -1.9607, -1.4138, 1.8398, 1.6826, 1.3964, 1.2317, 1.6443,
        1.5426, 1.3124, 1.0673, -1.7568, -1.5696, 1.8620, -2.3505, 1.5121,
        1.6001, -1.6822, -1.5164, 1.4271, 1.2743, 0.9056, 1.8761, 1.8129,
        2.1026, 1.5668, 1.5573, 1.5885, 2.0067, -1.4720, 1.6895, 1.7520,
        -1.6567, 1.3081, 1.5087, 1.9706, 1.4971, 1.9552, -1.8366, -2.0622,
        -1.4957, -1.8152, -2.1844, -1.1038, 1.8549, -1.6561, -1.4924, -1.4881,
        -1.7374, -1.2891, 1.2691, 1.2400, 1.3961, -1.5972, 1.3957, -1.3752,
        -1.7636, 1.3198, 1.7391, -1.6127, 5.0000, -1.5813, 1.7307, 1.7705,
        -1.8492, 1.4983, -1.9291, 1.9113, -1.0720, -1.5746, 1.7290, 5.0000,
        1.3508, -1.5164, 1.7577, 1.6382, -1.3137, 1.3720, -1.6754, -1.6385,
        1.1996, -1.1918, -1.5739, -1.1745, -2.1121, 1.1847, 1.0293, 1.8182,
        -1.4761, 1.9886, 1.4156, -1.4507, 1.3601, -1.3498, 2.0031, 1.0692,
        -1.6632, -1.6890, 1.5359, -1.3169, 2.1896, -1.6971, -1.2600, 5.0000,
        -1.5369, 1.2698, 1.0823, -1.8789, 1.7992, 1.9447, -1.4573, -1.4780,
        1.7834, -2.0690, 1.8814, -1.6169, 1.1581, 1.2522, 1.5486, -1.5096,
        -2.1898, -1.9006, 1.6020, -1.1921, 1.4351, -1.3053, -1.3756, 1.9507,
        -1.0388, 1.9290, -2.2685, 1.8566, 2.0337, -1.4908, -1.7909, 1.3566,
        -1.5585, 1.5895, 1.6307, 1.4950, 1.9719, -1.7036, -1.3366, 1.8532,
        -1.7231, -1.5767, -1.4954, -1.4097, -1.4310, 1.9683, -1.9627, -2.0534,
        -1.5536, 1.6761, 5.0000, -1.4233, 1.3110, -1.1497, 1.7543, 1.4963,
        -1.4634, 1.4858, -1.6275, 1.9126, 1.6342, -1.8756, 1.5871, -1.4066,
        -1.9535, -1.3277, -1.4979, 1.3476, 1.5950, -1.6988, 1.4662, 1.1602,
        1.5478, 1.6016, -1.7762, -1.3430, 1.3382, -1.1534, -1.9450, -1.5083,
        -1.8511, 1.5722, -1.3739, 1.6767, 1.3110, 2.0839, -1.5593, -1.6985,
        1.5377, 1.4008, -1.3582, 1.6217, 1.6286, -2.1688, -1.6134, -2.4579,
        -1.3169, -1.9402, 1.4442, -1.4469, 1.3866, -1.8088, -1.8072, 1.3956,
        -1.8150, 1.5797, 2.0100, 0.9956, -1.5847, -1.1727, -2.0218, -1.6668,
        2.0250, -1.8475, -1.0902, 1.7152, -1.5461, 1.5964, -1.7568, 1.5354,
        -0.9984, 1.9050, -1.6818, -1.7273, 1.9242, -1.4764, -1.3275, 1.2585,
        -1.6849, -1.3835, 1.5448, -1.4936, 2.1472, 1.0552, -2.0247, 2.2931,
    };

    @Test
    void bpAloneFailsOnThisSignal() {
        Ldpc240_74Decoder.Result result = Ldpc240_74Decoder.decode(LLR, new int[240]);
        assertFalse(result.success);
    }

    @Test
    void hybridBpPlusOsdRecoversTheMessage() {
        Ldpc240_74Decoder.Result result = Ldpc240_74Decoder.decode(LLR, new int[240], 2, 3);
        assertTrue(result.success);
        assertEquals(4, result.nHardError);
        assertArrayEquals(MESSAGE74, result.message74);
    }

    private static int[] parseBits(String s) {
        int[] bits = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            bits[i] = s.charAt(i) - '0';
        }
        return bits;
    }
}
