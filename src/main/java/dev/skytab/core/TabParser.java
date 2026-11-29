package dev.skytab.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the 80 flat tab cells into groups -> blocks -> items.
 *
 * Rules (derived from real FakePixel Skyblock dumps):
 *  - cells are read in order (column after column), a blank cell ends the current block
 *  - "title"  : bold first character and at least 3 leading spaces  ("      Server Info")
 *  - "header" : bold first character and no leading space            ("Skills:", "Area: Dungeon")
 *  - anything else is an ordinary line
 *  - a title that is identical to an earlier one (the server repeats "Players (5)" in column 2) continues that group
 */
public final class TabParser {
    private TabParser() {
    }

    private static final Pattern EFFECTS = Pattern.compile("(?i)you have\\s+(\\d+)\\s+active effects");

    public static TabModel parse(RawTab raw) {
        TabModel tab = new TabModel();
        tab.header = raw.header == null ? Line.EMPTY : raw.header;

        TabModel.Group cur = null;
        TabModel.Block curBlock = null;
        for (Line cell : raw.cells) {
            if (cell == null || cell.isBlank()) {
                curBlock = null;
                continue;
            }
            int lead = cell.leadingSpaces();
            Line t = cell.trim();
            boolean bold = cell.startsBold();
            if (bold && lead >= 3) {
                String label = Keys.stripCount(t.plain());
                int count = Keys.trailingCount(t.plain());
                TabModel.Group existing = null;
                for (TabModel.Group g : tab.groups) {
                    if (g.title != null && g.title.line.plain().equals(t.plain())) {
                        existing = g;
                        break;
                    }
                }
                if (existing != null) {
                    cur = existing;
                } else {
                    TabModel.Item title = new TabModel.Item(t, label, Keys.norm(label), null, true, false);
                    cur = new TabModel.Group(Keys.norm(label), title, count, false);
                    title.group = cur;
                    tab.groups.add(cur);
                }
                curBlock = null;
            } else if (bold && lead == 0) {
                if (cur == null) cur = newMainGroup(tab);
                TabModel.Item h = makeItem(t, true);
                curBlock = new TabModel.Block(h.key, h);
                curBlock.group = cur;
                h.block = curBlock;
                h.group = cur;
                cur.blocks.add(curBlock);
            } else {
                if (cur == null) cur = newMainGroup(tab);
                if (curBlock == null) {
                    curBlock = new TabModel.Block("", null);
                    curBlock.group = cur;
                    cur.blocks.add(curBlock);
                }
                TabModel.Item it = makeItem(t, false);
                it.block = curBlock;
                it.group = cur;
                curBlock.items.add(it);
            }
        }

        // footer: split into lines and use the same block rules (no titles)
        TabModel.Group foot = new TabModel.Group("footer", null, -1, true);
        TabModel.Block fb = null;
        if (raw.footer != null) {
            for (Line l : raw.footer.splitLines()) {
                if (l.isBlank()) {
                    fb = null;
                    continue;
                }
                Line t = l.trim();
                // in the footer only the first line of a blank-separated chunk can be a header
                if (fb == null && l.startsBold() && l.leadingSpaces() == 0) {
                    TabModel.Item h = makeItem(t, true);
                    fb = new TabModel.Block(h.key, h);
                    fb.group = foot;
                    h.block = fb;
                    h.group = foot;
                    foot.blocks.add(fb);
                } else {
                    if (fb == null) {
                        fb = new TabModel.Block("", null);
                        fb.group = foot;
                        foot.blocks.add(fb);
                    }
                    TabModel.Item it = makeItem(t, false);
                    it.block = fb;
                    it.group = foot;
                    fb.items.add(it);
                }
            }
        }
        tab.footer = foot;

        // ad detection (footer shop line)
        for (TabModel.Item it : tab.allItems()) {
            if (it.line.plain().toLowerCase(java.util.Locale.ROOT).contains("fakepixel.shop")) it.ad = true;
        }

        registerVars(tab);
        TabModel.Var area = tab.vars.get("area");
        if (area != null) {
            tab.areaName = area.value.plain().trim();
            tab.areaKey = Keys.norm(tab.areaName);
        }
        return tab;
    }

    private static TabModel.Group newMainGroup(TabModel tab) {
        TabModel.Group g = new TabModel.Group("main", null, -1, false);
        tab.groups.add(g);
        return g;
    }

    /** Splits "Label: value" at the first ':' of the visible text. */
    private static TabModel.Item makeItem(Line t, boolean header) {
        String plain = t.plain();
        int colon = plain.indexOf(':');
        String label;
        Line value = null;
        if (colon >= 0) {
            label = plain.substring(0, colon).trim();
            Line v = t.slice(colon + 1, plain.length()).trim();
            if (!v.isBlank()) value = v;
        } else {
            label = Keys.stripCount(plain);
        }
        String key = colon >= 0 ? Keys.labelKey(label) : Keys.norm(label);
        return new TabModel.Item(t, label, key, value, false, header);
    }

    private static void registerVars(TabModel tab) {
        List<TabModel.Group> all = new ArrayList<>(tab.groups);
        all.add(tab.footer);
        for (TabModel.Group g : all) {
            if (g.count >= 0) put(tab, g.key + "_count", null, new TabModel.Var(null, Line.of(String.valueOf(g.count))));
            for (TabModel.Block b : g.blocks) {
                if (b.header != null) registerItem(tab, b, b.header);
                for (TabModel.Item it : b.items) registerItem(tab, b, it);
            }
        }
        if (tab.header != null && !tab.header.isBlank()) {
            tab.vars.putIfAbsent("header", new TabModel.Var(null, tab.header.trim()));
        }
        // computed: number of active effects from the footer
        for (TabModel.Item it : tab.footer.allItems()) {
            Matcher m = EFFECTS.matcher(it.line.plain());
            if (m.find()) {
                tab.vars.putIfAbsent("effects", new TabModel.Var(it, Line.of("\u00A7e" + m.group(1))));
                break;
            }
        }
    }

    private static void registerItem(TabModel tab, TabModel.Block b, TabModel.Item it) {
        if (it.value == null || it.key.isEmpty()) return;
        TabModel.Var v = new TabModel.Var(it, it.value);
        put(tab, it.key, b.key, v);
        String level = Keys.trailingNumber(it.label);
        if (level != null) {
            put(tab, it.key + "_level", b.key, new TabModel.Var(it, Line.of("\u00A7f" + level)));
        }
    }

    private static void put(TabModel tab, String key, String blockKey, TabModel.Var v) {
        tab.vars.putIfAbsent(key, v);
        if (blockKey != null && !blockKey.isEmpty()) tab.scoped.putIfAbsent(blockKey + ">" + key, v);
    }
}
