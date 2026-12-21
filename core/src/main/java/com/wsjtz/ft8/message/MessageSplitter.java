package com.wsjtz.ft8.message;

/**
 * Port of WSJT-Z's {@code lib/77bit/packjt77.f90} {@code split77}:
 * uppercases a message, collapses repeated blanks, and tokenizes it into
 * words (each kept as a 13-character, space-padded token, matching the
 * original's fixed-length {@code character*13} buffers -- later code relies
 * on fixed-position substring access like {@code w(nwords)(1:4)} working
 * even past the word's "real" content). Also folds {@code "CQ <call>"} into
 * a single {@code "CQ_<call>"} pseudo-token the rest of the pipeline treats
 * as one word.
 */
public final class MessageSplitter {
    private MessageSplitter() {}

    public static final class Result {
        public final int nwords;
        public final String[] words; // each exactly 13 characters

        Result(int nwords, String[] words) {
            this.nwords = nwords;
            this.words = words;
        }
    }

    public static Result split(String msgIn) {
        String msg = msgIn;
        int iz = msg.trim().length();

        String[] w = new String[19];
        StringBuilder[] builders = new StringBuilder[19];
        for (int i = 0; i < 19; i++) {
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < 13; k++) {
                sb.append(' ');
            }
            builders[i] = sb;
        }

        int k = 0;
        int n = 0;
        char c0 = ' ';
        for (int i = 1; i <= iz; i++) {
            char c = msg.charAt(i - 1);
            if (c == ' ' && c0 == ' ') {
                continue;
            }
            if (c != ' ' && c0 == ' ') {
                k++;
                n = 0;
            }
            n++;
            if (c >= 'a' && c <= 'z') {
                c = (char) (c - 32);
            }
            if (n <= 13 && k >= 1) {
                builders[k - 1].setCharAt(n - 1, c);
            }
            c0 = c;
        }

        int nwords = k;
        for (int i = 0; i < 19; i++) {
            w[i] = builders[i].toString();
        }

        if (nwords >= 3) {
            Callsign.CheckResult check = Callsign.check(w[2]);
            if (check.ok && w[0].startsWith("CQ ")) {
                String folded = "CQ_" + w[1].substring(0, 10);
                String[] shifted = new String[19];
                shifted[0] = folded;
                for (int i = 1; i < 18; i++) {
                    shifted[i] = w[i + 1];
                }
                shifted[18] = blank13();
                w = shifted;
                nwords--;
            }
        }

        return new Result(nwords, w);
    }

    private static String blank13() {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < 13; k++) {
            sb.append(' ');
        }
        return sb.toString();
    }
}
