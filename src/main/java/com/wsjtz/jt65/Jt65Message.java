package com.wsjtz.jt65;

/**
 * Port of the unpack direction of {@code lib/packjt.f90}: {@code
 * unpackmsg}/{@code unpackcall}/{@code unpackgrid}/{@code unpacktext}.
 * JT65's own, older message format (12 six-bit symbols), unrelated to
 * {@code packjt77}'s 77-bit format used by FT8/FT4.
 *
 * <p>Only the <em>unpack</em> direction is ported: this project only
 * decodes, and the only place the real decoder calls the <em>pack</em>
 * direction (encode a-priori message candidates for AP decoding) is
 * explicitly out of scope (see the project README). The JT65v2 compound-
 * callsign prefix/suffix extensions ({@code getpfx2}/{@code grid2k}, only
 * reachable when a message's packed grid value falls in a narrow special
 * range) are also out of scope, matching phase 2's exclusion of
 * {@code packjt77}'s own compound-callsign extensions.
 */
final class Jt65Message {
    private static final int NBASE = 37 * 36 * 10 * 27 * 27 * 27;
    private static final char[] ALPHABET = {
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D', 'E',
        'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'R', 'S', 'T',
        'U', 'V', 'W', 'X', 'Y', 'Z', ' '
    };
    private static final char[] TEXT_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ +-./?".toCharArray();

    private Jt65Message() {}

    static final class Unpacked {
        final boolean success;
        final String message; // 22 chars, valid iff success

        Unpacked(boolean success, String message) {
            this.success = success;
            this.message = message;
        }

        static Unpacked failure() {
            return new Unpacked(false, null);
        }
    }

    /** @param dat 12 six-bit symbols (0-63 each) */
    static Unpacked unpack(int[] dat) {
        int nc1 = (dat[0] << 22) + (dat[1] << 16) + (dat[2] << 10) + (dat[3] << 4) + ((dat[4] >> 2) & 15);
        int nc2 = ((dat[4] & 3) << 26) + (dat[5] << 20) + (dat[6] << 14) + (dat[7] << 8) + (dat[8] << 2)
                + ((dat[9] >> 4) & 3);
        int ng = ((dat[9] & 15) << 12) + (dat[10] << 6) + dat[11];

        if (ng >= 32768) {
            return new Unpacked(true, unpackText(nc1, nc2, ng));
        }

        UnpackedCall call1 = unpackcall(nc1);
        String c1 = call1.call;
        boolean cqnnn = false;
        if (call1.iv2 == 0) {
            if (nc1 == NBASE + 1) {
                c1 = "CQ    ";
            }
            if (nc1 == NBASE + 2) {
                c1 = "QRZ   ";
            }
            int nfreq = nc1 - NBASE - 3;
            if (nfreq >= 0 && nfreq <= 999) {
                c1 = String.format("CQ %03d", nfreq);
                cqnnn = true;
            }
        }

        UnpackedCall call2 = unpackcall(nc2);
        String c2 = call2.call;
        String grid = unpackgrid(ng);
        if (grid == null) {
            return Unpacked.failure();
        }

        if (call1.iv2 > 0 || call2.iv2 > 0) {
            // JT65v2 compound-callsign prefix/suffix messages: out of scope.
            return Unpacked.failure();
        }

        StringBuilder msg = new StringBuilder();
        if (cqnnn) {
            msg.append(trimTrailing(padTo(c1, 12)));
        } else {
            msg.append(trimTrailing(padTo(c1, 12))).append(' ');
            msg.append(trimTrailing(padTo(c2, 12))).append(' ');
            msg.append(grid.stripTrailing());
        }

        String result = msg.toString();
        if (result.startsWith("CQ9DX ")) {
            result = "CQ DX " + result.substring(6);
        }
        if (result.length() >= 5 && result.startsWith("E9") && isUpper(result.charAt(2))
                && isUpper(result.charAt(3)) && result.charAt(4) == ' ') {
            result = "CQ " + result.substring(2);
        }
        if (result.length() >= 6 && result.startsWith("CQ 00") && Character.isDigit(result.charAt(5))) {
            result = "CQ " + result.substring(5);
        }
        return new Unpacked(true, result);
    }

    private static boolean isUpper(char c) {
        return c >= 'A' && c <= 'Z';
    }

    private static String padTo(String s, int n) {
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() < n) {
            sb.append(' ');
        }
        return sb.toString();
    }

    private static String trimTrailing(String s) {
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == ' ') {
            end--;
        }
        return s.substring(0, end);
    }

    private static final class UnpackedCall {
        final String call;
        final int iv2;

        UnpackedCall(String call, int iv2) {
            this.call = call;
            this.iv2 = iv2;
        }
    }

    private static UnpackedCall unpackcall(int ncallIn) {
        if (ncallIn >= 262177560) {
            return new UnpackedCall("......", 7); // out-of-range: treat as v2/unsupported
        }
        int n = ncallIn;
        char[] word = new char[6];
        int i = n % 27 + 10;
        word[5] = ALPHABET[i];
        n = n / 27;
        i = n % 27 + 10;
        word[4] = ALPHABET[i];
        n = n / 27;
        i = n % 27 + 10;
        word[3] = ALPHABET[i];
        n = n / 27;
        i = n % 10;
        word[2] = ALPHABET[i];
        n = n / 10;
        i = n % 36;
        word[1] = ALPHABET[i];
        n = n / 36;
        i = n;
        word[0] = ALPHABET[i];

        int start = 0;
        while (start < 5 && word[start] == ' ') {
            start++;
        }
        String result = new String(word, start, 6 - start);
        if (result.startsWith("3D0")) {
            result = "3DA0" + result.substring(3);
        }
        if (result.charAt(0) == 'Q' && isUpper(result.charAt(1))) {
            result = "3X" + result.substring(1);
        }
        return new UnpackedCall(result, 0);
    }

    /** @return {@code null} if {@code ng} is out of range */
    static String unpackgrid(int ngIn) {
        final int ngbase = 180 * 180;
        if (ngIn < 32400) {
            int dlat = (ngIn % 180) - 90;
            int dlong = (ngIn / 180) * 2 - 180 + 2;
            String grid = deg2grid4(dlong, dlat);
            if (grid.startsWith("KA")) {
                int n = Integer.parseInt(grid.substring(2)) - 50;
                return n < 0 ? "-" + String.format("%02d", -n) : String.format("+%02d", n);
            } else if (grid.startsWith("LA")) {
                int n = Integer.parseInt(grid.substring(2)) - 50;
                return n < 0 ? "R-" + String.format("%02d", -n) : "R+" + String.format("%02d", n);
            }
            return grid;
        }

        int n = ngIn - ngbase - 1;
        if (n >= 1 && n <= 30) {
            return String.format("-%02d", n);
        } else if (n >= 31 && n <= 60) {
            return String.format("R-%02d", n - 30);
        } else if (n == 61) {
            return "RO";
        } else if (n == 62) {
            return "RRR";
        } else if (n == 63) {
            return "73";
        }
        return null;
    }

    /** Port of {@code lib/deg2grid.f90}, 4-character portion only
     * (subsquare letters, the 5th/6th characters, are not needed here). */
    private static String deg2grid4(int dlongIn, double dlat) {
        double dlong = dlongIn;
        if (dlong < -180.0) {
            dlong += 360.0;
        }
        if (dlong > 180.0) {
            dlong -= 360.0;
        }
        int nlong = (int) (60.0 * (180.0 - dlong) / 5.0);
        int longField = nlong / 240;
        int longSquare = (nlong - 240 * longField) / 24;

        int nlat = (int) (60.0 * (dlat + 90) / 2.5);
        int latField = nlat / 240;
        int latSquare = (nlat - 240 * latField) / 24;

        char c1 = (char) ('A' + longField);
        char c2 = (char) ('A' + latField);
        char c3 = (char) ('0' + longSquare);
        char c4 = (char) ('0' + latSquare);
        return "" + c1 + c2 + c3 + c4;
    }

    private static String unpackText(int nc1aIn, int nc2aIn, int nc3aIn) {
        int nc1 = nc1aIn;
        int nc2 = nc2aIn;
        int nc3 = nc3aIn & 32767;
        if ((nc1 & 1) != 0) {
            nc3 += 32768;
        }
        nc1 = nc1 / 2;
        if ((nc2 & 1) != 0) {
            nc3 += 65536;
        }
        nc2 = nc2 / 2;

        char[] msg = new char[22];
        java.util.Arrays.fill(msg, ' ');
        for (int i = 4; i >= 0; i--) {
            int j = nc1 % 42;
            msg[i] = TEXT_ALPHABET[j];
            nc1 = nc1 / 42;
        }
        for (int i = 9; i >= 5; i--) {
            int j = nc2 % 42;
            msg[i] = TEXT_ALPHABET[j];
            nc2 = nc2 / 42;
        }
        for (int i = 12; i >= 10; i--) {
            int j = nc3 % 42;
            msg[i] = TEXT_ALPHABET[j];
            nc3 = nc3 / 42;
        }
        return new String(msg);
    }
}
