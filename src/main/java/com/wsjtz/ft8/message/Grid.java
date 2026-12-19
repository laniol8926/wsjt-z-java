package com.wsjtz.ft8.message;

/**
 * Port of WSJT-Z's 4-character Maidenhead grid codec: {@code to_grid4} (the
 * decode direction) from {@code lib/77bit/packjt77.f90}, plus the matching
 * encode arithmetic that the original leaves inlined in {@code pack77_1}
 * rather than factoring into its own subroutine.
 */
public final class Grid {
    private Grid() {}

    /** Port of the {@code is_grid4} statement function in {@code pack77_1}. */
    public static boolean isGrid4(String s) {
        if (s == null || s.length() != 4) {
            return false;
        }
        char c1 = s.charAt(0);
        char c2 = s.charAt(1);
        char c3 = s.charAt(2);
        char c4 = s.charAt(3);
        return c1 >= 'A' && c1 <= 'R' && c2 >= 'A' && c2 <= 'R'
                && c3 >= '0' && c3 <= '9' && c4 >= '0' && c4 <= '9';
    }

    public static int toCode(String grid4) {
        int j1 = (grid4.charAt(0) - 'A') * 18 * 10 * 10;
        int j2 = (grid4.charAt(1) - 'A') * 10 * 10;
        int j3 = (grid4.charAt(2) - '0') * 10;
        int j4 = (grid4.charAt(3) - '0');
        return j1 + j2 + j3 + j4;
    }

    /** Port of {@code to_grid4}; returns null where the original sets {@code ok=.false.}. */
    public static String fromCode(int code) {
        int n = code;
        int j1 = n / (18 * 10 * 10);
        if (j1 < 0 || j1 > 17) return null;
        n -= j1 * 18 * 10 * 10;
        int j2 = n / (10 * 10);
        if (j2 < 0 || j2 > 17) return null;
        n -= j2 * 10 * 10;
        int j3 = n / 10;
        if (j3 < 0 || j3 > 9) return null;
        int j4 = n - j3 * 10;
        if (j4 < 0 || j4 > 9) return null;
        return "" + (char) ('A' + j1) + (char) ('A' + j2) + (char) ('0' + j3) + (char) ('0' + j4);
    }
}
