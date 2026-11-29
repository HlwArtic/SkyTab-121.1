package dev.skytab.core;

import java.util.List;

/** What the client reads from the game: header, footer and the ordered tab cells. */
public final class RawTab {
    public final Line header;
    public final Line footer;
    public final List<Line> cells;

    public RawTab(Line header, Line footer, List<Line> cells) {
        this.header = header == null ? Line.EMPTY : header;
        this.footer = footer == null ? Line.EMPTY : footer;
        this.cells = cells;
    }
}
