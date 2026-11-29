package dev.skytab.core;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Key normalisation shared by the parser, the templates and the config ("Crit Chance" -> "crit_chance"). */
public final class Keys {
    private Keys() {
    }

    private static final Pattern TRAILING_COUNT = Pattern.compile("\\s*\\(\\s*\\d+\\s*\\)\\s*$");
    private static final Pattern TRAILING_NUMBER = Pattern.compile("^(.*\\D)\\s+(\\d+)$");

    /** Lower-case, every run of characters other than a-z/0-9 becomes a single underscore, ends trimmed. */
    public static String norm(String s) {
        if (s == null) return "";
        String l = s.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(l.length());
        boolean pendingUnderscore = false;
        for (int i = 0; i < l.length(); i++) {
            char c = l.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
            if (ok) {
                if (pendingUnderscore && sb.length() > 0) sb.append('_');
                pendingUnderscore = false;
                sb.append(c);
            } else {
                pendingUnderscore = true;
            }
        }
        return sb.toString();
    }

    /** "Players (17)" -> "Players". */
    public static String stripCount(String label) {
        return TRAILING_COUNT.matcher(label).replaceFirst("").trim();
    }

    /** Returns the trailing "(n)" number of a label or -1. */
    public static int trailingCount(String label) {
        Matcher m = Pattern.compile("\\(\\s*(\\d+)\\s*\\)\\s*$").matcher(label);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        return -1;
    }

    /** "Mining 60" -> "60" (skill levels), otherwise null. */
    public static String trailingNumber(String label) {
        Matcher m = TRAILING_NUMBER.matcher(label.trim());
        return m.matches() ? m.group(2) : null;
    }

    /** Key of a label for key/value lines: "Mining 60" -> "mining", "Crit Chance" -> "crit_chance". */
    public static String labelKey(String label) {
        Matcher m = TRAILING_NUMBER.matcher(label.trim());
        String base = m.matches() ? m.group(1) : label;
        return norm(base);
    }
}
