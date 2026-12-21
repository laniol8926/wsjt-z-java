package com.wsjtz.ft8.message;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import com.wsjtz.ft8.ldpc.Ldpc174_91Decoder;
import com.wsjtz.ft8.ldpc.Ldpc174_91Encoder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Verifies the Java packjt77 port against real golden vectors captured by
 * compiling and running WSJT-Z's actual Fortran pack77/unpack77/pack28/
 * unpack28 (via gfortran, linked against the real module) -- not
 * hand-derived expected values. See
 * src/test/resources/packjt77_golden.txt's generation notes.
 */
class Packjt77RoundTripTest {

    private static final List<String> LINES = readFixtureLines();

    static List<MessageCase> messageCases() {
        List<MessageCase> cases = new ArrayList<>();
        for (int i = 0; i < LINES.size(); i++) {
            if (LINES.get(i).startsWith("### message: ")) {
                String text = LINES.get(i).substring("### message: ".length());
                int i3 = parseIntValue(LINES.get(i + 1));
                int n3 = parseIntValue(LINES.get(i + 2));
                String c77 = LINES.get(i + 4);
                boolean success = LINES.get(i + 5).endsWith("T");
                String unpacked = LINES.get(i + 7);
                cases.add(new MessageCase(text, i3, n3, c77, success, unpacked));
            }
        }
        return cases;
    }

    @ParameterizedTest
    @MethodSource("messageCases")
    void packMatchesTheRealEncoder(MessageCase c) {
        Packjt77 codec = new Packjt77();
        Packjt77.PackResult result = codec.pack(c.text);
        assertEquals(c.i3, result.i3, "i3 for: " + c.text);
        assertEquals(c.n3, result.n3, "n3 for: " + c.text);
        assertArrayEquals(parseBits(c.c77), result.bits, "bits for: " + c.text);
    }

    @ParameterizedTest
    @MethodSource("messageCases")
    void unpackMatchesTheRealDecoder(MessageCase c) {
        Packjt77 codec = new Packjt77();
        Packjt77.UnpackResult result = codec.unpack(parseBits(c.c77));
        assertEquals(c.success, result.success, "success for: " + c.text);
        if (c.success) {
            assertEquals(c.unpacked, result.message, "unpacked text for: " + c.text);
        }
    }

    @Test
    void endToEndThroughTheRealMessageRoundTripsCorrectly() {
        // "CQ K1ABC FN20" packed, then unpacked directly (this port's own
        // pack/unpack, no LDPC layer involved -- the LDPC round trip itself
        // is exercised separately by phase 1's own tests plus the Fortran
        // golden-vector harness used to generate this fixture).
        Packjt77 codec = new Packjt77();
        Packjt77.PackResult packed = codec.pack("CQ K1ABC FN20");
        Packjt77.UnpackResult unpacked = codec.unpack(packed.bits);
        assertTrue(unpacked.success);
        assertEquals("CQ K1ABC FN20", unpacked.message);
    }

    @Test
    void fullPipelineThroughTheRealLdpcLayerRecoversTheOriginalMessage() {
        // The actual phase-2 milestone: a human-readable message survives
        // pack -> LDPC encode -> injected bit errors -> LDPC decode -> unpack,
        // combining this phase's packjt77 port with phase 1's LDPC port --
        // matching the end-to-end scenario captured in the Fortran golden
        // vectors (nharderror=7 there).
        Packjt77 codec = new Packjt77();
        Packjt77.PackResult packed = codec.pack("CQ K1ABC FN20");

        int[] message77 = new int[77];
        System.arraycopy(packed.bits, 0, message77, 0, 77);
        int[] codeword = Ldpc174_91Encoder.encode(message77);

        double[] llr = new double[174];
        for (int i = 0; i < 174; i++) {
            llr[i] = 4.0 * (2.0 * codeword[i] - 1.0);
        }
        for (int i = 0; i < 174; i += 25) {
            llr[i] = -llr[i];
        }

        Ldpc174_91Decoder.Result decoded = Ldpc174_91Decoder.decode(llr, new int[174]);
        assertTrue(decoded.success);
        assertEquals(7, decoded.nHardError);

        int[] decodedMessage77 = java.util.Arrays.copyOf(decoded.message91, 77);
        Packjt77.UnpackResult unpacked = codec.unpack(decodedMessage77);
        assertTrue(unpacked.success);
        assertEquals("CQ K1ABC FN20", unpacked.message);
    }

    @Test
    void pack28StandardCallsignRoundTrips() {
        CallsignHashTable table = new CallsignHashTable();
        int n28 = Pack28.pack("K1ABC", table);
        assertEquals(10214965, n28);
        Pack28.UnpackResult r = Pack28.unpack(n28, table);
        assertTrue(r.success);
        assertEquals("K1ABC", r.callsign);
    }

    @Test
    void pack28SpecialTokensRoundTrip() {
        CallsignHashTable table = new CallsignHashTable();
        assertEquals(2, Pack28.pack("CQ ", table));
        assertEquals(0, Pack28.pack("DE ", table));
        assertEquals("CQ", Pack28.unpack(2, table).callsign);
        assertEquals("DE", Pack28.unpack(0, table).callsign);
    }

    @Test
    void pack28NonstandardCallsignHashesAndResolves() {
        CallsignHashTable table = new CallsignHashTable();
        int n28 = Pack28.pack("VP8PJ/MM", table);
        assertEquals(5686769, n28);
        Pack28.UnpackResult r = Pack28.unpack(n28, table);
        assertTrue(r.success);
        assertEquals("<VP8PJ/MM>", r.callsign);
    }

    private static int parseIntValue(String line) {
        return Integer.parseInt(line.substring(line.indexOf('=') + 1));
    }

    private static int[] parseBits(String line) {
        int[] bits = new int[line.length()];
        for (int i = 0; i < line.length(); i++) {
            bits[i] = line.charAt(i) - '0';
        }
        return bits;
    }

    static final class MessageCase {
        final String text;
        final int i3;
        final int n3;
        final String c77;
        final boolean success;
        final String unpacked;

        MessageCase(String text, int i3, int n3, String c77, boolean success, String unpacked) {
            this.text = text;
            this.i3 = i3;
            this.n3 = n3;
            this.c77 = c77;
            this.success = success;
            this.unpacked = unpacked;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    private static List<String> readFixtureLines() {
        try (InputStream in = Packjt77RoundTripTest.class
                .getResourceAsStream("/packjt77_golden.txt")) {
            if (in == null) {
                throw new IllegalStateException("missing test resource packjt77_golden.txt");
            }
            return java.util.Arrays.asList(
                    new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
