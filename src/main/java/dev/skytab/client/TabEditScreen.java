package dev.skytab.client;

import dev.skytab.core.AreaModes;
import dev.skytab.core.Config;
import dev.skytab.core.EditOps;
import dev.skytab.core.ItemRefs;
import dev.skytab.core.OutLine;
import dev.skytab.core.LayoutBuilder;
import dev.skytab.core.LayoutOut;
import dev.skytab.core.Presets;
import dev.skytab.core.TabModel;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * Live tab editor: shows the real tab of the current area. Click a line to select it, drag it to move it
 * (also into another column), and use the buttons to add, edit or delete. Works like a HUD editor.
 */
public final class TabEditScreen extends Screen {
    private static final int TOP = 30;
    private static final int BOTTOM_RESERVE = 62;

    private final Screen parent;
    private Config.LayoutCfg layout;
    private String layoutName = "";
    private LayoutOut out;
    private TabRenderer.Measured measured;
    private final TabRenderer.Rec rec = new TabRenderer.Rec();

    private int selPanel = -1;
    private int selLine = -1;
    /** Reference of the single tab line selected inside a multi-line template (null = the whole template). */
    private String selRef = null;
    /** True until the next frame has recorded the geometry of a freshly rebuilt layout. */
    private boolean needsRec = false;
    private boolean pressing = false;
    private boolean dragging = false;
    private double pressX;
    private double pressY;
    private int dragPanel;
    private int dragLine;
    private double curX;
    private double curY;
    private boolean confirmReset = false;

    private ButtonWidget editBtn;
    private ButtonWidget deleteBtn;
    private ButtonWidget resetBtn;
    private ButtonWidget columnBtn;

    public TabEditScreen(Screen parent) {
        super(Text.literal("Edit tab"));
        this.parent = parent;
    }

    // ------------------------------------------------------------------ setup

    @Override
    protected void init() {
        this.clearChildren();
        SkyTabMod.refreshFromGame();
        TabModel tab = SkyTabMod.model();

        int bw = Math.min(110, (this.width - 30) / 3);
        int bx = (this.width - (bw * 3 + 8)) / 2;
        int row1 = this.height - 50;
        int row2 = this.height - 26;

        if (tab == null) {
            layout = null;
            this.addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> this.close())
                    .dimensions(this.width / 2 - 100, row2, 200, 20).build());
            return;
        }

        layout = SkyTabMod.layoutForEditing(tab);
        layoutName = layout.mode != null && !layout.mode.isEmpty()
                ? AreaModes.displayName(layout.mode) + " tab"
                : "default tab (all other areas)";

        this.addDrawableChild(tip(ButtonWidget.builder(Text.literal("+ Add"), b -> onAdd())
                .dimensions(bx, row1, bw, 20).build(), "Add a block, a value, a divider or your own text. It goes below the selected line."));
        editBtn = tip(ButtonWidget.builder(Text.literal("Edit text"), b -> onEdit())
                .dimensions(bx + bw + 4, row1, bw, 20).build(), "Change the text of the selected line (colours with &a, values with {name}).");
        this.addDrawableChild(editBtn);
        deleteBtn = tip(ButtonWidget.builder(Text.literal("Delete"), b -> onDelete())
                .dimensions(bx + (bw + 4) * 2, row1, bw, 20).build(), "Remove the selected line from the tab.");
        this.addDrawableChild(deleteBtn);
        columnBtn = tip(ButtonWidget.builder(Text.literal("+ Column"), b -> onColumn())
                .dimensions(bx, row2, bw, 20).build(), "Add an empty column on the right (up to 4). Drag lines into it.");
        this.addDrawableChild(columnBtn);
        resetBtn = tip(ButtonWidget.builder(Text.literal("Reset"), b -> onReset())
                .dimensions(bx + bw + 4, row2, bw, 20).build(), "Restore this tab's original layout. Click twice to confirm.");
        this.addDrawableChild(resetBtn);
        this.addDrawableChild(tip(ButtonWidget.builder(Text.literal("Done"), b -> this.close())
                .dimensions(bx + (bw + 4) * 2, row2, bw, 20).build(), "Save and close."));

        rebuild();
    }

    private static ButtonWidget tip(ButtonWidget b, String tip) {
        b.setTooltip(Tooltip.of(Text.literal(tip)));
        return b;
    }

    private void rebuild() {
        TabModel tab = SkyTabMod.model();
        if (tab == null || layout == null) return;
        Config cfg = SkyTabMod.config();
        out = LayoutBuilder.build(tab, cfg, SkyTabMod.selfName(), true);
        measured = TabRenderer.measure(out, this.textRenderer, cfg, true);
        if (selPanel >= layout.panels.size() || (selPanel >= 0 && selLine >= layout.panels.get(selPanel).lines.size())) {
            selPanel = -1;
            selLine = -1;
            selRef = null;
        }
        updateButtons();
    }

    private void updateButtons() {
        boolean sel = selPanel >= 0 && selLine >= 0;
        if (editBtn != null) editBtn.active = sel;
        if (deleteBtn != null) deleteBtn.active = sel;
        if (columnBtn != null) columnBtn.active = layout != null && layout.panels.size() < 4;
        if (resetBtn != null) resetBtn.setMessage(Text.literal(confirmReset ? "Sure?" : "Reset"));
    }

    private boolean isSelected(TabRenderer.Rec.Slot s) {
        if (s.panel != selPanel || s.line != selLine) return false;
        if (selRef == null) return true;
        return s.item != null && selRef.equals(ItemRefs.ref(s.item));
    }

    private List<OutLine> producedBy(int panel, int line) {
        List<OutLine> r = new ArrayList<>();
        if (out == null) return r;
        for (LayoutOut.PanelOut p : out.panels) {
            if (p.cfgIndex != panel) continue;
            for (OutLine ol : p.lines) if (ol.srcLine == line) r.add(ol);
        }
        return r;
    }

    /**
     * If the selected line is one of many produced by a single template (e.g. a whole block or "everything else"),
     * split that template into one template per line so only the selected line is affected by the next action.
     */
    private void ensureExploded() {
        if (layout == null || selPanel < 0 || selLine < 0 || selRef == null) return;
        List<String> lines = linesOf(selPanel);
        if (selLine >= lines.size()) {
            selRef = null;
            return;
        }
        List<OutLine> produced = producedBy(selPanel, selLine);
        int k = -1;
        for (int i = 0; i < produced.size(); i++) {
            if (produced.get(i).item != null && selRef.equals(ItemRefs.ref(produced.get(i).item))) {
                k = i;
                break;
            }
        }
        int at = k >= 0 ? EditOps.replacementIndex(lines.get(selLine), produced, k) : 0;
        int n = EditOps.explode(lines, selLine, produced);
        if (n > 0 && k >= 0) {
            selLine = selLine + at;
            selRef = null;
            SkyTabMod.changed();
            rebuild();
            needsRec = true;
        } else {
            selRef = null;   // not splittable (custom text, players list ...): the whole template is the selection
        }
    }

    // ------------------------------------------------------------------ actions

    private List<String> linesOf(int panel) {
        return layout.panels.get(panel).lines;
    }

    private void onAdd() {
        confirmReset = false;
        ensureExploded();
        int panel = selPanel >= 0 ? selPanel : Math.max(0, layout.panels.size() - 1);
        final int target = panel;
        final int at = selPanel >= 0 ? selLine + 1 : (layout.panels.isEmpty() ? 0 : linesOf(panel).size());
        this.client.setScreen(SkyTabMenus.picker(this, layout.mode, template -> {
            if (layout.panels.isEmpty()) layout.panels.add(new Config.PanelCfg("panel1", 0));
            List<String> l = linesOf(Math.min(target, layout.panels.size() - 1));
            int idx = Math.min(at, l.size());
            l.add(idx, template);
            selPanel = Math.min(target, layout.panels.size() - 1);
            selLine = idx;
            SkyTabMod.changed();
        }));
    }

    private void onEdit() {
        confirmReset = false;
        ensureExploded();
        if (selPanel < 0 || selLine < 0) return;
        this.client.setScreen(new TemplateEditScreen(this, linesOf(selPanel), selLine));
    }

    private void onDelete() {
        confirmReset = false;
        if (selPanel < 0 || selLine < 0) return;
        ensureExploded();
        if (selPanel < 0 || selLine < 0 || selPanel >= layout.panels.size()) return;
        List<String> lines = linesOf(selPanel);
        if (selLine >= lines.size()) return;
        String tpl = lines.get(selLine);
        List<OutLine> prod = producedBy(selPanel, selLine);
        // remember what it showed so the "everything else" line does not show it again
        for (String d : EditOps.dropEntriesFor(tpl, prod.isEmpty() ? List.of() : prod.get(0).consumed)) {
            if (!layout.drop.contains(d)) layout.drop.add(d);
        }
        lines.remove(selLine);
        selPanel = -1;
        selLine = -1;
        selRef = null;
        SkyTabMod.changed();
        rebuild();
    }

    private void onColumn() {
        confirmReset = false;
        if (layout.panels.size() >= 4) return;
        Config.PanelCfg p = new Config.PanelCfg();
        p.id = "panel" + (layout.panels.size() + 1);
        layout.panels.add(p);
        SkyTabMod.changed();
        rebuild();
    }

    private void onReset() {
        if (!confirmReset) {
            confirmReset = true;
            updateButtons();
            return;
        }
        confirmReset = false;
        Config cfg = SkyTabMod.config();
        Config.LayoutCfg src = layout == cfg.fallbackLayout() ? Presets.defaultLayout() : cfg.fallbackLayout().copy();
        layout.panels = src.panels;
        layout.drop = src.drop;
        layout.hide = new ArrayList<>();
        selPanel = -1;
        selLine = -1;
        selRef = null;
        SkyTabMod.changed();
        rebuild();
    }

    // ------------------------------------------------------------------ mouse

    private double localX(double mx) {
        return (mx - rec.x0) / rec.scale;
    }

    private double localY(double my) {
        return (my - rec.y0) / rec.scale;
    }

    private TabRenderer.Rec.Slot hit(double mx, double my) {
        double lx = localX(mx);
        double ly = localY(my);
        for (TabRenderer.Rec.Slot s : rec.slots) {
            if (lx >= s.x - 2 && lx <= s.x + s.w + 2 && ly >= s.y - 1 && ly <= s.y + s.h + 1) return s;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (layout == null || button != 0) return false;
        if (confirmReset) {
            confirmReset = false;
            updateButtons();
        }
        TabRenderer.Rec.Slot s = hit(mouseX, mouseY);
        if (s != null) {
            selPanel = s.panel;
            selLine = s.line;
            selRef = s.item == null ? null : ItemRefs.ref(s.item);
            pressing = true;
            dragging = false;
            pressX = mouseX;
            pressY = mouseY;
            dragPanel = s.panel;
            dragLine = s.line;
        } else {
            selPanel = -1;
            selLine = -1;
            selRef = null;
            pressing = false;
        }
        updateButtons();
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        curX = mouseX;
        curY = mouseY;
        if (pressing) {
            if (!dragging && Math.abs(mouseX - pressX) + Math.abs(mouseY - pressY) > 5) {
                dragging = true;
                ensureExploded();
                dragPanel = selPanel;
                dragLine = selLine;
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (pressing) {
            if (dragging) drop(mouseX, mouseY);
            pressing = false;
            dragging = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** Where a dragged line would be inserted. */
    private static final class Drop {
        int panel;
        int insertAt;
        int x;
        int y;
        int w;
    }

    private Drop computeDrop(double mx, double my) {
        if (needsRec || rec.cols.isEmpty() || layout == null) return null;
        double lx = localX(mx);
        double ly = localY(my);
        TabRenderer.Rec.Col best = null;
        double bestDist = Double.MAX_VALUE;
        for (TabRenderer.Rec.Col c : rec.cols) {
            double d = lx < c.x ? c.x - lx : (lx > c.x + c.w ? lx - (c.x + c.w) : 0);
            if (d < bestDist) {
                bestDist = d;
                best = c;
            }
        }
        if (best == null || best.panel < 0 || best.panel >= layout.panels.size()) return null;

        // distinct template lines of this column, top to bottom
        List<int[]> items = new ArrayList<>();   // {line, top, bottom}
        for (TabRenderer.Rec.Slot s : rec.slots) {
            if (s.panel != best.panel || s.x != best.x) continue;
            int[] last = items.isEmpty() ? null : items.get(items.size() - 1);
            if (last != null && last[0] == s.line) {
                last[2] = s.y + s.h;
            } else {
                items.add(new int[]{s.line, s.y, s.y + s.h});
            }
        }
        Drop d = new Drop();
        d.panel = best.panel;
        d.x = best.x;
        d.w = best.w;
        int[] ip = EditOps.insertPoint(items, ly, linesOf(best.panel).size(), best.y);
        d.insertAt = ip[0];
        d.y = ip[1];
        return d;
    }

    private void drop(double mx, double my) {
        Drop d = computeDrop(mx, my);
        if (d == null) return;
        int idx = EditOps.move(layout.panels, dragPanel, dragLine, d.panel, d.insertAt);
        if (idx < 0) return;
        selPanel = d.panel;
        selLine = idx;
        SkyTabMod.changed();
        rebuild();
    }

    // ------------------------------------------------------------------ drawing

    private void drawOverlay(DrawContext ctx) {
        for (TabRenderer.Rec.Slot s : rec.slots) {
            boolean selected = isSelected(s);
            if (selected) {
                ctx.fill(s.x - 2, s.y - 1, s.x + s.w + 2, s.y + s.h + 1, 0x55FFD700);
            } else if (!dragging && hit(curX, curY) == s) {
                ctx.fill(s.x - 2, s.y - 1, s.x + s.w + 2, s.y + s.h + 1, 0x22FFFFFF);
            }
        }
        if (dragging) {
            Drop d = computeDrop(curX, curY);
            if (d != null) ctx.fill(d.x - 2, d.y, d.x + d.w + 2, d.y + 2, 0xFF55FF55);
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        curX = mouseX;
        curY = mouseY;
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(layout == null ? "Edit tab" : "Editing: " + layoutName),
                this.width / 2, 6, 0xFFFFFF);
        if (layout == null || measured == null) {
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.literal("Join FakePixel Skyblock, then open this again to edit the tab."), this.width / 2, 50, 0xAAAAAA);
            return;
        }
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Drag a line to move it. Click a line to select it."), this.width / 2, 17, 0xAAAAAA);

        Config cfg = SkyTabMod.config();
        TabRenderer.draw(context, this.width, this.height, measured, cfg, this.textRenderer, TOP, BOTTOM_RESERVE, true, rec, this::drawOverlay);
        needsRec = false;

        if (dragging) {
            TabRenderer.Rec.Slot src = null;
            for (TabRenderer.Rec.Slot s : rec.slots) {
                if (s.panel == dragPanel && s.line == dragLine) {
                    src = s;
                    break;
                }
            }
            Text label = src != null && src.text != null ? src.text : Text.literal("(blank line)");
            int tw = this.textRenderer.getWidth(label);
            context.fill(mouseX + 8, mouseY + 6, mouseX + 8 + tw + 4, mouseY + 6 + 12, 0xCC000000);
            context.drawText(this.textRenderer, label, mouseX + 10, mouseY + 8, 0xFFFFFFFF, false);
        }
    }

    @Override
    public void removed() {
        SkyTabMod.save();
    }

    @Override
    public void close() {
        // drop empty columns, but always keep one so there is something to drop into next time
        if (layout != null && layout.panels.size() > 1) {
            List<Config.PanelCfg> keep = new ArrayList<>();
            for (Config.PanelCfg p : layout.panels) if (!p.lines.isEmpty()) keep.add(p);
            if (keep.isEmpty()) keep.add(layout.panels.get(0));
            layout.panels = keep;
            SkyTabMod.changed();
        }
        this.client.setScreen(this.parent);
    }
}
