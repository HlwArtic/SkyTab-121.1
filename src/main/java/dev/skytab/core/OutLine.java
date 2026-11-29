package dev.skytab.core;

/** One finished output line of a panel. */
public final class OutLine {
    public enum Align { LEFT, CENTER, RIGHT }

    public enum Kind { TEXT, BLANK, RULE }

    public final Kind kind;
    public final Line text;
    public Align align;
    public final int indent;
    /** Set for block headers; the builder adds a small gap above them. */
    public final boolean header;
    public boolean self;
    public int gapBefore;
    /** Which panel / template line of the layout produced this line (-1 = header, footer). Used by the editor. */
    public int srcPanel = -1;
    public int srcLine = -1;
    /** The tab line this output line shows (null for custom text, blanks, dividers). */
    public TabModel.Item item;
    /** Tab lines consumed by the template line that produced this line (editor: what to drop on delete). */
    public java.util.List<TabModel.Item> consumed = java.util.List.of();

    private OutLine(Kind kind, Line text, Align align, int indent, boolean header) {
        this.kind = kind;
        this.text = text;
        this.align = align;
        this.indent = indent;
        this.header = header;
    }

    public static OutLine text(Line text, Align align, int indent, boolean header) {
        return new OutLine(Kind.TEXT, text, align, indent, header);
    }

    public static OutLine blank() {
        return new OutLine(Kind.BLANK, Line.EMPTY, Align.LEFT, 0, false);
    }

    public static OutLine rule() {
        return new OutLine(Kind.RULE, Line.EMPTY, Align.LEFT, 0, false);
    }

    public OutLine withPrefixSuffix(Line pre, Line post) {
        if (kind != Kind.TEXT) return this;
        Line t = pre.append(text).append(post);
        OutLine o = new OutLine(kind, t, align, indent, header);
        o.self = self;
        o.gapBefore = gapBefore;
        o.srcPanel = srcPanel;
        o.srcLine = srcLine;
        o.item = item;
        o.consumed = consumed;
        return o;
    }
}
