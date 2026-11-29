package dev.skytab.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Applies the user's layout (panels made of template lines) to a parsed tab. Pure Java, no Minecraft classes.
 *
 * Template language (one template string = one output line, except multi-line placeholders):
 *   &a &l &#RRGGBB ...   colour codes ("&&" = literal &)
 *   {key}                value of a "Label: value" line (server colours kept); {key.plain} {key.num}; {a|fallback}
 *   {block>key}          same, but only inside the named block (for duplicate labels)
 *   {? ... ?}            optional part, dropped when a placeholder inside it has no value
 *   {inline:block}       the block's lines joined on one line
 *   {block:name} {body:name} {group:name} {players}   multi-line placeholders
 *   {rest} {rest:group}  everything that was not placed by another line
 *   {drop:name}          marks a block / group / line as handled without showing it
 *   <center> <right>     prefix: alignment;   ---   a horizontal rule;   (empty) a small gap;   {blank} a full empty line
 * A line whose placeholder has no value is dropped completely.
 */
public final class LayoutBuilder {

    public static LayoutOut build(TabModel tab, Config cfg, String selfName) {
        return new LayoutBuilder(tab, cfg, selfName).run(false);
    }

    /** keepEmptyPanels = true is used by the editor so that empty columns can still be shown and dropped into. */
    public static LayoutOut build(TabModel tab, Config cfg, String selfName, boolean keepEmptyPanels) {
        return new LayoutBuilder(tab, cfg, selfName).run(keepEmptyPanels);
    }

    /** The layout that build() would use for this tab. */
    public static Config.LayoutCfg selectedLayout(TabModel tab, Config cfg) {
        return new LayoutBuilder(tab, cfg, "").selectLayout();
    }

    private final TabModel tab;
    private final Config cfg;
    private final String self;
    private final Set<String> hide = new HashSet<>();
    private String mode = AreaModes.OTHER;
    private final Set<TabModel.Item> consumed = Collections.newSetFromMap(new IdentityHashMap<>());

    private LayoutBuilder(TabModel tab, Config cfg, String selfName) {
        this.tab = tab;
        this.cfg = cfg;
        this.self = selfName == null ? "" : selfName;
        this.mode = AreaModes.detect(tab);
        for (String h : cfg.hide) addHide(h);
    }

    private void addHide(String h) {
        String k = Keys.norm(h);
        if (!k.isEmpty()) hide.add(k);
    }

    // ------------------------------------------------------------------ tokens

    private interface Token {
    }

    private record Lit(String s) implements Token {
    }

    private record Ph(String content) implements Token {
    }

    private enum Marker implements Token {OPT_START, OPT_END}

    private record Eval(Line line, Fmt end, List<TabModel.Item> items) {
    }

    private record Resolved(List<Run> runs, List<TabModel.Item> items) {
    }

    private record Multi(List<OutLine> lines, List<TabModel.Item> items) {
    }

    private static final class Deferred {
        String filter;
        Line pre = Line.EMPTY;
        Line post = Line.EMPTY;
        OutLine.Align align;
    }

    private static final class Slot {
        final List<OutLine> lines = new ArrayList<>();
        Deferred deferred;
        List<TabModel.Item> consumedItems;
    }

    // ------------------------------------------------------------------ main

    private LayoutOut run(boolean keepEmptyPanels) {
        Config.LayoutCfg lc = selectLayout();
        LayoutOut out = new LayoutOut(lc == null ? "none" : lc.name);
        if (lc == null) return out;
        if (lc.hide != null) for (String h : lc.hide) addHide(h);

        for (String d : lc.drop) {
            if (d == null) continue;
            if (d.contains("/")) {
                dropRef(d);
                continue;
            }
            String k = Keys.norm(d);
            if (!k.isEmpty()) drop(k);
        }

        List<Slot> headerSlots = cfg.header.enabled ? expandAll(cfg.header.lines) : new ArrayList<>();
        List<String> panelIds = new ArrayList<>();
        List<Integer> panelRows = new ArrayList<>();
        List<Integer> panelCfgIdx = new ArrayList<>();
        List<List<Slot>> panelSlots = new ArrayList<>();
        for (int pi = 0; pi < lc.panels.size(); pi++) {
            Config.PanelCfg p = lc.panels.get(pi);
            if (!p.enabled) continue;
            panelCfgIdx.add(pi);
            panelIds.add(p.id);
            panelRows.add(p.maxRows);
            panelSlots.add(expandAll(p.lines));
        }
        List<Slot> footerSlots = cfg.footer.enabled ? expandAll(cfg.footer.lines) : new ArrayList<>();

        resolveDeferred(headerSlots);
        for (List<Slot> s : panelSlots) resolveDeferred(s);
        resolveDeferred(footerSlots);

        for (int i = 0; i < panelSlots.size(); i++) {
            List<Slot> slots = panelSlots.get(i);
            for (int j = 0; j < slots.size(); j++) {
                Slot sl = slots.get(j);
                List<TabModel.Item> items = sl.consumedItems;
                if (items == null) {
                    items = new ArrayList<>();
                    for (OutLine ol : sl.lines) if (ol.item != null) items.add(ol.item);
                }
                for (OutLine ol : sl.lines) {
                    ol.srcPanel = panelCfgIdx.get(i);
                    ol.srcLine = j;
                    ol.consumed = items;
                }
            }
        }

        out.header.addAll(finish(headerSlots));
        for (int i = 0; i < panelSlots.size(); i++) {
            List<OutLine> lines = finish(panelSlots.get(i));
            if (!lines.isEmpty() || keepEmptyPanels) {
                out.panels.add(new LayoutOut.PanelOut(panelIds.get(i), panelRows.get(i), lines, panelCfgIdx.get(i)));
            }
        }
        out.footer.addAll(finish(footerSlots));
        return out;
    }

    /** Order: layout listing this exact area name, layout for this area type, then the fallback layout. */
    Config.LayoutCfg selectLayout() {
        if (cfg.layouts == null || cfg.layouts.isEmpty()) return null;
        Config.LayoutCfg byMode = null;
        Config.LayoutCfg fallback = null;
        Config.LayoutCfg firstEnabled = null;
        for (Config.LayoutCfg l : cfg.layouts) {
            if (l == null || !l.enabled) continue;
            if (firstEnabled == null) firstEnabled = l;
            if (l.areas != null && !l.areas.isEmpty()) {
                for (String a : l.areas) if (Keys.norm(a).equals(tab.areaKey)) return l;
                continue;
            }
            if (l.mode != null && !l.mode.isEmpty()) {
                if (l.mode.equals(mode) && byMode == null) byMode = l;
                continue;
            }
            if (fallback == null) fallback = l;
        }
        if (byMode != null) return byMode;
        if (fallback != null) return fallback;
        return firstEnabled;
    }

    private List<Slot> expandAll(List<String> templates) {
        List<Slot> slots = new ArrayList<>();
        if (templates == null) return slots;
        for (String t : templates) slots.add(expandLine(t));
        return slots;
    }

    // ------------------------------------------------------------------ hidden / consumed

    private boolean hiddenBlock(TabModel.Block b) {
        if (!b.key.isEmpty() && hide.contains(b.key)) return true;
        return b.group != null && hide.contains(b.group.key);
    }

    private boolean hidden(TabModel.Item it) {
        if (it.ad && cfg.footer.hideAd) return true;
        if (!it.key.isEmpty() && hide.contains(it.key)) return true;
        if (it.block != null && !it.block.key.isEmpty() && hide.contains(it.block.key)) return true;
        return it.group != null && hide.contains(it.group.key);
    }

    private void dropRef(String ref) {
        TabModel.Item it = ItemRefs.find(tab, ref);
        if (it != null) consumed.add(it);
    }

    private OutLine itemLine(TabModel.Item it, boolean flat) {
        OutLine ol;
        if (it.isTitle) {
            ol = OutLine.text(it.line, OutLine.Align.CENTER, 0, true);
        } else if (it.isHeader) {
            ol = OutLine.text(it.line, OutLine.Align.LEFT, 0, true);
        } else {
            int indent = !flat && it.block != null && it.block.header != null ? cfg.style.bodyIndent : 0;
            ol = OutLine.text(it.line, OutLine.Align.LEFT, indent, false);
        }
        ol.item = it;
        return ol;
    }

    private void drop(String key) {
        for (TabModel.Item it : tab.allItems()) {
            boolean match = it.key.equals(key)
                    || (it.block != null && it.block.key.equals(key))
                    || (it.group != null && it.group.key.equals(key));
            if (match) consumed.add(it);
        }
    }

    // ------------------------------------------------------------------ template expansion

    private static final java.util.Set<String> MULTI = java.util.Set.of("block", "body", "group", "players", "rest", "drop", "item", "flat");

    private static String fnName(String content) {
        int c = content.indexOf(':');
        return (c < 0 ? content : content.substring(0, c)).trim().toLowerCase(Locale.ROOT);
    }

    private static String fnArg(String content) {
        int c = content.indexOf(':');
        if (c < 0) return "";
        String a = content.substring(c + 1);
        int bar = a.indexOf('|');
        if (bar >= 0) a = a.substring(0, bar);
        return a.trim();
    }

    private static boolean isMulti(String content) {
        return MULTI.contains(fnName(content));
    }

    private static List<Token> tokenize(String s) {
        List<Token> out = new ArrayList<>();
        StringBuilder lit = new StringBuilder();
        int n = s.length();
        int i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if (c == '{') {
                if (i + 1 < n && s.charAt(i + 1) == '?') {
                    flush(out, lit);
                    out.add(Marker.OPT_START);
                    i += 2;
                    continue;
                }
                if (i + 1 < n && s.charAt(i + 1) == '{') {
                    lit.append('{');
                    i += 2;
                    continue;
                }
                int j = s.indexOf('}', i + 1);
                if (j < 0) {
                    lit.append(c);
                    i++;
                    continue;
                }
                flush(out, lit);
                out.add(new Ph(s.substring(i + 1, j)));
                i = j + 1;
                continue;
            }
            if (c == '?' && i + 1 < n && s.charAt(i + 1) == '}') {
                flush(out, lit);
                out.add(Marker.OPT_END);
                i += 2;
                continue;
            }
            if (c == '}' && i + 1 < n && s.charAt(i + 1) == '}') {
                lit.append('}');
                i += 2;
                continue;
            }
            lit.append(c);
            i++;
        }
        flush(out, lit);
        return out;
    }

    private static void flush(List<Token> out, StringBuilder lit) {
        if (lit.length() > 0) {
            out.add(new Lit(lit.toString()));
            lit.setLength(0);
        }
    }

    private Slot expandLine(String tpl) {
        Slot slot = new Slot();
        if (tpl == null) return slot;
        OutLine.Align explicit = null;
        String s = tpl;
        String low = s.toLowerCase(Locale.ROOT);
        if (low.startsWith("<center>")) {
            explicit = OutLine.Align.CENTER;
            s = s.substring(8);
        } else if (low.startsWith("<right>")) {
            explicit = OutLine.Align.RIGHT;
            s = s.substring(7);
        } else if (low.startsWith("<left>")) {
            explicit = OutLine.Align.LEFT;
            s = s.substring(6);
        }
        String stripped = s.trim();
        if (stripped.equals("---")) {
            slot.lines.add(OutLine.rule());
            return slot;
        }
        if (stripped.isEmpty()) {
            slot.lines.add(OutLine.blank());
            return slot;
        }
        if (stripped.equalsIgnoreCase("{blank}")) {
            // a completely empty row, as tall as a text line; unlike the small gap it is never merged or trimmed
            slot.lines.add(OutLine.text(Line.EMPTY, OutLine.Align.LEFT, 0, false));
            return slot;
        }
        s = Legacy.convertAmpersands(s);
        List<Token> toks = tokenize(s);
        OutLine.Align base = explicit == null ? OutLine.Align.LEFT : explicit;

        int mi = -1;
        for (int i = 0; i < toks.size(); i++) {
            if (toks.get(i) instanceof Ph p && isMulti(p.content())) {
                mi = i;
                break;
            }
        }
        if (mi < 0) {
            Eval e = evalSingle(toks, Fmt.NONE);
            if (e != null && !e.line().isBlank()) {
                consumed.addAll(e.items());
                slot.consumedItems = e.items();
                slot.lines.add(OutLine.text(e.line(), base, 0, false));
            }
            return slot;
        }

        Ph mp = (Ph) toks.get(mi);
        Eval pe = evalSingle(new ArrayList<>(toks.subList(0, mi)), Fmt.NONE);
        if (pe == null) return slot;
        Eval qe = evalSingle(new ArrayList<>(toks.subList(mi + 1, toks.size())), pe.end());
        if (qe == null) return slot;
        String name = fnName(mp.content());
        String arg = fnArg(mp.content());

        if (name.equals("rest")) {
            Deferred d = new Deferred();
            d.filter = arg.isEmpty() ? null : Keys.norm(arg);
            d.pre = pe.line();
            d.post = qe.line();
            d.align = explicit;
            consumed.addAll(pe.items());
            consumed.addAll(qe.items());
            slot.deferred = d;
            return slot;
        }

        Multi m = resolveMulti(name, arg);
        if (m == null) return slot;
        consumed.addAll(m.items());
        consumed.addAll(pe.items());
        consumed.addAll(qe.items());
        slot.consumedItems = m.items();
        for (OutLine ol : m.lines()) {
            OutLine o = ol.withPrefixSuffix(pe.line(), qe.line());
            if (explicit != null) o.align = explicit;
            slot.lines.add(o);
        }
        return slot;
    }

    private Eval evalSingle(List<Token> toks, Fmt start) {
        List<Run> out = new ArrayList<>();
        List<TabModel.Item> items = new ArrayList<>();
        Fmt tpl = start;
        boolean inGroup = false;
        boolean failed = false;
        int gRuns = 0;
        int gItems = 0;
        Fmt gFmt = start;
        for (Token t : toks) {
            if (t instanceof Lit l) {
                Legacy.Parser p = new Legacy.Parser(tpl, Fmt.NONE).feed(l.s());
                List<Run> rs = p.finish();
                tpl = p.fmt();
                if (!(inGroup && failed)) out.addAll(rs);
            } else if (t == Marker.OPT_START) {
                if (inGroup) continue;
                inGroup = true;
                failed = false;
                gRuns = out.size();
                gItems = items.size();
                gFmt = tpl;
            } else if (t == Marker.OPT_END) {
                if (!inGroup) continue;
                if (failed) {
                    truncate(out, gRuns);
                    truncate(items, gItems);
                    tpl = gFmt;
                }
                inGroup = false;
                failed = false;
            } else if (t instanceof Ph ph) {
                if (isMulti(ph.content())) return null;
                if (inGroup && failed) continue;
                Resolved r = resolveSingle(ph.content(), tpl);
                if (r == null) {
                    if (inGroup) {
                        failed = true;
                        continue;
                    }
                    return null;
                }
                out.addAll(r.runs());
                items.addAll(r.items());
            }
        }
        if (inGroup && failed) {
            truncate(out, gRuns);
            truncate(items, gItems);
            tpl = gFmt;
        }
        return new Eval(Line.fromRuns(out), tpl, items);
    }

    private static void truncate(List<?> list, int size) {
        while (list.size() > size) list.remove(list.size() - 1);
    }

    // ------------------------------------------------------------------ single-value placeholders

    private static final Pattern NUMBER = Pattern.compile("[-+]?\\d[\\d,]*(?:\\.\\d+)?");

    private Resolved resolveSingle(String content, Fmt tpl) {
        String c = content;
        String fallback = null;
        int bar = c.indexOf('|');
        if (bar >= 0) {
            fallback = c.substring(bar + 1);
            c = c.substring(0, bar);
        }
        Resolved r = resolveCore(c.trim(), tpl);
        if (r == null && fallback != null) {
            List<Run> runs = new Legacy.Parser(tpl, Fmt.NONE).feed(fallback).finish();
            return new Resolved(runs, List.of());
        }
        return r;
    }

    private Resolved resolveCore(String c, Fmt tpl) {
        String mod = "";
        String low = c.toLowerCase(Locale.ROOT);
        if (low.endsWith(".plain")) {
            mod = "plain";
            c = c.substring(0, c.length() - 6);
        } else if (low.endsWith(".num")) {
            mod = "num";
            c = c.substring(0, c.length() - 4);
        }
        Line value;
        List<TabModel.Item> items;
        if (fnName(c).equals("inline")) {
            Inline in = inline(fnArg(c));
            if (in == null) return null;
            value = in.line;
            items = in.items;
        } else {
            String scopeKey = null;
            String name = c;
            int gt = c.indexOf('>');
            if (gt >= 0) {
                scopeKey = Keys.norm(c.substring(0, gt));
                name = c.substring(gt + 1);
            }
            String k = Keys.norm(name);
            if (k.isEmpty()) return null;
            TabModel.Var v = scopeKey == null ? tab.vars.get(k) : tab.scoped.get(scopeKey + ">" + k);
            if (v == null) return null;
            if (v.source != null && hidden(v.source)) return null;
            value = v.value;
            items = v.source == null ? List.of() : List.of(v.source);
        }
        if (value == null || value.isBlank()) return null;

        List<Run> runs = new ArrayList<>();
        if (mod.equals("plain")) {
            runs.add(new Run(value.plain().trim(), tpl));
        } else if (mod.equals("num")) {
            Matcher m = NUMBER.matcher(value.plain());
            if (!m.find()) return null;
            runs.add(new Run(m.group(), tpl));
        } else {
            for (Run r : value.runs()) runs.add(new Run(r.text(), r.fmt().inheritFrom(tpl)));
        }
        return new Resolved(runs, items);
    }

    private record Inline(Line line, List<TabModel.Item> items) {
    }

    private Inline inline(String arg) {
        TabModel.Block b = tab.block(Keys.norm(arg));
        if (b == null || hiddenBlock(b)) return null;
        List<Line> parts = new ArrayList<>();
        List<TabModel.Item> items = new ArrayList<>();
        for (TabModel.Item it : b.items) {
            if (hidden(it)) continue;
            parts.add(it.line);
            items.add(it);
        }
        if (parts.isEmpty()) return null;
        if (b.header != null) items.add(b.header);
        Line sep = Line.of(Legacy.convertAmpersands(cfg.style.inlineSeparator));
        return new Inline(Line.join(parts, sep), items);
    }

    // ------------------------------------------------------------------ multi-line placeholders

    private Multi resolveMulti(String name, String arg) {
        switch (name) {
            case "players": {
                String a = arg.toLowerCase(Locale.ROOT);
                return players(a.equals("list") ? 1 : a.equals("title") ? 2 : 0);
            }
            case "block":
            case "body": {
                TabModel.Block b = tab.block(Keys.norm(arg));
                if (b == null || hiddenBlock(b)) return null;
                List<OutLine> lines = new ArrayList<>();
                List<TabModel.Item> items = new ArrayList<>();
                blockLines(b, name.equals("block"), lines, items);
                return lines.isEmpty() ? null : new Multi(lines, items);
            }
            case "group": {
                TabModel.Group g = tab.group(Keys.norm(arg));
                if (g == null || hide.contains(g.key)) return null;
                List<OutLine> lines = new ArrayList<>();
                List<TabModel.Item> items = new ArrayList<>();
                if (g.title != null && !hidden(g.title)) {
                    OutLine tl = OutLine.text(g.title.line, OutLine.Align.CENTER, 0, true);
                    tl.item = g.title;
                    lines.add(tl);
                    items.add(g.title);
                }
                for (TabModel.Block b : g.blocks) {
                    if (hiddenBlock(b)) continue;
                    blockLines(b, true, lines, items);
                }
                boolean hasText = false;
                for (OutLine o : lines) if (!o.header || o.align != OutLine.Align.CENTER) hasText = true;
                return lines.isEmpty() || !hasText ? null : new Multi(lines, items);
            }
            case "item":
            case "flat": {
                TabModel.Item it = ItemRefs.find(tab, arg);
                if (it == null || hidden(it)) return null;
                List<OutLine> lines = new ArrayList<>();
                lines.add(itemLine(it, name.equals("flat")));
                List<TabModel.Item> items = new ArrayList<>();
                items.add(it);
                return new Multi(lines, items);
            }
            case "drop": {
                String k = Keys.norm(arg);
                if (!k.isEmpty()) drop(k);
                return new Multi(new ArrayList<>(), new ArrayList<>());
            }
            default:
                return null;
        }
    }

    private void blockLines(TabModel.Block b, boolean withHeader, List<OutLine> out, List<TabModel.Item> items) {
        boolean hdr = withHeader && b.header != null && !hidden(b.header);
        if (hdr) {
            OutLine hl = OutLine.text(b.header.line, OutLine.Align.LEFT, 0, true);
            hl.item = b.header;
            out.add(hl);
            items.add(b.header);
        } else if (b.header != null && !withHeader) {
            items.add(b.header);
        }
        for (TabModel.Item it : b.items) {
            if (hidden(it)) continue;
            OutLine il = OutLine.text(it.line, OutLine.Align.LEFT, hdr ? cfg.style.bodyIndent : 0, false);
            il.item = it;
            out.add(il);
            items.add(it);
        }
    }

    // ------------------------------------------------------------------ players

    private static final Pattern LEVEL = Pattern.compile("^\\[(\\d+)]");
    private static final Pattern LEADING_TAG = Pattern.compile("^\\[[^\\]]*]\\s*");
    private static final Pattern TRAILING_ICON = Pattern.compile("\\s+[^A-Za-z0-9_\\s\\[\\]()]+$");

    private record PItem(TabModel.Item item, int level, String name) {
    }

    /** part: 0 = title and list, 1 = list only, 2 = title only. */
    private Multi players(int part) {
        TabModel.Group g = tab.group("players");
        if (g == null || hide.contains("players")) return null;
        List<TabModel.Item> all = new ArrayList<>();
        List<PItem> ps = new ArrayList<>();
        for (TabModel.Item it : g.allItems()) {
            if (hidden(it)) continue;
            all.add(it);
            String plain = it.line.plain().trim();
            int level = -1;
            Matcher lm = LEVEL.matcher(plain);
            if (lm.find()) {
                try {
                    level = Integer.parseInt(lm.group(1));
                } catch (NumberFormatException ignored) {
                    level = -1;
                }
            }
            String rest = plain;
            while (true) {
                Matcher tm = LEADING_TAG.matcher(rest);
                if (!tm.find()) break;
                rest = rest.substring(tm.end());
            }
            String name = rest.split("\\s+", 2)[0];
            ps.add(new PItem(it, level, name));
        }
        if (ps.isEmpty()) return null;

        String sort = cfg.players.sort == null ? "server" : cfg.players.sort.toLowerCase(Locale.ROOT);
        if (sort.equals("level")) {
            ps.sort(Comparator.comparingInt((PItem p) -> p.level()).reversed());
        } else if (sort.equals("name")) {
            ps.sort(Comparator.comparing(PItem::name, String.CASE_INSENSITIVE_ORDER));
        }
        if (cfg.players.selfFirst && !self.isEmpty()) {
            List<PItem> first = new ArrayList<>();
            List<PItem> others = new ArrayList<>();
            for (PItem p : ps) (p.name().equalsIgnoreCase(self) ? first : others).add(p);
            ps = new ArrayList<>(first);
            ps.addAll(others);
        }

        List<OutLine> lines = new ArrayList<>();
        List<TabModel.Item> items = new ArrayList<>();
        if (part != 2) items.addAll(all);
        if (part != 1 && g.title != null) items.add(g.title);
        if (part != 1 && cfg.players.showTitle && g.title != null && !hidden(g.title)) {
            OutLine tl = OutLine.text(g.title.line, OutLine.Align.CENTER, 0, true);
            tl.item = g.title;
            lines.add(tl);
        }
        int max = cfg.players.max;
        int shown = 0;
        if (part == 2) ps = new ArrayList<>();
        for (PItem p : ps) {
            if (max > 0 && shown >= max) break;
            Line l = p.item().line;
            if (cfg.players.stripIcons) {
                Matcher m = TRAILING_ICON.matcher(l.plain());
                if (m.find()) l = l.slice(0, m.start());
            }
            OutLine ol = OutLine.text(l, OutLine.Align.LEFT, 0, false);
            ol.item = p.item();
            ol.self = cfg.players.highlightSelf && !self.isEmpty() && p.name().equalsIgnoreCase(self);
            lines.add(ol);
            shown++;
        }
        if (part != 2 && max > 0 && ps.size() > max) {
            lines.add(OutLine.text(Line.of("\u00A78+" + (ps.size() - max) + " more"), OutLine.Align.LEFT, 0, false));
        }
        return new Multi(lines, items);
    }

    // ------------------------------------------------------------------ {rest}

    private void resolveDeferred(List<Slot> slots) {
        for (Slot s : slots) {
            if (s.deferred == null) continue;
            Deferred d = s.deferred;
            for (OutLine ol : resolveRest(d.filter)) {
                OutLine o = ol.withPrefixSuffix(d.pre, d.post);
                if (d.align != null) o.align = d.align;
                s.lines.add(o);
            }
        }
    }

    private List<OutLine> resolveRest(String filter) {
        List<OutLine> out = new ArrayList<>();
        List<TabModel.Group> groups = new ArrayList<>();
        if (filter == null) {
            groups.addAll(tab.groups);
        } else {
            for (TabModel.Group g : tab.groups) if (g.key.equals(filter)) groups.add(g);
            if (tab.footer != null && tab.footer.key.equals(filter)) groups.add(tab.footer);
        }
        for (TabModel.Group g : groups) {
            if (hide.contains(g.key)) continue;
            List<OutLine> gl = new ArrayList<>();
            List<TabModel.Item> used = new ArrayList<>();
            for (TabModel.Block b : g.blocks) {
                if (hiddenBlock(b)) continue;
                List<TabModel.Item> rem = new ArrayList<>();
                for (TabModel.Item it : b.items) if (!consumed.contains(it) && !hidden(it)) rem.add(it);
                boolean hdr = b.header != null && !consumed.contains(b.header) && !hidden(b.header)
                        && (!rem.isEmpty() || b.items.isEmpty());
                if (!hdr && rem.isEmpty()) continue;
                if (hdr) {
                    OutLine hl = OutLine.text(b.header.line, OutLine.Align.LEFT, 0, true);
                    hl.item = b.header;
                    gl.add(hl);
                    used.add(b.header);
                }
                for (TabModel.Item it : rem) {
                    OutLine il = OutLine.text(it.line, OutLine.Align.LEFT, hdr ? cfg.style.bodyIndent : 0, false);
                    il.item = it;
                    gl.add(il);
                    used.add(it);
                }
            }
            if (gl.isEmpty()) continue;
            TabModel.Item t = g.title;
            if (t != null && cfg.style.showGroupTitles && !consumed.contains(t) && !hidden(t)) {
                OutLine tl = OutLine.text(t.line, OutLine.Align.CENTER, 0, true);
                tl.item = t;
                gl.add(0, tl);
                used.add(t);
            }
            consumed.addAll(used);
            out.addAll(gl);
        }
        return out;
    }

    // ------------------------------------------------------------------ finishing

    private List<OutLine> finish(List<Slot> slots) {
        List<OutLine> out = new ArrayList<>();
        for (Slot s : slots) {
            for (OutLine ol : s.lines) {
                if (ol.kind != OutLine.Kind.TEXT) {
                    if (out.isEmpty()) continue;
                    if (out.get(out.size() - 1).kind != OutLine.Kind.TEXT) continue;
                }
                out.add(ol);
            }
        }
        while (!out.isEmpty() && out.get(out.size() - 1).kind != OutLine.Kind.TEXT) out.remove(out.size() - 1);
        for (int i = 1; i < out.size(); i++) {
            OutLine ol = out.get(i);
            if (ol.header && out.get(i - 1).kind == OutLine.Kind.TEXT) ol.gapBefore = cfg.style.blockGap;
        }
        return out;
    }
}
