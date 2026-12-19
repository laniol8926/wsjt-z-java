package com.wsjtz.ft8.message;

import java.util.Optional;

/**
 * Port of WSJT-Z's {@code lib/77bit/packjt77.f90} top-level {@code pack77}/
 * {@code unpack77}, scoped to Type 1/2 standard messages ({@link
 * StandardMessage}) plus the free-text fallback ({@link FreeText}) -- see
 * the phase 2 plan for the message types explicitly out of scope
 * (DXpedition mode, ARRL Field Day, RTTY contest, EU VHF contest,
 * telemetry). A message that would have matched one of those in the
 * original instead falls through to free-text encoding here, same as the
 * original's own fallback when nothing else matches.
 *
 * <p>Holds a {@link CallsignHashTable} for the lifetime of one instance,
 * matching the stateful nature of the original (a station's callsign is
 * remembered across messages so a later hashed reference to it can be
 * resolved).
 */
public final class Packjt77 {
    private final CallsignHashTable hashTable;

    public Packjt77() {
        this(new CallsignHashTable());
    }

    /** Shares an existing table instead of starting a fresh one -- for a
     * decode session covering several candidates/messages that should all
     * see each other's hashed callsigns, same as the original's
     * module-level table shared across one running program. */
    public Packjt77(CallsignHashTable hashTable) {
        this.hashTable = hashTable;
    }

    public static final class PackResult {
        public final int i3;
        public final int n3;
        public final int[] bits; // 77 bits, 0/1

        PackResult(int i3, int n3, int[] bits) {
            this.i3 = i3;
            this.n3 = n3;
            this.bits = bits;
        }
    }

    /** Port of {@code pack77}. */
    public PackResult pack(String msg0) {
        MessageSplitter.Result split = MessageSplitter.split(msg0);

        Optional<StandardMessage.PackResult> standard =
                StandardMessage.tryPack(split.nwords, split.words, hashTable);
        if (standard.isPresent()) {
            StandardMessage.PackResult r = standard.get();
            return new PackResult(r.i3, r.n3, r.bits);
        }

        int[] bits = new int[77];
        int[] textBits = FreeText.pack(msg0.trim());
        System.arraycopy(textBits, 0, bits, 0, 71);
        // i3=0, n3=0 for free text: the trailing 6 bits stay zero.
        return new PackResult(0, 0, bits);
    }

    public static final class UnpackResult {
        public final String message;
        public final boolean success;

        UnpackResult(String message, boolean success) {
            this.message = message;
            this.success = success;
        }
    }

    /** Port of {@code unpack77} (always as {@code nrx=1}, "unpacking a
     * received message" -- this port doesn't track mycall13/dxcall13). */
    public UnpackResult unpack(int[] bits77) {
        int n3 = (bits77[71] << 2) | (bits77[72] << 1) | bits77[73];
        int i3 = (bits77[74] << 2) | (bits77[75] << 1) | bits77[76];

        if (i3 == 0 && n3 == 0) {
            int[] textBits = new int[71];
            System.arraycopy(bits77, 0, textBits, 0, 71);
            String msg = FreeText.unpack(textBits);
            return msg.isEmpty() ? new UnpackResult("", false) : new UnpackResult(msg, true);
        }

        if (i3 == 1 || i3 == 2) {
            StandardMessage.UnpackResult r = StandardMessage.unpack(bits77, i3, hashTable);
            return new UnpackResult(r.message, r.success);
        }

        return new UnpackResult("", false);
    }
}
