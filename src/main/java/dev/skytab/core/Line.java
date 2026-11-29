package dev.skytab.core;

import java.util.ArrayList;
import java.util.List;

/** Immutable styled single line of text: a list of runs. */
public final class Line {
    public static final Line EMPTY = new Line(List.of());

    private final List<Run> runs;
    private String plain;

    private Line(List<Run> runs) {
        this.runs = runs;
    }

    /** Builds a line from runs, dropping empty runs and merging neighbours with the same format. */
    public static Line fromRuns(List<Run> in) {
        List<Run> out = new ArrayList<>(in.size());
        for (Run r : in) {
            if (r.text().isEmpty()) continue;
            if (!out.isEmpty() && out.get(out.size() - 1).fmt().equals(r.fmt())) {
                Run last = out.remove(out.size() - 1);
                out.add(new Run(last.text() + r.text(), r.fmt()));
            } else {
                out.add(r);
            }
        }
        return new Line(List.copyOf(out));
    }

    /** Parses a legacy (section sign) string. */
    public static Line of(String legacy) {
        return fromRuns(Legacy.parse(legacy, Fmt.NONE));
    }

    public List<Run> runs() {
        return runs;
    }

    public String plain() {
        if (plain == null) {
            StringBuilder sb = new StringBuilder();
            for (Run r : runs) sb.append(r.text());
            plain = sb.toString();
        }
        return plain;
    }

    public int length() {
        return plain().length();
    }

    public boolean isBlank() {
        String p = plain();
        for (int i = 0; i < p.length(); i++) if (!isSpace(p.charAt(i))) return false;
        return true;
    }

    private static boolean isSpace(char c) {
        return Character.isWhitespace(c) || c == '\u00A0';
    }

    /** Plain-text slice [start,end) keeping formats. */
    public Line slice(int start, int end) {
        int len = length();
        start = Math.max(0, start);
        end = Math.min(len, end);
        if (start >= end) return EMPTY;
        if (start == 0 && end == len) return this;
        List<Run> out = new ArrayList<>();
        int pos = 0;
        for (Run r : runs) {
            int rs = pos;
            int re = pos + r.text().length();
            pos = re;
            if (re <= start) continue;
            if (rs >= end) break;
            int a = Math.max(start, rs) - rs;
            int b = Math.min(end, re) - rs;
            out.add(new Run(r.text().substring(a, b), r.fmt()));
        }
        return fromRuns(out);
    }

    public int leadingSpaces() {
        String p = plain();
        int i = 0;
        while (i < p.length() && isSpace(p.charAt(i))) i++;
        return i;
    }

    public Line trimLeading() {
        return slice(leadingSpaces(), length());
    }

    public Line trimTrailing() {
        String p = plain();
        int e = p.length();
        while (e > 0 && isSpace(p.charAt(e - 1))) e--;
        return slice(0, e);
    }

    public Line trim() {
        return trimLeading().trimTrailing();
    }

    public Line append(Line other) {
        List<Run> all = new ArrayList<>(runs);
        all.addAll(other.runs);
        return fromRuns(all);
    }

    public Fmt fmtAt(int index) {
        int pos = 0;
        for (Run r : runs) {
            int re = pos + r.text().length();
            if (index < re) return r.fmt();
            pos = re;
        }
        return Fmt.NONE;
    }

    /** Is the first visible (non-space) character bold? */
    public boolean startsBold() {
        int lead = leadingSpaces();
        if (lead >= length()) return false;
        return fmtAt(lead).bold();
    }

    public static Line join(List<Line> parts, Line sep) {
        List<Run> all = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) all.addAll(sep.runs);
            all.addAll(parts.get(i).runs);
        }
        return fromRuns(all);
    }

    /** Splits at '\n' keeping formats (footer text is one component with embedded newlines). */
    public List<Line> splitLines() {
        List<Line> lines = new ArrayList<>();
        List<Run> cur = new ArrayList<>();
        for (Run r : runs) {
            String t = r.text();
            int from = 0;
            while (true) {
                int nl = t.indexOf('\n', from);
                if (nl < 0) {
                    cur.add(new Run(t.substring(from), r.fmt()));
                    break;
                }
                cur.add(new Run(t.substring(from, nl), r.fmt()));
                lines.add(fromRuns(cur));
                cur = new ArrayList<>();
                from = nl + 1;
            }
        }
        lines.add(fromRuns(cur));
        return lines;
    }

    /** Debug string with section-sign codes. */
    public String toLegacy() {
        StringBuilder sb = new StringBuilder();
        for (Run r : runs) {
            Fmt f = r.fmt();
            sb.append("\u00A7r");
            if (f.color() >= 0) sb.append(String.format("<#%06X>", f.color()));
            if (f.bold()) sb.append("\u00A7l");
            if (f.italic()) sb.append("\u00A7o");
            if (f.underline()) sb.append("\u00A7n");
            if (f.strike()) sb.append("\u00A7m");
            sb.append(r.text());
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return plain();
    }
}
