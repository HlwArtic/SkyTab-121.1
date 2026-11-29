package dev.skytab.core;

import java.util.ArrayList;
import java.util.List;

/** Parser for legacy section-sign (§) formatting codes, matching what Minecraft's text renderer does. */
public final class Legacy {
    private Legacy() {
    }

    private static final int[] COLORS = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
    };

    public static final char SECTION = '\u00A7';

    /** Incremental parser so that a formatting state can flow through several text pieces. */
    public static final class Parser {
        private final Fmt reset;
        private Fmt cur;
        private final StringBuilder sb = new StringBuilder();
        private final List<Run> runs = new ArrayList<>();

        /** @param start state the text starts in; @param reset state a "§r" returns to */
        public Parser(Fmt start, Fmt reset) {
            this.cur = start;
            this.reset = reset;
        }

        private void flush() {
            if (sb.length() > 0) {
                runs.add(new Run(sb.toString(), cur));
                sb.setLength(0);
            }
        }

        public Parser feed(String s) {
            int n = s.length();
            for (int i = 0; i < n; i++) {
                char c = s.charAt(i);
                if (c == SECTION && i + 1 < n) {
                    char code = Character.toLowerCase(s.charAt(i + 1));
                    int idx = hex(code);
                    if (idx >= 0) {
                        flush();
                        cur = cur.withColor(COLORS[idx]);
                        i++;
                    } else if (code == 'l') {
                        flush();
                        cur = cur.withBold();
                        i++;
                    } else if (code == 'o') {
                        flush();
                        cur = cur.withItalic();
                        i++;
                    } else if (code == 'n') {
                        flush();
                        cur = cur.withUnderline();
                        i++;
                    } else if (code == 'm') {
                        flush();
                        cur = cur.withStrike();
                        i++;
                    } else if (code == 'r') {
                        flush();
                        cur = reset;
                        i++;
                    } else if (code == 'x' && isHexColor(s, i)) {
                        flush();
                        int rgb = 0;
                        for (int k = 0; k < 6; k++) {
                            rgb = (rgb << 4) | hex(Character.toLowerCase(s.charAt(i + 3 + k * 2)));
                        }
                        cur = cur.withColor(rgb);
                        i += 13;
                    } else {
                        // 'k' (obfuscated) and unknown codes: skipped, like the vanilla renderer skips the pair
                        i++;
                    }
                } else if (c == SECTION) {
                    // lone trailing section sign: drop it
                } else {
                    sb.append(c);
                }
            }
            return this;
        }

        public Fmt fmt() {
            return cur;
        }

        public List<Run> finish() {
            flush();
            return new ArrayList<>(runs);
        }
    }

    /** "§x§R§R§G§G§B§B" starting at index i (the section sign before the x)? */
    private static boolean isHexColor(String s, int i) {
        if (i + 13 >= s.length()) return false;
        for (int k = 0; k < 6; k++) {
            int p = i + 2 + k * 2;
            if (s.charAt(p) != SECTION) return false;
            if (hex(Character.toLowerCase(s.charAt(p + 1))) < 0) return false;
        }
        return true;
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return 10 + (c - 'a');
        return -1;
    }

    public static List<Run> parse(String s, Fmt base) {
        return new Parser(base, base).feed(s).finish();
    }

    /**
     * Converts user-friendly '&' codes (as used in the config file) to section signs.
     * "&&" is a literal '&', "&#RRGGBB" is a hex colour, "&a" / "&l" ... are the usual codes.
     */
    public static String convertAmpersands(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        int n = s.length();
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == '&' && i + 1 < n) {
                char d = s.charAt(i + 1);
                if (d == '&') {
                    sb.append('&');
                    i++;
                } else if (d == '#' && i + 7 < n && isHexRun(s, i + 2)) {
                    sb.append(SECTION).append('x');
                    for (int k = 0; k < 6; k++) sb.append(SECTION).append(s.charAt(i + 2 + k));
                    i += 7;
                } else if (isCodeChar(d)) {
                    sb.append(SECTION).append(d);
                    i++;
                } else {
                    sb.append(c);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static boolean isHexRun(String s, int from) {
        if (from + 6 > s.length()) return false;
        for (int k = 0; k < 6; k++) if (hex(Character.toLowerCase(s.charAt(from + k))) < 0) return false;
        return true;
    }

    private static boolean isCodeChar(char d) {
        char l = Character.toLowerCase(d);
        return hex(l) >= 0 || l == 'k' || l == 'l' || l == 'm' || l == 'n' || l == 'o' || l == 'r';
    }
}
