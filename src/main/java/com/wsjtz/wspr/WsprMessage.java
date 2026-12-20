package com.wsjtz.wspr;

/**
 * Port of the message-unpacking logic in {@code lib/wsprd/wsprd_utils.c}:
 * {@code unpack50}/{@code unpackcall}/{@code unpackgrid}/{@code unpackpfx}/
 * {@code unpk_}. WSPR's own 50-bit Type 1/2/3 message scheme, entirely
 * unrelated to {@code packjt77}'s 77-bit format used by FT8/FT4.
 *
 * <p>The decoded data bytes are taken here as plain unsigned 0-255 values
 * (not the original's round trip through a signed {@code char} and back
 * via {@code &255} -- that round trip is a no-op, confirmed by tracing the
 * arithmetic, so it's skipped).
 */
final class WsprMessage {
    private static final char[] ALPHABET = {
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D', 'E',
        'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'R', 'S', 'T',
        'U', 'V', 'W', 'X', 'Y', 'Z', ' '
    };

    private WsprMessage() {}

    static final class Unpacked {
        final boolean success;
        final String callLocPow; // "CALL GRID POW" formatted string, valid iff success
        final String callsign; // used for de-duping, valid iff success

        Unpacked(boolean success, String callLocPow, String callsign) {
            this.success = success;
            this.callLocPow = callLocPow;
            this.callsign = callsign;
        }

        static Unpacked failure() {
            return new Unpacked(false, null, null);
        }
    }

    /** @param dat unsigned byte values 0-255, at least 7 long
     *  @return {n1, n2} */
    static int[] unpack50(int[] dat) {
        int i4 = dat[0] & 255;
        int n1 = i4 << 20;

        i4 = dat[1] & 255;
        n1 += i4 << 12;

        i4 = dat[2] & 255;
        n1 += i4 << 4;

        i4 = dat[3] & 255;
        n1 += (i4 >> 4) & 15;
        int n2 = (i4 & 15) << 18;

        i4 = dat[4] & 255;
        n2 += i4 << 10;

        i4 = dat[5] & 255;
        n2 += i4 << 2;

        i4 = dat[6] & 255;
        n2 += (i4 >> 6) & 3;

        return new int[] {n1, n2};
    }

    /** @return the callsign, or null if {@code ncall} is out of range */
    static String unpackcall(int ncall) {
        int n = ncall;
        if (n >= 262177560) {
            return null;
        }
        char[] tmp = new char[6];
        int i = n % 27 + 10;
        tmp[5] = ALPHABET[i];
        n = n / 27;
        i = n % 27 + 10;
        tmp[4] = ALPHABET[i];
        n = n / 27;
        i = n % 27 + 10;
        tmp[3] = ALPHABET[i];
        n = n / 27;
        i = n % 10;
        tmp[2] = ALPHABET[i];
        n = n / 10;
        i = n % 36;
        tmp[1] = ALPHABET[i];
        n = n / 36;
        i = n;
        tmp[0] = ALPHABET[i];

        int start = 0;
        while (start < 5 && tmp[start] == ' ') {
            start++;
        }
        StringBuilder call = new StringBuilder(new String(tmp, start, 6 - start));
        while (call.length() < 6) {
            call.append(' ');
        }
        for (int k = 0; k < call.length(); k++) {
            if (call.charAt(k) == ' ') {
                call.setLength(k);
                break;
            }
        }
        return call.toString();
    }

    /** @return {@code null} if {@code ngrid} is out of range */
    static String unpackgrid(int ngrid) {
        ngrid = ngrid >> 7;
        if (ngrid >= 32400) {
            return null;
        }
        char[] grid = new char[4];
        int dlat = (ngrid % 180) - 90;
        int dlong = (ngrid / 180) * 2 - 180 + 2;
        if (dlong < -180) {
            dlong += 360;
        }
        if (dlong > 180) {
            dlong += 360;
        }
        int nlong = (int) (60.0 * (180.0 - dlong) / 5.0);
        int n1 = nlong / 240;
        int n2 = (nlong - 240 * n1) / 24;
        grid[0] = ALPHABET[10 + n1];
        grid[2] = ALPHABET[n2];

        int nlat = (int) (60.0 * (dlat + 90) / 2.5);
        n1 = nlat / 240;
        n2 = (nlat - 240 * n1) / 24;
        grid[1] = ALPHABET[10 + n1];
        grid[3] = ALPHABET[n2];

        return new String(grid);
    }

    /** @return the call with prefix/suffix attached, or {@code null} on failure */
    static String unpackpfx(int nprefix, String call) {
        if (nprefix < 60000) {
            int n = nprefix;
            char[] pfx = new char[3];
            for (int i = 2; i >= 0; i--) {
                int nc = n % 37;
                if (nc >= 0 && nc <= 9) {
                    pfx[i] = (char) (nc + 48);
                } else if (nc >= 10 && nc <= 35) {
                    pfx[i] = (char) (nc + 55);
                } else {
                    pfx[i] = ' ';
                }
                n = n / 37;
            }
            String pfxStr = new String(pfx);
            int lastSpace = pfxStr.lastIndexOf(' ');
            String trimmedPfx = lastSpace >= 0 ? pfxStr.substring(lastSpace + 1) : pfxStr;
            return trimmedPfx + "/" + call;
        } else {
            int nc = nprefix - 60000;
            if (nc >= 0 && nc <= 9) {
                return call + "/" + (char) (nc + 48);
            } else if (nc >= 10 && nc <= 35) {
                return call + "/" + (char) (nc + 55);
            } else if (nc >= 36 && nc <= 125) {
                char p0 = (char) ((nc - 26) / 10 + 48);
                char p1 = (char) ((nc - 26) % 10 + 48);
                return call + "/" + p0 + p1;
            } else {
                return null;
            }
        }
    }

    /**
     * Port of {@code unpk_}. @param message unsigned byte values 0-255, at
     * least 7 long. @param hashTable shared per-batch callsign hash table
     * (hash -> "callsign,grid" pairs populated by earlier Type-1/2 decodes
     * in the same batch, matching the real program's single-invocation
     * behavior).
     */
    static Unpacked unpack(int[] message, WsprHashTable hashTable) {
        int[] n12 = unpack50(message);
        int n1 = n12[0];
        int n2 = n12[1];

        String callsign = unpackcall(n1);
        if (callsign == null) {
            return Unpacked.failure();
        }
        String grid = unpackgrid(n2);
        if (grid == null) {
            return Unpacked.failure();
        }
        int ntype = (n2 & 127) - 64;

        if (ntype >= 0 && ntype <= 62) {
            int nu = ntype % 10;
            if (nu == 0 || nu == 3 || nu == 7) {
                int ndbm = ntype;
                String callLocPow = callsign + " " + grid + " " + ndbm;
                hashTable.put(Nhash.hash(callsign, 146), callsign, grid);
                return new Unpacked(true, callLocPow, callsign);
            } else {
                int nadd = nu;
                if (nu > 3) {
                    nadd = nu - 3;
                }
                if (nu > 7) {
                    nadd = nu - 7;
                }
                int n3 = n2 / 128 + 32768 * (nadd - 1);
                String extCall = unpackpfx(n3, callsign);
                if (extCall == null) {
                    return Unpacked.failure();
                }
                int ndbm = ntype - nadd;
                String callLocPow = extCall + " " + ndbm;
                int nu2 = ndbm % 10;
                if (nu2 == 0 || nu2 == 3 || nu2 == 7 || nu2 == 10) {
                    hashTable.put(Nhash.hash(extCall, 146), extCall, null);
                    return new Unpacked(true, callLocPow, extCall);
                }
                return Unpacked.failure();
            }
        } else {
            int ndbm = -(ntype + 1);
            // rotate callsign left by 1: last char moves to front (grid6)
            String grid6 = callsign.substring(5, 6) + callsign.substring(0, 5);
            int nu = ndbm % 10;
            boolean badFormat = (nu != 0 && nu != 3 && nu != 7 && nu != 10)
                    || !Character.isLetter(grid6.charAt(0)) || !Character.isLetter(grid6.charAt(1))
                    || !Character.isDigit(grid6.charAt(2)) || !Character.isDigit(grid6.charAt(3));

            int ihash = (n2 - ntype - 64) / 128;
            String hashedCall = hashTable.getCallsign(ihash);
            String resolvedCall = hashedCall != null ? "<" + hashedCall + ">" : "<...>";

            String callLocPow = resolvedCall + " " + grid6 + " " + ndbm;
            if (badFormat || ntype == -64) {
                return Unpacked.failure();
            }
            return new Unpacked(true, callLocPow, resolvedCall);
        }
    }
}
