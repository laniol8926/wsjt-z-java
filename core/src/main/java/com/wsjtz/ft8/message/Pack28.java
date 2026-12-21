package com.wsjtz.ft8.message;

/**
 * Port of WSJT-Z's {@code lib/77bit/packjt77.f90} {@code pack28}/{@code unpack28}:
 * the 28-bit callsign codec used by standard-message encoding. Covers special
 * tokens ({@code DE}/{@code QRZ}/{@code CQ}/{@code CQ_nnn}/{@code CQ_aaaa}),
 * the 22-bit hash fallback for nonstandard/compound callsigns, and the
 * arithmetic encoding of an ordinary standard callsign.
 */
public final class Pack28 {
    private static final int NTOKENS = 2063592;
    private static final int MAX22 = 4194304;
    private static final String A1 = " 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String A2 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String A3 = "0123456789";
    private static final String A4 = " ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private Pack28() {}

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isLetter(char c) {
        return c >= 'A' && c <= 'Z';
    }

    /**
     * Port of {@code pack28}. Recording a callsign into {@code table} is a
     * real side effect of the original (every encoded callsign is
     * remembered, standard or not), not an optional extra.
     */
    public static int pack(String c13, CallsignHashTable table) {
        if (c13.startsWith("DE ")) return 0;
        if (c13.startsWith("QRZ ")) return 1;
        if (c13.startsWith("CQ ")) return 2;

        if (c13.startsWith("CQ_")) {
            int n = c13.trim().length();
            if (n >= 4 && n <= 7) {
                int nlet = 0;
                int nnum = 0;
                for (int i = 4; i <= n; i++) {
                    char c = c13.charAt(i - 1);
                    if (isLetter(c)) nlet++;
                    if (isDigit(c)) nnum++;
                }
                if (nnum == 3 && nlet == 0) {
                    int nqsy = Integer.parseInt(c13.substring(3, 3 + nnum));
                    return mask28(3 + nqsy);
                }
                if (nlet >= 1 && nlet <= 4 && nnum == 0) {
                    String c4 = rightAlign(c13.substring(3, n), 4);
                    int m = 0;
                    for (int i = 0; i < 4; i++) {
                        char c = c4.charAt(i);
                        int j = isLetter(c) ? (c - 'A' + 1) : 0;
                        m = 27 * m + j;
                    }
                    return mask28(3 + 1000 + m);
                }
            }
        }

        if (c13.startsWith("<")) {
            table.save(c13);
            int gt = c13.indexOf('>');
            String inner = c13.substring(1, gt);
            int n22 = CallsignHashTable.hash(inner, 22);
            return mask28(NTOKENS + n22);
        }

        int n = c13.trim().length();
        int iarea = 1;
        for (int i = n; i >= 2; i--) {
            if (isDigit(c13.charAt(i - 1))) {
                iarea = i;
                break;
            }
        }
        int npdig = 0;
        int nplet = 0;
        for (int i = 1; i <= iarea - 1; i++) {
            char c = c13.charAt(i - 1);
            if (isDigit(c)) npdig++;
            if (isLetter(c)) nplet++;
        }
        int nslet = 0;
        for (int i = iarea + 1; i <= n; i++) {
            if (isLetter(c13.charAt(i - 1))) nslet++;
        }

        if (iarea < 2 || iarea > 3 || nplet == 0 || npdig >= iarea - 1 || nslet > 3) {
            // Nonstandard callsign: hash it.
            table.save(c13);
            int n22 = CallsignHashTable.hash(c13, 22);
            return mask28(NTOKENS + n22);
        }

        // Standard callsign.
        table.save(c13);
        String callsign = (iarea == 2) ? " " + c13.substring(0, 5) : c13.substring(0, 6);
        int i1 = A1.indexOf(callsign.charAt(0));
        int i2 = A2.indexOf(callsign.charAt(1));
        int i3 = A3.indexOf(callsign.charAt(2));
        int i4 = A4.indexOf(callsign.charAt(3));
        int i5 = A4.indexOf(callsign.charAt(4));
        int i6 = A4.indexOf(callsign.charAt(5));
        int n28 = 36 * 10 * 27 * 27 * 27 * i1 + 10 * 27 * 27 * 27 * i2 + 27 * 27 * 27 * i3
                + 27 * 27 * i4 + 27 * i5 + i6;
        return mask28(n28 + NTOKENS + MAX22);
    }

    public static final class UnpackResult {
        public final String callsign;
        public final boolean success;

        UnpackResult(String callsign, boolean success) {
            this.callsign = callsign;
            this.success = success;
        }
    }

    /** Port of {@code unpack28}. */
    public static UnpackResult unpack(int n28raw, CallsignHashTable table) {
        int n28 = n28raw;

        if (n28 < NTOKENS) {
            if (n28 == 0) return finish("DE");
            if (n28 == 1) return finish("QRZ");
            if (n28 == 2) return finish("CQ");
            if (n28 <= 1002) {
                return finish(String.format("CQ_%03d", n28 - 3));
            }
            if (n28 <= 532443) {
                int n = n28 - 1003;
                int i1 = n / (27 * 27 * 27);
                n -= 27 * 27 * 27 * i1;
                int i2 = n / (27 * 27);
                n -= 27 * 27 * i2;
                int i3 = n / 27;
                int i4 = n - 27 * i3;
                String s = "" + A4.charAt(i1) + A4.charAt(i2) + A4.charAt(i3) + A4.charAt(i4);
                return finish("CQ_" + s.trim());
            }
        }

        n28 -= NTOKENS;
        if (n28 < MAX22) {
            return finish(table.lookup22(n28));
        }

        int n = n28 - MAX22;
        int i1 = n / (36 * 10 * 27 * 27 * 27);
        n -= 36 * 10 * 27 * 27 * 27 * i1;
        int i2 = n / (10 * 27 * 27 * 27);
        n -= 10 * 27 * 27 * 27 * i2;
        int i3 = n / (27 * 27 * 27);
        n -= 27 * 27 * 27 * i3;
        int i4 = n / (27 * 27);
        n -= 27 * 27 * i4;
        int i5 = n / 27;
        int i6 = n - 27 * i5;
        String raw = "" + A1.charAt(i1) + A2.charAt(i2) + A3.charAt(i3) + A4.charAt(i4)
                + A4.charAt(i5) + A4.charAt(i6);
        String c13 = stripLeading(raw);

        if (!Callsign.callOk(c13)) {
            return new UnpackResult("QU1RK", false);
        }
        return finish(c13);
    }

    /**
     * The original's shared exit point (label 900 in unpack28.f90): any
     * embedded space (not just trailing) in the result means something
     * didn't decode to a clean token, so it's replaced with the placeholder.
     */
    private static UnpackResult finish(String c13) {
        if (c13.indexOf(' ') >= 0) {
            return new UnpackResult("QU1RK", false);
        }
        return new UnpackResult(c13, true);
    }

    private static int mask28(int n28) {
        return n28 & ((1 << 28) - 1);
    }

    private static String rightAlign(String s, int width) {
        if (s.length() >= width) {
            return s.substring(s.length() - width);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < width; i++) {
            sb.append(' ');
        }
        sb.append(s);
        return sb.toString();
    }

    private static String stripLeading(String s) {
        int i = 0;
        while (i < s.length() && s.charAt(i) == ' ') {
            i++;
        }
        return s.substring(i);
    }
}
