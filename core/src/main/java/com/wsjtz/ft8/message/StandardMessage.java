package com.wsjtz.ft8.message;

import java.util.Optional;

/**
 * Port of WSJT-Z's {@code lib/77bit/packjt77.f90} {@code pack77_1} (the Type
 * 1 "standard message" / Type 2 "with a /P suffix" packer) and the
 * corresponding {@code i3 in {1,2}} branch of {@code unpack77}. This is the
 * message form the vast majority of real FT8 traffic uses: two callsigns
 * (each optionally suffixed "/R" or "/P"), and either a 4-character grid or
 * one of {signal report, R+report, RRR, RR73, 73}.
 */
public final class StandardMessage {
    private static final int MAXGRID4 = 32400;

    private StandardMessage() {}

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

    /**
     * Port of {@code pack77_1}. Returns empty where the original returns
     * without ever having set {@code i3} -- meaning "not a Type 1/2
     * message," so the caller should try the next packer (or, in this
     * port's scope, fall back to free text).
     */
    public static Optional<PackResult> tryPack(int nwords, String[] w, CallsignHashTable table) {
        if (nwords < 2 || nwords > 4) {
            return Optional.empty();
        }

        Callsign.CheckResult c1check = Callsign.check(w[0]);
        Callsign.CheckResult c2check = Callsign.check(w[1]);
        boolean ok1 = c1check.ok;
        boolean ok2 = c2check.ok;

        if (w[0].startsWith("DE ") || w[0].startsWith("CQ_") || w[0].startsWith("CQ ") || w[0].startsWith("QRZ ")) {
            ok1 = true;
        }
        if (w[0].charAt(0) == '<' && w[0].indexOf('>') >= 4) {
            ok1 = true;
        }
        if (w[1].charAt(0) == '<' && w[1].indexOf('>') >= 4) {
            ok2 = true;
        }
        if (!ok1 || !ok2) {
            return Optional.empty();
        }
        if (w[0].charAt(0) == '<' && w[1].indexOf('/') >= 0) {
            return Optional.empty();
        }
        if (w[1].charAt(0) == '<' && w[0].indexOf('/') >= 0) {
            return Optional.empty();
        }
        if (nwords == 2 && (!ok2 || w[1].indexOf('/') >= 1)) {
            return Optional.empty();
        }

        int ir = 0;
        int irpt = 0;

        if (nwords != 2) {
            String last = w[nwords - 1];
            char c1 = last.charAt(0);
            String c2 = last.substring(0, 2);
            String lastTrim = last.trim();
            boolean isGrid = Grid.isGrid4(last.substring(0, 4));
            if (!isGrid && c1 != '+' && c1 != '-' && !c2.equals("R+") && !c2.equals("R-")
                    && !lastTrim.equals("RRR") && !lastTrim.equals("RR73") && !lastTrim.equals("73")) {
                return Optional.empty();
            }
            if (c1 == '+' || c1 == '-') {
                Integer parsed = parseFortranInt(lastTrim);
                if (parsed == null) {
                    return Optional.empty();
                }
                irpt = parsed;
                if (irpt >= -50 && irpt <= -31) irpt += 101;
                irpt += 35;
            } else if (c2.equals("R+") || c2.equals("R-")) {
                ir = 1;
                Integer parsed = parseFortranInt(last.substring(1).trim());
                if (parsed == null) {
                    return Optional.empty();
                }
                irpt = parsed;
                if (irpt >= -50 && irpt <= -31) irpt += 101;
                irpt += 35;
            } else if (lastTrim.equals("RRR")) {
                irpt = 2;
            } else if (lastTrim.equals("RR73")) {
                irpt = 3;
            } else if (lastTrim.equals("73")) {
                irpt = 4;
            }
            // else: last word is a grid -- ir/irpt deliberately untouched here,
            // matching the original (they're recomputed below in that case).
        }

        int i1psuffix = fortranIndex(w[0] + " ", "/P ");
        int i2psuffix = fortranIndex(w[1] + " ", "/P ");

        boolean typeApplies = nwords == 2 || nwords == 3 || (nwords == 4 && w[2].startsWith("R "));
        if (!typeApplies) {
            return Optional.empty();
        }
        int n3 = 0;
        int i3 = (i1psuffix >= 4 || i2psuffix >= 4) ? 2 : 1;

        String c13a = c1check.baseCall;
        if (c13a.startsWith("CQ_") || w[0].charAt(0) == '<') {
            c13a = w[0];
        }
        int n28a = Pack28.pack(c13a, table);

        String c13b = c2check.baseCall;
        if (w[1].charAt(0) == '<') {
            c13b = w[1];
        }
        int n28b = Pack28.pack(c13b, table);

        int ipa = (i1psuffix >= 4 || fortranIndex(w[0] + " ", "/R ") >= 4) ? 1 : 0;
        int ipb = (i2psuffix >= 4 || fortranIndex(w[1] + " ", "/R ") >= 4) ? 1 : 0;

        int igrid4;
        if (nwords == 2) {
            irpt = 1;
            igrid4 = MAXGRID4 + irpt;
        } else {
            String grid4 = w[nwords - 1].substring(0, 4);
            if (Grid.isGrid4(grid4)) {
                ir = w[2].trim().equals("R") ? 1 : 0;
                igrid4 = Grid.toCode(grid4);
            } else {
                igrid4 = MAXGRID4 + irpt;
            }
        }

        int[] bits = new int[77];
        int pos = 0;
        pos = writeBits(bits, pos, n28a, 28);
        pos = writeBits(bits, pos, ipa, 1);
        pos = writeBits(bits, pos, n28b, 28);
        pos = writeBits(bits, pos, ipb, 1);
        pos = writeBits(bits, pos, ir, 1);
        pos = writeBits(bits, pos, igrid4, 15);
        writeBits(bits, pos, i3, 3);

        return Optional.of(new PackResult(i3, n3, bits));
    }

    public static final class UnpackResult {
        public final String message;
        public final boolean success;

        UnpackResult(String message, boolean success) {
            this.message = message;
            this.success = success;
        }
    }

    /** Port of unpack77's {@code i3 in {1,2}} branch. */
    public static UnpackResult unpack(int[] bits77, int i3, CallsignHashTable table) {
        int pos = 0;
        int n28a = readBits(bits77, pos, 28);
        pos += 28;
        int ipa = readBits(bits77, pos, 1);
        pos += 1;
        int n28b = readBits(bits77, pos, 28);
        pos += 28;
        int ipb = readBits(bits77, pos, 1);
        pos += 1;
        int ir = readBits(bits77, pos, 1);
        pos += 1;
        int igrid4 = readBits(bits77, pos, 15);

        boolean success = true;

        Pack28.UnpackResult u1 = Pack28.unpack(n28a, table);
        String call1 = u1.callsign;
        if (!u1.success) success = false;
        Pack28.UnpackResult u2 = Pack28.unpack(n28b, table);
        String call2 = u2.callsign;
        if (!u2.success) success = false;

        if (call1.startsWith("CQ_")) {
            call1 = call1.substring(0, 2) + " " + call1.substring(3);
        }
        if (!call1.contains("<")) {
            if (call1.length() >= 3) {
                if (ipa == 1) call1 = call1 + (i3 == 1 ? "/R" : "/P");
            }
        }
        if (!call2.contains("<")) {
            if (call2.length() >= 3) {
                if (ipb == 1) call2 = call2 + (i3 == 1 ? "/R" : "/P");
                table.save(call2); // only the "from" call is hashed
            }
        }

        String message;
        if (igrid4 <= MAXGRID4) {
            String grid4 = Grid.fromCode(igrid4);
            if (grid4 == null) {
                success = false;
                grid4 = "????";
            }
            message = ir == 0
                    ? call1 + " " + call2 + " " + grid4
                    : call1 + " " + call2 + " R " + grid4;
            if (message.startsWith("CQ ") && ir == 1) {
                success = false;
            }
        } else {
            int irpt = igrid4 - MAXGRID4;
            String base = call1 + " " + call2;
            if (irpt == 1) {
                message = base;
            } else if (irpt == 2) {
                message = base + " RRR";
            } else if (irpt == 3) {
                message = base + " RR73";
            } else if (irpt == 4) {
                message = base + " 73";
            } else if (irpt >= 5) {
                int isnr = irpt - 35;
                if (isnr > 50) isnr -= 101;
                String crpt = formatReport(isnr);
                message = ir == 0 ? base + " " + crpt : base + " R" + crpt;
            } else {
                message = base;
            }
            if (base.startsWith("CQ ") && irpt >= 2) {
                success = false;
            }
        }

        return new UnpackResult(message, success);
    }

    private static String formatReport(int isnr) {
        String sign = isnr >= 0 ? "+" : "-";
        return sign + String.format("%02d", Math.abs(isnr));
    }

    private static int writeBits(int[] bits, int start, int value, int width) {
        for (int i = 0; i < width; i++) {
            bits[start + i] = (value >> (width - 1 - i)) & 1;
        }
        return start + width;
    }

    private static int readBits(int[] bits, int start, int width) {
        int v = 0;
        for (int i = 0; i < width; i++) {
            v = (v << 1) | bits[start + i];
        }
        return v;
    }

    /** Fortran's list-directed numeric read: parses a leading signed integer,
     * tolerating a leading '+'; returns null on a parse failure (matching
     * the original's {@code err=900} branch). */
    private static Integer parseFortranInt(String s) {
        try {
            String t = s.trim();
            if (t.startsWith("+")) {
                t = t.substring(1);
            }
            return Integer.parseInt(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Fortran's {@code index(haystack, needle)}: 1-indexed position of the
     * first match, or 0 if absent. */
    private static int fortranIndex(String haystack, String needle) {
        return haystack.indexOf(needle) + 1;
    }
}
