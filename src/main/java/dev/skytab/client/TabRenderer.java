package dev.skytab.client;

import dev.skytab.core.Config;
import dev.skytab.core.LayoutOut;
import dev.skytab.core.OutLine;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Measures and draws a {@link LayoutOut}. The editor additionally records where everything was drawn. */
public final class TabRenderer {
    private TabRenderer() {
    }

    private static final class MLine {
        OutLine ol;
        Text text;
        int width;   // including indent for left aligned lines
        int height;
    }

    private static final class MCol {
        final List<MLine> lines = new ArrayList<>();
        int panel = -1;
        boolean empty;
        int width;
        int height;
    }

    /** Pixel-measured layout, valid until the layout or the config changes. */
    public static final class Measured {
        final List<MLine> header = new ArrayList<>();
        final List<MLine> footer = new ArrayList<>();
        final List<MCol> cols = new ArrayList<>();
        int headerH;
        int footerH;
        int panelsH;
        int panelsW;
        int totalW;
        int totalH;
        int fontHeight;
        int step;
    }

    /** Where things were drawn (tab-local coordinates) so the editor can hit-test them. */
    public static final class Rec {
        public static final class Slot {
            public int panel;
            public int line;
            public OutLine.Kind kind;
            public Text text;
            public dev.skytab.core.TabModel.Item item;
            public int x;
            public int y;
            public int w;
            public int h;
        }

        public static final class Col {
            public int panel;
            public int x;
            public int y;
            public int w;
            public int h;
        }

        public final List<Slot> slots = new ArrayList<>();
        public final List<Col> cols = new ArrayList<>();
        public float x0;
        public float y0;
        public float scale = 1f;
        public int gap;
        public int step;
    }

    private static final int SECTION_GAP = 4;
    private static final int EMPTY_COL_WIDTH = 74;

    public static Measured measure(LayoutOut out, TextRenderer tr, Config cfg) {
        return measure(out, tr, cfg, false);
    }

    public static Measured measure(LayoutOut out, TextRenderer tr, Config cfg, boolean editing) {
        Measured m = new Measured();
        m.fontHeight = tr.fontHeight;
        m.step = tr.fontHeight + cfg.style.lineSpacing;

        int headerW = 0;
        for (OutLine ol : out.header) {
            MLine ml = line(ol, tr, m);
            m.header.add(ml);
            m.headerH += ml.height;
            headerW = Math.max(headerW, ml.width);
        }
        int footerW = 0;
        for (OutLine ol : out.footer) {
            MLine ml = line(ol, tr, m);
            m.footer.add(ml);
            m.footerH += ml.height;
            footerW = Math.max(footerW, ml.width);
        }

        for (LayoutOut.PanelOut p : out.panels) {
            if (p.lines.isEmpty()) {
                if (editing) {
                    MCol c = new MCol();
                    c.panel = p.cfgIndex;
                    c.empty = true;
                    c.width = EMPTY_COL_WIDTH;
                    c.height = m.step * 2;
                    m.cols.add(c);
                }
                continue;
            }
            int per = p.maxRows > 0 ? p.maxRows : Integer.MAX_VALUE;
            MCol col = null;
            int inCol = 0;
            for (OutLine ol : p.lines) {
                if (col == null || inCol >= per) {
                    col = new MCol();
                    col.panel = p.cfgIndex;
                    m.cols.add(col);
                    inCol = 0;
                }
                MLine ml = line(ol, tr, m);
                if (inCol == 0) ml.height -= ol.gapBefore;   // no gap above the first line of a column
                col.lines.add(ml);
                col.height += ml.height;
                col.width = Math.max(col.width, ml.width);
                inCol++;
            }
        }
        int gap = cfg.style.panelGap;
        for (int i = 0; i < m.cols.size(); i++) {
            MCol c = m.cols.get(i);
            m.panelsW += c.width + (i > 0 ? gap : 0);
            m.panelsH = Math.max(m.panelsH, c.height);
        }
        int pad = cfg.style.padding;
        int contentW = Math.max(m.panelsW, Math.max(headerW, footerW));
        m.totalW = contentW + pad * 2;
        m.totalH = pad * 2 + m.panelsH
                + (m.headerH > 0 ? m.headerH + SECTION_GAP : 0)
                + (m.footerH > 0 ? m.footerH + SECTION_GAP : 0);
        return m;
    }

    private static MLine line(OutLine ol, TextRenderer tr, Measured m) {
        MLine ml = new MLine();
        ml.ol = ol;
        switch (ol.kind) {
            case TEXT -> {
                ml.text = TextConv.toText(ol.text);
                ml.width = tr.getWidth(ml.text) + (ol.align == OutLine.Align.LEFT ? ol.indent : 0);
                ml.height = m.step + ol.gapBefore;
            }
            case BLANK -> ml.height = 4;
            case RULE -> ml.height = 5;
        }
        return ml;
    }

    /** Draws the measured layout centred at the top of the screen (normal in-game use). */
    public static void draw(DrawContext ctx, int scaledW, int scaledH, Measured m, Config cfg, TextRenderer tr) {
        draw(ctx, scaledW, scaledH, m, cfg, tr, cfg.style.top, 4, false, null, null);
    }

    /**
     * @param rec     when not null, receives the positions of everything drawn (editor)
     * @param overlay when not null, called inside the tab's coordinate system after drawing (editor highlights)
     */
    public static void draw(DrawContext ctx, int scaledW, int scaledH, Measured m, Config cfg, TextRenderer tr,
                            int top, int bottomReserve, boolean forceFit, Rec rec, Consumer<DrawContext> overlay) {
        if (m.totalW <= 0 || m.totalH <= 0) return;
        float s = cfg.style.scale;
        if (cfg.style.autoFit || forceFit) {
            float fitW = (scaledW - 8f) / m.totalW;
            float fitH = (scaledH - top - bottomReserve) / m.totalH;
            s = Math.min(s, Math.min(fitW, fitH));
            s = Math.max(s, cfg.style.minScale);
        }
        float x0 = (scaledW - m.totalW * s) / 2f;
        float y0 = top;
        if (rec != null) {
            rec.slots.clear();
            rec.cols.clear();
            rec.x0 = x0;
            rec.y0 = y0;
            rec.scale = s;
            rec.gap = cfg.style.panelGap;
            rec.step = m.step;
        }

        int bg = (Math.round(cfg.style.backgroundOpacity * 255f) << 24)
                | (ConfigIO.parseColor(cfg.style.backgroundColor, 0xFF101010) & 0x00FFFFFF);
        int sep = ConfigIO.parseColor(cfg.style.separatorColor, 0x55FFFFFF);
        int selfBg = ConfigIO.parseColor(cfg.style.selfHighlightColor, 0x33FFFFFF);
        boolean shadow = cfg.style.shadow;
        int pad = cfg.style.padding;
        int gap = cfg.style.panelGap;

        MatrixStack ms = ctx.getMatrices();
        ms.push();
        try {
            ms.translate(x0, y0, 0.0f);
            ms.scale(s, s, 1.0f);
            ctx.fill(0, 0, m.totalW, m.totalH, bg);

            int contentW = m.totalW - pad * 2;
            int y = pad;
            if (!m.header.isEmpty()) {
                y = drawBlock(ctx, tr, m.header, pad, y, contentW, sep, selfBg, shadow, null);
                y += SECTION_GAP / 2;
                if (cfg.style.separators) ctx.fill(pad, y, pad + contentW, y + 1, sep);
                y += SECTION_GAP - SECTION_GAP / 2;
            }

            int panelsTop = y;
            int x = pad + Math.max(0, (contentW - m.panelsW) / 2);
            for (int i = 0; i < m.cols.size(); i++) {
                MCol c = m.cols.get(i);
                if (i > 0 && cfg.style.separators) {
                    int sx = x - gap / 2;
                    ctx.fill(sx, panelsTop, sx + 1, panelsTop + m.panelsH, sep);
                }
                if (rec != null) {
                    Rec.Col rc = new Rec.Col();
                    rc.panel = c.panel;
                    rc.x = x;
                    rc.y = panelsTop;
                    rc.w = c.width;
                    rc.h = m.panelsH;
                    rec.cols.add(rc);
                    if (c.empty) {
                        ctx.drawText(tr, Text.literal("drop here"), x + 2, panelsTop + 2, 0xFF888888, false);
                    }
                }
                drawBlock(ctx, tr, c.lines, x, panelsTop, c.width, sep, selfBg, shadow, rec);
                x += c.width + gap;
            }
            y = panelsTop + m.panelsH;

            if (!m.footer.isEmpty()) {
                y += SECTION_GAP / 2;
                if (cfg.style.separators) ctx.fill(pad, y, pad + contentW, y + 1, sep);
                y += SECTION_GAP - SECTION_GAP / 2;
                drawBlock(ctx, tr, m.footer, pad, y, contentW, sep, selfBg, shadow, null);
            }
            if (overlay != null) overlay.accept(ctx);
        } finally {
            ms.pop();
        }
    }

    /** Draws lines top-down inside a box of the given width; returns the y below the last line. */
    private static int drawBlock(DrawContext ctx, TextRenderer tr, List<MLine> lines, int x, int y, int w,
                                 int sep, int selfBg, boolean shadow, Rec rec) {
        boolean first = true;
        for (MLine ml : lines) {
            OutLine ol = ml.ol;
            int top = y;
            switch (ol.kind) {
                case TEXT -> {
                    int ly = y + (first ? 0 : ol.gapBefore);
                    int lx;
                    int textW = ml.width - (ol.align == OutLine.Align.LEFT ? ol.indent : 0);
                    switch (ol.align) {
                        case CENTER -> lx = x + (w - textW) / 2;
                        case RIGHT -> lx = x + w - textW;
                        default -> lx = x + ol.indent;
                    }
                    if (ol.self) ctx.fill(x - 2, ly - 1, x + w + 2, ly + tr.fontHeight, selfBg);
                    if (rec != null && ol.text.isBlank()) ctx.fill(x, ly + tr.fontHeight / 2, x + w, ly + tr.fontHeight / 2 + 1, 0x33FFFFFF);   // editor marker only
                    ctx.drawText(tr, ml.text, lx, ly, 0xFFFFFFFF, shadow);
                    // ml.height already includes the gap above (removed for the first line of a column in measure)
                    y += ml.height;
                    top = ly;
                }
                case BLANK -> {
                    if (rec != null) ctx.fill(x, y + 1, x + w, y + 2, 0x33FFFFFF);   // visible only while editing
                    y += ml.height;
                }
                case RULE -> {
                    ctx.fill(x, y + 2, x + w, y + 3, sep);
                    y += ml.height;
                }
            }
            if (rec != null && ol.srcPanel >= 0) {
                Rec.Slot sl = new Rec.Slot();
                sl.panel = ol.srcPanel;
                sl.line = ol.srcLine;
                sl.kind = ol.kind;
                sl.text = ml.text;
                sl.item = ol.item;
                sl.x = x;
                sl.w = w;
                sl.y = top;
                sl.h = ol.kind == OutLine.Kind.TEXT ? tr.fontHeight + 1 : Math.max(6, ml.height);
                if (ol.kind != OutLine.Kind.TEXT) sl.y = top - (sl.h - ml.height) / 2;
                rec.slots.add(sl);
            }
            first = false;
        }
        return y;
    }
}
