package dev.skytab.core;

import java.util.ArrayList;
import java.util.List;

/** Result of applying the user's layout to a parsed tab. */
public final class LayoutOut {
    public static final class PanelOut {
        public final String id;
        public final int maxRows;
        public final List<OutLine> lines;
        /** Index of this panel in the layout configuration. */
        public final int cfgIndex;

        PanelOut(String id, int maxRows, List<OutLine> lines, int cfgIndex) {
            this.id = id;
            this.maxRows = maxRows;
            this.lines = lines;
            this.cfgIndex = cfgIndex;
        }
    }

    public final String layoutName;
    public final List<OutLine> header = new ArrayList<>();
    public final List<PanelOut> panels = new ArrayList<>();
    public final List<OutLine> footer = new ArrayList<>();

    LayoutOut(String layoutName) {
        this.layoutName = layoutName;
    }

    public boolean isEmpty() {
        return panels.isEmpty() && header.isEmpty() && footer.isEmpty();
    }
}
