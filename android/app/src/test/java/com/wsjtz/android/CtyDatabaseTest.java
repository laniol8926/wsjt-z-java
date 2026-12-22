package com.wsjtz.android;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Parses the real bundled cty.dat (not a fixture) -- same file shipped as an Android asset. */
class CtyDatabaseTest {
    private static CtyDatabase load() throws IOException {
        File file = new File("src/main/assets/cty.dat");
        try (FileInputStream in = new FileInputStream(file)) {
            return new CtyDatabase(in);
        }
    }

    @Test
    void plainUsCallResolvesToUnitedStates() throws IOException {
        CtyDatabase.Record r = load().lookup("W1AW");
        assertEquals("United States", r.entityName);
        assertEquals("K", r.primaryPrefix);
    }

    @Test
    void canadianCallResolvesToCanada() throws IOException {
        CtyDatabase.Record r = load().lookup("VE3XYZ");
        assertEquals("Canada", r.entityName);
    }

    @Test
    void compoundCallsignUsesThePortablePrefix() throws IOException {
        // Real app's effective_prefix: a home call operating portable abroad
        // (G4ABC/VP9, home-call/location-suffix) resolves to the location
        // suffix's own DXCC entity (Bermuda), not the home call's (England).
        CtyDatabase.Record r = load().lookup("G4ABC/VP9");
        assertEquals("Bermuda", r.entityName);
    }

    @Test
    void nonPrefixSuffixIsIgnored() throws IOException {
        // "/P" is a non_prefix_suffix -- the portable marker, not a DXCC prefix --
        // so the lookup falls back to the left-hand (native) call's own prefix.
        CtyDatabase.Record r = load().lookup("G4ABC/P");
        assertEquals("England", r.entityName);
    }

    @Test
    void unknownPrefixReturnsEmptyRecord() throws IOException {
        // All-digit: no cty.dat prefix is ever a bare digit, so every
        // left-truncation in the lookup loop fails all the way down to "".
        CtyDatabase.Record r = load().lookup("000000");
        assertTrue(r.entityName.isEmpty());
    }

    @Test
    void kg4TwoByOneIsMainlandUsNotGuantanamoBay() throws IOException {
        // KG4 is Guantanamo Bay, but a 2x1/2x3-length KG4 call ("KG4ABC", 6
        // chars -- neither of Guantanamo's own 5- or 3-char call lengths) is
        // actually a mainland US contest-style callsign (AD1CCty::impl::
        // lookup_entity's special case cty.dat itself can't express).
        CtyDatabase.Record r = load().lookup("KG4ABC");
        assertEquals("United States", r.entityName);
    }

    @Test
    void kg4StandardLengthIsGuantanamoBay() throws IOException {
        CtyDatabase.Record r = load().lookup("KG4AB");
        assertEquals("Guantanamo Bay", r.entityName);
    }
}
