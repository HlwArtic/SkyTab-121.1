package dev.skytab.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Structured view of the server-sent tab list (parsed by {@link TabParser}). Read-only after parsing. */
public final class TabModel {
    public final List<Group> groups = new ArrayList<>();
    public Group footer;
    public Line header = Line.EMPTY;
    /** key -> variable, first occurrence wins. */
    public final Map<String, Var> vars = new LinkedHashMap<>();
    /** "block>key" -> variable. */
    public final Map<String, Var> scoped = new LinkedHashMap<>();
    public String areaName = "";
    public String areaKey = "";

    /** A single line (group title, block header or ordinary line). */
    public static final class Item {
        public final Line line;      // trimmed
        public final String label;   // text before the first ':' (or the whole text)
        public final String key;     // normalised label
        public final Line value;     // text after the first ':' or null
        public final boolean isTitle;
        public final boolean isHeader;
        public boolean ad;
        public Block block;
        public Group group;

        Item(Line line, String label, String key, Line value, boolean isTitle, boolean isHeader) {
            this.line = line;
            this.label = label;
            this.key = key;
            this.value = value;
            this.isTitle = isTitle;
            this.isHeader = isHeader;
        }
    }

    /** A header (optional) followed by its lines. */
    public static final class Block {
        public final String key;
        public final Item header;
        public final List<Item> items = new ArrayList<>();
        public Group group;

        Block(String key, Item header) {
            this.key = key;
            this.header = header;
        }
    }

    /** A titled section ("Players", "Server Info", "Account Info", ...) made of blocks. */
    public static final class Group {
        public final String key;
        public final Item title;     // may be null
        public final int count;      // "(17)" in the title or -1
        public final List<Block> blocks = new ArrayList<>();
        public final boolean footer;

        Group(String key, Item title, int count, boolean footer) {
            this.key = key;
            this.title = title;
            this.count = count;
            this.footer = footer;
        }

        public List<Item> allItems() {
            List<Item> out = new ArrayList<>();
            for (Block b : blocks) out.addAll(b.items);
            return out;
        }
    }

    /** A named value usable as {key} in templates. */
    public static final class Var {
        public final Item source;  // may be null for computed values
        public final Line value;

        Var(Item source, Line value) {
            this.source = source;
            this.value = value;
        }
    }

    public Group group(String key) {
        for (Group g : groups) if (g.key.equals(key)) return g;
        if (footer != null && footer.key.equals(key)) return footer;
        return null;
    }

    public Block block(String key) {
        for (Group g : groups) for (Block b : g.blocks) if (b.key.equals(key)) return b;
        if (footer != null) for (Block b : footer.blocks) if (b.key.equals(key)) return b;
        return null;
    }

    public List<Item> allItems() {
        List<Item> out = new ArrayList<>();
        List<Group> all = new ArrayList<>(groups);
        if (footer != null) all.add(footer);
        for (Group g : all) {
            if (g.title != null) out.add(g.title);
            for (Block b : g.blocks) {
                if (b.header != null) out.add(b.header);
                out.addAll(b.items);
            }
        }
        return out;
    }

    /** True when this looks like a Skyblock tab (has the Server Info / Account Info sections). */
    public boolean looksLikeSkyblock() {
        return group("server_info") != null || group("account_info") != null;
    }
}
