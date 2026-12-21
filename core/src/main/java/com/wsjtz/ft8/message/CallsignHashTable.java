package com.wsjtz.ft8.message;

import java.util.Arrays;

/**
 * Port of WSJT-Z's callsign-hashing subsystem
 * ({@code lib/77bit/packjt77.f90}'s {@code ihashcall}, {@code save_hash_call},
 * {@code hash10}/{@code hash12}/{@code hash22}).
 *
 * <p>Any station's callsign that doesn't fit the standard 28-bit encoding
 * (e.g. an unusual compound call) is instead sent as a 22-bit hash of
 * itself; the receiver can only turn that back into readable text if it has
 * already seen -- and recorded -- the full callsign in a previous message.
 * This table is that record.
 *
 * <p>Deliberate deviation from the original: the Fortran version keeps this
 * state in module-level (effectively global) arrays, shared by the whole
 * running program. This port makes it instance state instead, so independent
 * decode sessions don't share a table -- behaviorally equivalent for a
 * single session, and safer for multiple.
 */
public final class CallsignHashTable {
    private static final String CHARSET = " 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ/";
    private static final int MAX_HASH = 1000;

    private final String[] calls10 = new String[1024];
    private final String[] calls12 = new String[4096];
    private final String[] calls22 = new String[MAX_HASH];
    private final int[] ihash22 = new int[MAX_HASH];
    private int nzhash = 0;

    public CallsignHashTable() {
        Arrays.fill(ihash22, -1);
    }

    /**
     * Port of {@code ihashcall(c0, m)}: a 64-bit multiply-and-shift hash of
     * the first 11 characters of {@code c13}, truncated to the top {@code m}
     * bits. Overflow during the multiply is intentional two's-complement
     * wraparound, matching Fortran's {@code integer*8} arithmetic exactly --
     * {@code long} does the same thing in Java, so no special handling is
     * needed.
     */
    public static int hash(String c13, int m) {
        long n8 = 0;
        for (int i = 0; i < 11; i++) {
            char c = i < c13.length() ? c13.charAt(i) : ' ';
            int j = CHARSET.indexOf(c); // -1 if absent, matching Fortran's index(...)-1
            n8 = 38 * n8 + j;
        }
        long product = 47055833459L * n8;
        // Fortran's ishft with a negative shift is a logical (zero-fill) right
        // shift -- Java's >>> on a long matches that exactly.
        return (int) (product >>> (64 - m));
    }

    /** Port of {@code hash10}: look up a 10-bit hash, or "&lt;...&gt;" if unknown. */
    public String lookup10(int n10) {
        if (n10 < 0 || n10 > 1023) {
            return "<...>";
        }
        String c = calls10[n10];
        return (c != null && !c.isEmpty()) ? "<" + c + ">" : "<...>";
    }

    /** Port of {@code hash12}: look up a 12-bit hash, or "&lt;...&gt;" if unknown. */
    public String lookup12(int n12) {
        if (n12 < 0 || n12 > 4095) {
            return "<...>";
        }
        String c = calls12[n12];
        return (c != null && !c.isEmpty()) ? "<" + c + ">" : "<...>";
    }

    /** Port of {@code hash22}: look up a 22-bit hash, or "&lt;...&gt;" if unknown. */
    public String lookup22(int n22) {
        for (int i = 0; i < nzhash; i++) {
            if (ihash22[i] == n22) {
                return "<" + calls22[i] + ">";
            }
        }
        return "<...>";
    }

    /**
     * Port of {@code save_hash_call}: records a callsign (optionally given
     * already wrapped in "&lt;...&gt;") into all three lookup tables, so a
     * later hashed reference to it can be resolved back to readable text.
     */
    public void save(String c13raw) {
        String cw = c13raw;
        if (cw.isEmpty() || cw.charAt(0) == ' ' || cw.startsWith("<...>")) {
            return;
        }
        if (cw.charAt(0) == '<') {
            cw = cw.substring(1);
        }
        int gt = cw.indexOf('>');
        if (gt >= 0) {
            cw = cw.substring(0, gt);
        }
        if (cw.trim().length() < 3) {
            return;
        }

        int n10 = hash(cw, 10);
        if (n10 >= 0 && n10 <= 1023) {
            calls10[n10] = cw;
        }

        int n12 = hash(cw, 12);
        if (n12 >= 0 && n12 <= 4095) {
            calls12[n12] = cw;
        }

        int n22 = hash(cw, 22);
        for (int i = 0; i < nzhash; i++) {
            if (ihash22[i] == n22) {
                calls22[i] = cw; // existing entry: keep it the most recently seen
                return;
            }
        }
        // New entry: shift everything down to make room at the top (MRU).
        int last = Math.min(nzhash, MAX_HASH - 1);
        System.arraycopy(ihash22, 0, ihash22, 1, last);
        System.arraycopy(calls22, 0, calls22, 1, last);
        ihash22[0] = n22;
        calls22[0] = cw;
        if (nzhash < MAX_HASH) {
            nzhash++;
        }
    }
}
