package com.wsjtz.ft8.message;

/**
 * Port of WSJT-Z's {@code lib/chkcall.f90} ({@link #check}) and
 * {@code lib/77bit/packjt77.f90}'s {@code callok} function ({@link #callOk}).
 */
public final class Callsign {
    private Callsign() {}

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isUpperLetter(char c) {
        return c >= 'A' && c <= 'Z';
    }

    private static boolean isLetterAnyCase(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
    }

    public static final class CheckResult {
        public final String baseCall; // 6 characters, space-padded, as in the original
        public final boolean ok;

        CheckResult(String baseCall, boolean ok) {
            this.baseCall = baseCall;
            this.ok = ok;
        }
    }

    /**
     * Port of {@code chkcall}: checks whether {@code w} could be a valid
     * standard or compound callsign, returning its base call (without a
     * "/P"/"/R"-style suffix or prefix) alongside the result.
     */
    public static CheckResult check(String w) {
        int n1 = w.trim().length();
        String bc = pad6(w.length() >= 6 ? w.substring(0, 6) : w);

        if (n1 > 11) return new CheckResult(bc, false);
        if (w.indexOf('.') >= 0) return new CheckResult(bc, false);
        if (w.indexOf('+') >= 0) return new CheckResult(bc, false);
        if (w.indexOf('-') >= 0) return new CheckResult(bc, false);
        if (w.indexOf('?') >= 0) return new CheckResult(bc, false);

        int i0 = w.indexOf('/') + 1; // Fortran 1-indexed position, 0 if absent
        if (n1 > 6 && i0 <= 0) return new CheckResult(bc, false);

        if (Math.max(i0 - 1, n1 - i0) > 6) return new CheckResult(bc, false);
        if (i0 >= 2 && i0 <= n1 - 1) {
            if (i0 - 1 <= n1 - i0) {
                bc = pad6(w.substring(i0, n1));
            } else {
                bc = pad6(w.substring(0, i0 - 1));
            }
        }

        if (!isUpperLetter(bc.charAt(0)) && !isUpperLetter(bc.charAt(1))) {
            return new CheckResult(bc, false);
        }
        if (bc.charAt(0) == 'Q' && !bc.startsWith("QU1RK")) {
            return new CheckResult(bc, false);
        }

        int i1 = 0;
        if (isDigit(bc.charAt(1))) i1 = 2;
        if (isDigit(bc.charAt(2))) i1 = 3;
        if (i1 == 0) return new CheckResult(bc, false);

        int nbc = bc.trim().length();
        if (i1 == nbc) return new CheckResult(bc, false);
        int n = 0;
        for (int i = i1 + 1; i <= nbc; i++) {
            char ch = bc.charAt(i - 1);
            if (ch < 'A' || ch > 'Z') return new CheckResult(bc, false);
            n++;
        }
        return new CheckResult(bc, n >= 1 && n <= 3);
    }

    /**
     * Port of {@code callok}: a looser, structural check (digit in the 2nd
     * or 3rd position, letter prefix, all-letter suffix) used to validate a
     * freshly-decoded standard callsign before trusting it.
     */
    public static boolean callOk(String word) {
        int n = word.trim().length();
        if (n < 3) return false;
        if (word.charAt(0) == 'Q') return false;

        int i0 = 0;
        for (int i = n; i >= 1; i--) {
            if (isDigit(word.charAt(i - 1))) {
                i0 = i;
                break;
            }
        }
        if (i0 != 2 && i0 != 3) return false;

        String pfx = word.substring(0, i0 - 1);
        String sfx = word.substring(i0, n);

        int nlp = 0;
        for (int i = 0; i < pfx.length(); i++) {
            if (isLetterAnyCase(pfx.charAt(i))) nlp++;
        }
        if (nlp == 0) return false;

        int nls = 0;
        for (int i = 0; i < sfx.length(); i++) {
            if (isLetterAnyCase(sfx.charAt(i))) nls++;
        }
        return nls >= sfx.length();
    }

    private static String pad6(String s) {
        if (s.length() >= 6) return s.substring(0, 6);
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() < 6) sb.append(' ');
        return sb.toString();
    }
}
