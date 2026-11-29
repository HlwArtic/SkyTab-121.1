package dev.skytab.core;

import java.util.List;

/** List manipulation behind the live editor (drag & drop of template lines between columns). */
public final class EditOps {
    private EditOps() {
    }

    /**
     * Moves template line {@code srcLine} of panel {@code srcPanel} so that it is inserted at index {@code at}
     * (index in the destination list before the move) of panel {@code dstPanel}.
     *
     * @return the new index of the moved line in the destination panel, or -1 when nothing changed
     */
    public static int move(List<Config.PanelCfg> panels, int srcPanel, int srcLine, int dstPanel, int at) {
        if (srcPanel < 0 || srcPanel >= panels.size() || dstPanel < 0 || dstPanel >= panels.size()) return -1;
        List<String> src = panels.get(srcPanel).lines;
        List<String> dst = panels.get(dstPanel).lines;
        if (srcLine < 0 || srcLine >= src.size()) return -1;
        String t = src.get(srcLine);
        if (src == dst) {
            if (at == srcLine || at == srcLine + 1) return -1;
            src.remove(srcLine);
            if (srcLine < at) at--;
            at = Math.max(0, Math.min(at, dst.size()));
            dst.add(at, t);
            return at;
        }
        src.remove(srcLine);
        at = Math.max(0, Math.min(at, dst.size()));
        dst.add(at, t);
        return at;
    }

    /**
     * Insert position for a drop at vertical position {@code y} in a column.
     *
     * @param items     visible template lines of the column, top to bottom: {line, top, bottom}
     * @param panelSize number of template lines in the column's panel
     * @return {insertAt, indicatorY}
     */
    public static int[] insertPoint(List<int[]> items, double y, int panelSize, int columnTop) {
        for (int[] it : items) {
            if (y < (it[1] + it[2]) / 2.0) return new int[]{it[0], it[1] - 1};
        }
        if (items.isEmpty()) return new int[]{panelSize, columnTop};
        int[] last = items.get(items.size() - 1);
        return new int[]{last[0] + 1, last[2] + 1};
    }

    // ------------------------------------------------------------------ splitting multi-line templates

    private static final java.util.regex.Pattern MULTI_ONLY = java.util.regex.Pattern.compile(
            "^(<(?:center|right|left)>)?\\s*\\{\\s*(block|body|group|rest)\\s*(?::[^{}]*)?}\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** True for templates that are just one {block:x} / {body:x} / {group:x} / {rest...}: they show many lines. */
    public static boolean isExplodable(String template) {
        return template != null && (MULTI_ONLY.matcher(template).matches() || PLAYERS_ONLY.matcher(template).matches());
    }

    private static final java.util.regex.Pattern PLAYERS_ONLY = java.util.regex.Pattern.compile(
            "^(<(?:center|right|left)>)?\\s*\\{\\s*players\\s*}\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE);

    private static final java.util.regex.Pattern PLAYERS_PART = java.util.regex.Pattern.compile(
            "^(?:<(?:center|right|left)>)?\\s*\\{\\s*players\\s*:\\s*(list|title)\\s*}\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * Index (inside the templates that replace {@code template}) of the one that shows output line {@code k}.
     * Call before {@link #explode}.
     */
    public static int replacementIndex(String template, List<OutLine> produced, int k) {
        if (PLAYERS_ONLY.matcher(template).matches()) {
            return produced.get(k).item != null && produced.get(k).item.isTitle ? 0 : 1;
        }
        return k;
    }

    /**
     * Replaces a multi-line template by one template per line it shows ({item:ref} / {flat:ref}) so each line can be
     * selected, moved and deleted on its own. A {rest...} template stays at the end so lines that show up later
     * still appear. The visible result is identical.
     *
     * @param produced the output lines of that template, in order
     * @return how many templates now stand where the old one was, or 0 when nothing was changed
     */
    public static int explode(List<String> lines, int index, List<OutLine> produced) {
        if (index < 0 || index >= lines.size() || produced == null || produced.isEmpty()) return 0;
        String t = lines.get(index);
        java.util.regex.Matcher pm = PLAYERS_ONLY.matcher(t);
        if (pm.matches()) {
            String ptag = pm.group(1) == null ? "" : pm.group(1);
            lines.remove(index);
            lines.add(index, ptag + "{players:list}");
            lines.add(index, ptag + "{players:title}");
            return 2;
        }
        java.util.regex.Matcher m = MULTI_ONLY.matcher(t);
        if (!m.matches()) return 0;
        for (OutLine ol : produced) if (ol.item == null) return 0;
        String tag = m.group(1) == null ? "" : m.group(1);
        boolean isRest = m.group(2).equalsIgnoreCase("rest");
        List<String> repl = new java.util.ArrayList<>();
        for (OutLine ol : produced) {
            boolean flat = !ol.header && ol.indent == 0 && ol.item.block != null && ol.item.block.header != null;
            repl.add(tag + "{" + (flat ? "flat" : "item") + ":" + ItemRefs.ref(ol.item) + "}");
        }
        if (isRest) repl.add(t);
        lines.remove(index);
        lines.addAll(index, repl);
        return repl.size();
    }

    private static final java.util.regex.Pattern BLOCK_LIKE = java.util.regex.Pattern.compile(
            "^(?:<(?:center|right|left)>)?\\s*\\{\\s*(block|body|group)\\s*:\\s*([^{}|]*?)\\s*}\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * What to add to the layout's drop list when a template is deleted, so the lines it showed are not
     * shown again by a {rest} placeholder.
     */
    public static List<String> dropEntriesFor(String template, List<TabModel.Item> consumed) {
        List<String> out = new java.util.ArrayList<>();
        if (template == null) return out;
        String t = template.replaceFirst("(?i)^<(center|right|left)>", "").trim();
        java.util.regex.Matcher bm = BLOCK_LIKE.matcher(template);
        if (bm.matches()) {
            out.add(Keys.norm(bm.group(2)));
            return out;
        }
        if (t.equalsIgnoreCase("{players}")) {
            out.add("players");
            return out;
        }
        java.util.regex.Matcher pp = PLAYERS_PART.matcher(template);
        if (pp.matches()) {
            out.add(pp.group(1).equalsIgnoreCase("title") ? "players//@title" : "players");
            return out;
        }
        if (MULTI_ONLY.matcher(template).matches()) return out;   // {rest}: nothing to protect
        if (consumed != null) {
            for (TabModel.Item it : consumed) {
                String r = ItemRefs.ref(it);
                if (!out.contains(r)) out.add(r);
            }
        }
        return out;
    }
}
