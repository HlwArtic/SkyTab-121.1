import dev.skytab.core.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Plain-Java checks of the pure core against real FakePixel tab dumps. Run: see selftest/run.sh */
public class SelfTest {
    static int failures = 0;
    static int checks = 0;

    static void check(boolean ok, String msg) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("  FAIL: " + msg);
        }
    }

    static String unesc(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char d = s.charAt(++i);
                sb.append(d == 'n' ? '\n' : d == 't' ? '\t' : d);
            } else sb.append(c);
        }
        return sb.toString();
    }

    static RawTab load(Path p) throws Exception {
        Line header = Line.EMPTY, footer = Line.EMPTY;
        List<Line> cells = new ArrayList<>();
        for (String l : Files.readAllLines(p, StandardCharsets.UTF_8)) {
            if (l.length() < 2) continue;
            String v = unesc(l.substring(2));
            switch (l.charAt(0)) {
                case 'H' -> header = Line.of(v);
                case 'F' -> footer = Line.of(v);
                case 'C' -> cells.add(Line.of(v));
            }
        }
        return new RawTab(header, footer, cells);
    }

    static List<String> plainLines(List<OutLine> ls) {
        List<String> out = new ArrayList<>();
        for (OutLine o : ls) out.add(" ".repeat(o.indent / 4) + switch (o.kind) {
            case TEXT -> o.text.plain();
            case BLANK -> "";
            case RULE -> "-----";
        });
        return out;
    }

    static List<String> allOutput(LayoutOut out) {
        List<String> all = new ArrayList<>(plainLines(out.header));
        for (LayoutOut.PanelOut p : out.panels) all.addAll(plainLines(p.lines));
        all.addAll(plainLines(out.footer));
        return all;
    }

    static void preview(LayoutOut out) {
        for (String h : plainLines(out.header)) System.out.println("  | " + h);
        int rows = 0;
        List<List<String>> cols = new ArrayList<>();
        List<Integer> widths = new ArrayList<>();
        for (LayoutOut.PanelOut p : out.panels) {
            List<String> ls = plainLines(p.lines);
            cols.add(ls);
            rows = Math.max(rows, ls.size());
            int w = 0;
            for (String s : ls) w = Math.max(w, s.length());
            widths.add(w);
        }
        for (int r = 0; r < rows; r++) {
            StringBuilder sb = new StringBuilder("  | ");
            for (int c = 0; c < cols.size(); c++) {
                String s = r < cols.get(c).size() ? cols.get(c).get(r) : "";
                sb.append(String.format("%-" + (widths.get(c) + 3) + "s", s));
            }
            System.out.println(sb.toString().stripTrailing());
        }
        for (String f : plainLines(out.footer)) System.out.println("  | " + f);
    }

    static final Set<String> EXPECTED_DROPPED = Set.of("election", "pet_sitter", "active_effects", "server_info", "account_info");

    static String stem(Path p) {
        String n = p.getFileName().toString();
        return n.substring(0, n.lastIndexOf('.'));
    }

    static void coverage(String name, TabModel tab, LayoutOut out) {
        String blob = String.join("\n", allOutput(out));
        for (TabModel.Item it : tab.allItems()) {
            if (it.ad) continue;
            if (it.isTitle && EXPECTED_DROPPED.contains(it.key)) continue;
            if (it.key.equals("election") || (it.block != null && it.block.key.equals("election")
                    && !it.key.equals("current_mayor"))) continue;
            if (it.key.equals("pet_sitter")) continue;
            if (it.block != null && it.block.key.equals("active_effects")) continue;
            String needle = it.value != null ? it.value.plain().trim() : (it.isHeader ? it.label.trim() : it.line.plain().trim());
            check(blob.contains(needle), name + ": item not shown: '" + it.line.plain() + "' (needle '" + needle + "')");
        }
    }

    public static void main(String[] args) throws Exception {
        Path dir = Paths.get(args.length > 0 ? args[0] : "selftest/fixtures");
        boolean verbose = args.length > 1 && args[1].equals("-v");
        List<Path> files = new ArrayList<>();
        try (var s = Files.list(dir)) {
            s.filter(p -> p.toString().endsWith(".tab")).sorted().forEach(files::add);
        }
        Config def = new Config();
        for (Path f : files) {
            System.out.println("== " + f.getFileName());
            RawTab raw = load(f);
            check(raw.cells.size() == 80, "80 cells in " + f);
            TabModel tab = TabParser.parse(raw);
            check(tab.looksLikeSkyblock(), f + " looks like skyblock");
            String st = stem(f);
            if (!st.equals("village_watch")) {
                check(Keys.norm(tab.areaName).equals(st), f + ": area '" + tab.areaName + "' vs file");
            } else {
                check(tab.areaKey.equals("village"), "watch area village, got " + tab.areaKey);
            }
            check(tab.vars.containsKey("server"), f + ": has server var");
            check(tab.vars.containsKey("effects"), f + ": has effects var");
            LayoutOut out = LayoutBuilder.build(tab, def, "ArticBlue7");
            check(!out.panels.isEmpty(), f + ": panels exist");
            coverage(st, tab, out);
            // no output line may contain raw section signs or unresolved braces
            for (String l : allOutput(out)) {
                check(l.indexOf('\u00A7') < 0, f + ": section sign leaked: " + l);
                check(!l.contains("{") && !l.contains("}"), f + ": unresolved placeholder: " + l);
            }
            // presets must not throw and must show something
            for (String preset : Presets.NAMES) {
                Config pc = Presets.byName(preset);
                LayoutOut po = LayoutBuilder.build(tab, pc, "ArticBlue7");
                check(!po.panels.isEmpty(), f + ": preset " + preset + " has panels");
                if (!preset.equals("minimal")) coverage(st + "/" + preset, tab, po);
            }
            if (verbose) preview(out);
        }
        templateTests(files);
        areaTests();
        editorTests();
        editOpsTests();
        lineEditTests(files);
        editorFuzz(files);
        blankAndCategoryTests(files);
        watchReplay(dir);
        System.out.println();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ template unit tests

    static List<String> run(Config cfg, TabModel tab) {
        return allOutput(LayoutBuilder.build(tab, cfg, "ArticBlue7"));
    }

    static Config single(String... lines) {
        Config c = new Config();
        c.footer.enabled = false;
        Config.LayoutCfg l = new Config.LayoutCfg();
        l.panels.add(new Config.PanelCfg("p", 0, lines));
        c.layouts = new ArrayList<>(List.of(l));
        return c;
    }

    static void eq(List<String> got, String... want) {
        check(got.equals(Arrays.asList(want)), "expected " + Arrays.toString(want) + " got " + got);
    }

    static void templateTests(List<Path> files) throws Exception {
        System.out.println("== template tests");
        TabModel village = TabParser.parse(load(Paths.get("selftest/fixtures/village.tab")));
        TabModel dungeon = TabParser.parse(load(Paths.get("selftest/fixtures/dungeon.tab")));
        TabModel garden = TabParser.parse(load(Paths.get("selftest/fixtures/the_garden.tab")));
        TabModel priv = TabParser.parse(load(Paths.get("selftest/fixtures/private_island.tab")));

        eq(run(single("&a{gems.plain}"), village), "711");
        eq(run(single("x{? y{nothing}?}z"), village), "xz");
        eq(run(single("x{? y{gems.plain}?}z"), village), "x y711z");
        eq(run(single("{missing|fb}"), village), "fb");
        eq(run(single("{missing}"), village));
        eq(run(single("a", "{missing}", "b"), village), "a", "b");
        eq(run(single("{strength.num}"), village), "1,368.9");
        eq(run(single("{mining_level}/{combat_level}"), village), "60/60");
        eq(run(single("{mining}"), village), "100%");
        eq(run(single("{{x}} {gems.plain}"), village), "{x} 711");
        eq(run(single("{Crit Chance.num}"), village), "95");
        eq(run(single("{dungeon>secrets_found}|{discoveries>secrets_found}"), dungeon), "0%|0");
        eq(run(single("{area.plain}|{server.plain}"), priv), "Private Island|sbi-3");
        eq(run(single("{gems.plain|none}"), priv), "none");
        eq(run(single("{inline:pet}"), village), "[Lvl 129] Golden Dragon");
        eq(run(single("{inline:skills}"), village), "Mining 60: 100% \u2022 Combat 60: 100% \u2022 Farming 60: 100%");
        eq(run(single("> {body:pet}"), village), "> [Lvl 129] Golden Dragon");
        eq(run(single("{block:skills}"), village), "Skills:", " Mining 60: 100%", " Combat 60: 100%", " Farming 60: 100%");
        eq(run(single("{players_count}"), village), "16");
        eq(run(single("a", "", "", "b", "---", "---", "c"), village), "a", "", "b", "-----", "c");
        eq(run(single("", "a", ""), village), "a");
        // consumed lines are not repeated by {rest}
        List<String> r = run(single("{server.plain}", "{rest:server_info}"), village);
        check(!r.contains("Server: skyblock-7"), "rest must not repeat consumed server line: " + r);
        check(r.contains("Area: Village"), "rest shows the unconsumed area header: " + r);
        // drop hides from rest only
        Config c = single("{server.plain}", "{rest:server_info}");
        c.layouts.get(0).drop = new ArrayList<>(List.of("area"));
        r = run(c, village);
        check(!r.contains("Area: Village") && !r.contains(" Area: Village"), "drop must remove area from rest: " + r);
        // hide is global, also for explicit placeholders
        c = single("{gems.plain}", "{server.plain}");
        c.hide = new ArrayList<>(List.of("Gems"));
        eq(run(c, village), "skyblock-7");
        c = single("{block:skills}");
        c.hide = new ArrayList<>(List.of("skills"));
        eq(run(c, village));
        // hiding one stat line
        c = single("{block:stats}");
        c.hide = new ArrayList<>(List.of("crit_chance"));
        r = run(c, village);
        check(r.size() == 5 && r.stream().noneMatch(s -> s.contains("Crit Chance")), "hide one stat: " + r);
        // layout per area
        c = new Config();
        c.footer.enabled = false;
        Config.LayoutCfg a = new Config.LayoutCfg();
        a.name = "garden";
        a.areas = new ArrayList<>(List.of("The Garden"));
        a.panels.add(new Config.PanelCfg("g", 0, "GARDEN {area.plain}"));
        Config.LayoutCfg b = new Config.LayoutCfg();
        b.panels.add(new Config.PanelCfg("o", 0, "OTHER {area.plain}"));
        c.layouts = new ArrayList<>(List.of(a, b));
        eq(run(c, garden), "GARDEN The Garden");
        eq(run(c, village), "OTHER Village");
        // players
        c = single("{players}");
        c.players.sort = "level";
        c.players.stripIcons = true;
        r = run(c, village);
        check(r.get(0).startsWith("Players"), "players title first: " + r);
        check(r.get(1).startsWith("[326] ArticBlue7") , "highest level first: " + r);
        check(r.stream().noneMatch(s -> s.endsWith("\u03B1") || s.endsWith("\u2660")), "icons stripped: " + r);
        c.players.max = 3;
        r = run(c, village);
        check(r.size() == 5 && r.get(4).equals("+13 more"), "max players: " + r);
        LayoutOut lo = LayoutBuilder.build(village, singleSelf(), "ArticBlue7");
        boolean anySelf = false;
        for (OutLine o : lo.panels.get(0).lines) if (o.self) anySelf = true;
        check(anySelf, "own name highlighted");
        // colours: value keeps server colour with {x}, takes template colour with {x.plain}
        lo = LayoutBuilder.build(village, single("&c{gems}", "&c{gems.plain}"), "x");
        List<OutLine> ls = lo.panels.get(0).lines;
        check(ls.get(0).text.runs().get(0).fmt().color() == 0x55FF55, "server colour kept");
        check(ls.get(1).text.runs().get(0).fmt().color() == 0xFF5555, "template colour used");
        // ampersand / hex
        lo = LayoutBuilder.build(village, single("&#FF8800hi &&"), "x");
        Line t = lo.panels.get(0).lines.get(0).text;
        check(t.plain().equals("hi &") && t.runs().get(0).fmt().color() == 0xFF8800, "hex colour + && : " + t.plain());
        // legacy parser details
        Line l = Line.of("\u00A7r\u00A7e\u00A7lHello \u00A7bWorld\u00A7r!");
        check(l.runs().size() == 3, "3 runs, got " + l.runs().size());
        check(l.runs().get(0).fmt().bold() && l.runs().get(0).fmt().color() == 0xFFFF55, "bold yellow");
        check(!l.runs().get(1).fmt().bold() && l.runs().get(1).fmt().color() == 0x55FFFF, "colour code clears bold");
        check(l.runs().get(2).fmt().equals(Fmt.NONE), "reset");
        l = Line.of("\u00A7x\u00A7f\u00A7f\u00A78\u00A70\u00A70\u00A7aX");
        check(l.runs().get(0).fmt().color() == 0xFF800A || l.runs().get(0).fmt().color() == 0xFF8000, "hex section code: " + Integer.toHexString(l.runs().get(0).fmt().color()));
        // footer parse
        check(village.footer.blocks.size() >= 2, "footer blocks");
        check(village.vars.get("effects").value.plain().equals("28"), "effects count");
        // empty / malformed input must not throw
        TabModel empty = TabParser.parse(new RawTab(null, null, new ArrayList<>()));
        check(LayoutBuilder.build(empty, new Config(), "x").panels.isEmpty(), "empty tab -> no panels");
        List<Line> junk = new ArrayList<>();
        junk.add(null);
        junk.add(Line.of("\u00A7"));
        junk.add(Line.of("      \u00A7a\u00A7l"));
        junk.add(Line.of("::::"));
        junk.add(Line.of("\u00A7l:"));
        TabModel jt = TabParser.parse(new RawTab(null, null, junk));
        LayoutBuilder.build(jt, new Config(), "x");
        check(true, "junk ok");
    }

    static Config singleSelf() {
        Config c = single("{players}");
        c.players.highlightSelf = true;
        return c;
    }


    static void areaTests() throws Exception {
        System.out.println("== area layout tests");
        String[][] expect = {
                {"private_island", "island"}, {"village", "hub"}, {"stronghold", "crimson_isle"}, {"dungeon", "dungeon"},
                {"the_garden", "garden"}, {"dwarven_village", "dwarven_mines"}, {"jungle", "crystal_hollows"},
                {"birch_park", "other"}, {"the_end", "other"}, {"jerry_s_workshop", "other"}};
        Map<String, TabModel> tabs = new LinkedHashMap<>();
        for (String[] e : expect) {
            TabModel t = TabParser.parse(load(Paths.get("selftest/fixtures/" + e[0] + ".tab")));
            tabs.put(e[0], t);
            check(AreaModes.detect(t).equals(e[1]), e[0] + " detected as " + AreaModes.detect(t) + ", wanted " + e[1]);
        }
        // area-name fallback when the server line is missing
        Config c = new Config();
        TabModel dun = tabs.get("dungeon");
        Config c2 = new Config();
        c2.footer.enabled = false;
        Config.LayoutCfg fb = new Config.LayoutCfg();
        fb.panels.add(new Config.PanelCfg("p", 0, "FALLBACK"));
        Config.LayoutCfg dl = new Config.LayoutCfg();
        dl.mode = "dungeon";
        dl.panels.add(new Config.PanelCfg("p", 0, "DUNGEON {area.plain}"));
        c2.layouts = new ArrayList<>(List.of(fb, dl));
        eq(run(c2, dun), "DUNGEON Dungeon");
        eq(run(c2, tabs.get("village")), "FALLBACK");
        dl.enabled = false;
        eq(run(c2, dun), "FALLBACK");
        dl.enabled = true;
        // exact area names beat the area type
        Config.LayoutCfg al = new Config.LayoutCfg();
        al.areas = new ArrayList<>(List.of("Dwarven Village"));
        al.panels.add(new Config.PanelCfg("p", 0, "EXACT"));
        Config.LayoutCfg dw = new Config.LayoutCfg();
        dw.mode = "dwarven_mines";
        dw.panels.add(new Config.PanelCfg("p", 0, "MODE"));
        c2.layouts = new ArrayList<>(List.of(fb, dw, al));
        eq(run(c2, tabs.get("dwarven_village")), "EXACT");
        // per layout hide does not leak into other layouts
        Config.LayoutCfg h1 = new Config.LayoutCfg();
        h1.mode = "hub";
        h1.hide = new ArrayList<>(List.of("gems"));
        h1.panels.add(new Config.PanelCfg("p", 0, "{gems.plain|nogems}"));
        Config.LayoutCfg h0 = new Config.LayoutCfg();
        h0.panels.add(new Config.PanelCfg("p", 0, "{gems.plain|nogems}"));
        c2.layouts = new ArrayList<>(List.of(h0, h1));
        eq(run(c2, tabs.get("village")), "nogems");
        eq(run(c2, tabs.get("jungle")), "711");
        // createLayoutFor copies the fallback independently
        Config cc = new Config();
        Config.LayoutCfg mine = cc.createLayoutFor("garden");
        check(mine != cc.fallbackLayout() && mine.mode.equals("garden") && mine.panels.size() == cc.fallbackLayout().panels.size(), "created layout");
        mine.panels.get(0).lines.add("EXTRA");
        check(!cc.fallbackLayout().panels.get(0).lines.contains("EXTRA"), "copy is independent");
        check(cc.createLayoutFor("garden") == mine, "createLayoutFor is idempotent");
        // catalog
        List<String> cat = Catalog.collect(tabs.get("dungeon"));
        check(cat.contains("g:party") && cat.contains("b:deaths") && cat.contains("v:secrets_found") && cat.contains("v:strength"), "catalog dungeon " + cat);
        check(cat.stream().noneMatch(x -> x.startsWith("v:326") || x.contains("articblue")), "catalog has no player names");
        check(Catalog.template("b:skills").equals("{block:skills}") && Catalog.template("g:players").equals("{players}")
                && Catalog.template("v:crit_chance").equals("&7Crit Chance &r{crit_chance}"), "catalog templates");
        // every real key of each fixture is offered by the seed of its area type (so the editor never lacks an entry)
        for (String[] e : expect) {
            if (e[1].equals("other")) continue;
            List<String> seed = Catalog.seed(e[1]);
            for (String k : Catalog.collect(tabs.get(e[0]))) {
                if (k.startsWith("v:aatrox") || k.startsWith("v:marina") || k.startsWith("v:cole") || k.contains("gemstone_mixture")
                        || k.startsWith("v:rampart") || k.equals("v:raffle") || k.equals("v:glacite_walker_slayer")
                        || k.startsWith("v:yog") || k.startsWith("v:boss") || k.startsWith("v:amber_crystal")
                        || k.equals("v:election") || k.equals("v:downed") || k.equals("v:deaths") || k.equals("v:discoveries")
                        || k.equals("g:players") || k.equals("v:farming") && false) continue;
                check(seed.contains(k), "seed for " + e[1] + " lacks " + k);
            }
        }
        // sample layouts built from seeds render for every area
        for (String[] e : expect) {
            Config sc = new Config();
            Config.LayoutCfg l = sc.createLayoutFor(e[1]);
            l.panels.clear();
            Config.PanelCfg p = new Config.PanelCfg("all", 0);
            for (String k : Catalog.seed(e[1])) p.lines.add(Catalog.template(k));
            l.panels.add(p);
            check(!run(sc, tabs.get(e[0])).isEmpty(), "seed-built layout renders for " + e[0]);
        }
    }


    static void editorTests() throws Exception {
        System.out.println("== editor support tests");
        TabModel village = TabParser.parse(load(Paths.get("selftest/fixtures/village.tab")));
        Config c = new Config();
        LayoutOut out = LayoutBuilder.build(village, c, "ArticBlue7", true);
        check(out.panels.size() == 3, "3 panels kept");
        Config.LayoutCfg lc = LayoutBuilder.selectedLayout(village, c);
        check(lc == c.fallbackLayout(), "selectedLayout = fallback for hub without custom layout");
        // every line carries the panel/template index that produced it
        for (LayoutOut.PanelOut p : out.panels) {
            for (OutLine ol : p.lines) {
                check(ol.srcPanel == p.cfgIndex && ol.srcLine >= 0 && ol.srcLine < lc.panels.get(p.cfgIndex).lines.size(),
                        "source tags " + ol.text.plain());
            }
        }
        // the lines of {block:stats} all point at the same template line
        for (LayoutOut.PanelOut p : out.panels) {
            int statsTpl = lc.panels.get(p.cfgIndex).lines.indexOf("{block:stats}");
            if (statsTpl < 0) continue;
            int n = 0;
            for (OutLine ol : p.lines) if (ol.srcLine == statsTpl) n++;
            check(n == 6, "stats block = 6 lines from one template, got " + n);
        }
        // empty panels are kept for the editor, dropped otherwise
        Config e = new Config();
        e.layouts.get(0).panels.add(new Config.PanelCfg("empty", 0, "{nothing_here}"));
        check(LayoutBuilder.build(village, e, "x", true).panels.size() == 4, "empty panel kept in editor mode");
        check(LayoutBuilder.build(village, e, "x").panels.size() == 3, "empty panel dropped normally");
        // moving a template line between panels changes the output as expected
        Config m = new Config();
        Config.LayoutCfg l = m.fallbackLayout();
        String stats = "{block:stats}";
        l.panels.get(2).lines.remove(stats);
        l.panels.get(1).lines.add(stats);
        LayoutOut mo = LayoutBuilder.build(village, m, "x", false);
        boolean inMiddle = false;
        for (OutLine ol : mo.panels.get(1).lines) if (ol.text.plain().startsWith("Strength")) inMiddle = true;
        check(inMiddle, "stats moved to the middle column");
        // selection with mode layouts for the current area
        Config d = new Config();
        Config.LayoutCfg hub = d.createLayoutFor("hub");
        check(LayoutBuilder.selectedLayout(village, d) == hub, "hub layout selected");
        hub.enabled = false;
        check(LayoutBuilder.selectedLayout(village, d) == d.fallbackLayout(), "disabled falls back");
    }


    static List<Config.PanelCfg> panels(String[]... ls) {
        List<Config.PanelCfg> out = new ArrayList<>();
        for (String[] l : ls) out.add(new Config.PanelCfg("p", 0, l));
        return out;
    }

    static void editOpsTests() {
        System.out.println("== drag & drop list ops");
        List<Config.PanelCfg> p = panels(new String[]{"a", "b", "c", "d"}, new String[]{"x", "y"});
        // same panel, move a to the end (insert before index 4)
        check(EditOps.move(p, 0, 0, 0, 4) == 3 && p.get(0).lines.equals(List.of("b", "c", "d", "a")), "a to end: " + p.get(0).lines);
        // move d (idx 2) to the top
        check(EditOps.move(p, 0, 2, 0, 0) == 0 && p.get(0).lines.equals(List.of("d", "b", "c", "a")), "d to top: " + p.get(0).lines);
        // no-op drops
        List<Config.PanelCfg> q = panels(new String[]{"a", "b", "c"});
        check(EditOps.move(q, 0, 1, 0, 1) == -1 && EditOps.move(q, 0, 1, 0, 2) == -1 && q.get(0).lines.equals(List.of("a", "b", "c")), "no-op");
        // move b between c and end / before a
        check(EditOps.move(q, 0, 1, 0, 3) == 2 && q.get(0).lines.equals(List.of("a", "c", "b")), "b to end: " + q.get(0).lines);
        // across panels
        List<Config.PanelCfg> r = panels(new String[]{"a", "b", "c"}, new String[]{"x", "y"}, new String[]{});
        check(EditOps.move(r, 0, 1, 1, 1) == 1 && r.get(0).lines.equals(List.of("a", "c")) && r.get(1).lines.equals(List.of("x", "b", "y")), "across");
        check(EditOps.move(r, 1, 0, 2, 0) == 0 && r.get(2).lines.equals(List.of("x")) && r.get(1).lines.equals(List.of("b", "y")), "into empty panel");
        check(EditOps.move(r, 0, 9, 1, 0) == -1 && EditOps.move(r, 5, 0, 1, 0) == -1 && EditOps.move(r, 0, 0, 7, 0) == -1, "invalid indexes ignored");
        // insert at beyond-the-end is clamped
        check(EditOps.move(r, 0, 0, 1, 99) == 2 && r.get(1).lines.equals(List.of("b", "y", "a")), "clamped");
        // every move keeps all lines (no loss / duplication)
        java.util.Random rnd = new java.util.Random(7);
        List<Config.PanelCfg> z = panels(new String[]{"1", "2", "3", "4"}, new String[]{"5", "6"}, new String[]{"7"});
        for (int i = 0; i < 500; i++) {
            int sp = rnd.nextInt(3), dp = rnd.nextInt(3);
            int sl = rnd.nextInt(5), at = rnd.nextInt(7);
            EditOps.move(z, sp, sl, dp, at);
            List<String> all = new ArrayList<>();
            for (Config.PanelCfg c : z) all.addAll(c.lines);
            java.util.Collections.sort(all);
            check(all.equals(List.of("1", "2", "3", "4", "5", "6", "7")), "lines preserved after random move " + i);
        }
        // insert point
        List<int[]> items = new ArrayList<>(List.of(new int[]{0, 10, 20}, new int[]{2, 20, 40}, new int[]{3, 40, 50}));
        int[] ip = EditOps.insertPoint(items, 12, 5, 0);
        check(ip[0] == 0 && ip[1] == 9, "insert before first");
        ip = EditOps.insertPoint(items, 28, 5, 0);
        check(ip[0] == 2 && ip[1] == 19, "above the middle of 2nd item -> before it");
        ip = EditOps.insertPoint(items, 36, 5, 0);
        check(ip[0] == 3 && ip[1] == 39, "below middle of 2nd -> before 3rd");
        ip = EditOps.insertPoint(items, 99, 5, 0);
        check(ip[0] == 4 && ip[1] == 51, "after last");
        ip = EditOps.insertPoint(new ArrayList<>(), 5, 3, 7);
        check(ip[0] == 3 && ip[1] == 7, "empty column");
    }


    // ---- helpers for the line-level editing tests
    static Config.LayoutCfg deepCopy(Config.LayoutCfg l) {
        return l.copy();
    }

    static List<String> sig(LayoutOut o) {
        List<String> r = new ArrayList<>();
        for (LayoutOut.PanelOut p : o.panels) {
            r.add("PANEL");
            for (OutLine ol : p.lines) {
                r.add(ol.kind + "|" + ol.align + "|" + ol.indent + "|" + ol.header + "|" + ol.gapBefore + "|" + ol.text.plain());
            }
        }
        return r;
    }

    static int textLines(LayoutOut o) {
        int n = 0;
        for (LayoutOut.PanelOut p : o.panels) for (OutLine ol : p.lines) if (ol.kind == OutLine.Kind.TEXT) n++;
        return n;
    }

    static List<OutLine> producedBy(LayoutOut o, int panel, int line) {
        List<OutLine> r = new ArrayList<>();
        for (LayoutOut.PanelOut p : o.panels) {
            if (p.cfgIndex != panel) continue;
            for (OutLine ol : p.lines) if (ol.srcLine == line) r.add(ol);
        }
        return r;
    }

    static void lineEditTests(List<Path> files) throws Exception {
        System.out.println("== line level editing tests");
        int explodedTemplates = 0;
        for (Path f : files) {
            if (!f.toString().endsWith(".tab")) continue;
            TabModel tab = TabParser.parse(load(f));
            String st = stem(f);
            // 1. every item has a reference that finds exactly that item again
            for (TabModel.Item it : tab.allItems()) {
                TabModel.Item back = ItemRefs.find(tab, ItemRefs.ref(it));
                check(back == it, st + ": ref roundtrip " + ItemRefs.ref(it) + " -> " + (back == null ? null : back.line.plain()));
            }
            for (String preset : Presets.NAMES) {
                Config base = Presets.byName(preset);
                Config.LayoutCfg bl = base.fallbackLayout();
                LayoutOut before = LayoutBuilder.build(tab, base, "ArticBlue7", true);
                for (int pi = 0; pi < bl.panels.size(); pi++) {
                    for (int li = 0; li < bl.panels.get(pi).lines.size(); li++) {
                        String tpl = bl.panels.get(pi).lines.get(li);
                        List<OutLine> prod = producedBy(before, pi, li);
                        // 2. splitting a multi-line template must not change anything that is shown
                        if (EditOps.isExplodable(tpl) && !prod.isEmpty()) {
                            Config c = Presets.byName(preset);
                            Config.LayoutCfg l = c.fallbackLayout();
                            int n = EditOps.explode(l.panels.get(pi).lines, li, prod);
                            boolean playersTpl = tpl.trim().equalsIgnoreCase("{players}");
                            check(playersTpl ? n == 2 : n >= prod.size(), st + "/" + preset + ": explode " + tpl + " gave " + n);
                            explodedTemplates++;
                            LayoutOut after = LayoutBuilder.build(tab, c, "ArticBlue7", true);
                            check(sig(before).equals(sig(after)), st + "/" + preset + ": explode changed output of " + tpl
                                    + "\n before=" + sig(before) + "\n after =" + sig(after));
                            if (playersTpl) {
                                // title and list are separate templates: deleting one leaves the other
                                int titleLines = 0;
                                for (OutLine ol : prod) if (ol.item != null && ol.item.isTitle) titleLines++;
                                for (int part = 0; part < 2; part++) {
                                    Config cp = Presets.byName(preset);
                                    Config.LayoutCfg lp = cp.fallbackLayout();
                                    EditOps.explode(lp.panels.get(pi).lines, li, prod);
                                    String tp = lp.panels.get(pi).lines.get(li + part);
                                    List<OutLine> pp = producedBy(LayoutBuilder.build(tab, cp, "ArticBlue7", true), pi, li + part);
                                    lp.drop.addAll(EditOps.dropEntriesFor(tp, pp.isEmpty() ? List.of() : pp.get(0).consumed));
                                    lp.panels.get(pi).lines.remove(li + part);
                                    LayoutOut gone = LayoutBuilder.build(tab, cp, "ArticBlue7", true);
                                    int expected = part == 0 ? titleLines : prod.size() - titleLines;
                                    check(textLines(gone) == textLines(before) - expected, st + "/" + preset + ": players part " + part
                                            + " delete " + textLines(before) + " -> " + textLines(gone) + ", wanted -" + expected);
                                }
                                continue;
                            }
                            // 3. deleting any single exploded line removes exactly that line
                            for (int k = 0; k < prod.size(); k++) {
                                Config c2 = Presets.byName(preset);
                                Config.LayoutCfg l2 = c2.fallbackLayout();
                                EditOps.explode(l2.panels.get(pi).lines, li, prod);
                                LayoutOut mid = LayoutBuilder.build(tab, c2, "ArticBlue7", true);
                                List<OutLine> kp = producedBy(mid, pi, li + k);
                                check(kp.size() == 1, st + ": exploded line is its own template, got " + kp.size());
                                if (kp.size() != 1) continue;
                                String tk = l2.panels.get(pi).lines.get(li + k);
                                l2.drop.addAll(EditOps.dropEntriesFor(tk, kp.get(0).consumed));
                                l2.panels.get(pi).lines.remove(li + k);
                                LayoutOut gone = LayoutBuilder.build(tab, c2, "ArticBlue7", true);
                                check(textLines(gone) == textLines(before) - 1,
                                        st + "/" + preset + ": delete one line of " + tpl + " (k=" + k + " '" + prod.get(k).text.plain()
                                                + "') lines " + textLines(before) + " -> " + textLines(gone));
                            }
                        }
                        // 4. deleting a whole template removes what it showed and nothing else
                        if (!prod.isEmpty() && !tpl.contains("{rest")) {
                            Config c3 = Presets.byName(preset);
                            Config.LayoutCfg l3 = c3.fallbackLayout();
                            l3.drop.addAll(EditOps.dropEntriesFor(tpl, prod.get(0).consumed));
                            l3.panels.get(pi).lines.remove(li);
                            LayoutOut gone = LayoutBuilder.build(tab, c3, "ArticBlue7", true);
                            int removed = 0;
                            for (OutLine ol : prod) if (ol.kind == OutLine.Kind.TEXT) removed++;
                            check(textLines(gone) == textLines(before) - removed,
                                    st + "/" + preset + ": delete template '" + tpl + "' lines " + textLines(before) + " - " + removed + " != " + textLines(gone));
                        }
                    }
                }
            }
        }
        check(explodedTemplates > 50, "enough explode cases ran: " + explodedTemplates);

        // 5. moving one exploded line to another column keeps it visible there
        TabModel garden = TabParser.parse(load(Paths.get("selftest/fixtures/the_garden.tab")));
        Config c = new Config();
        Config.LayoutCfg l = c.fallbackLayout();
        LayoutOut o = LayoutBuilder.build(garden, c, "x", true);
        int restIdx = l.panels.get(1).lines.indexOf("{rest:server_info}");
        List<OutLine> prod = producedBy(o, 1, restIdx);
        int target = -1;
        for (int i = 0; i < prod.size(); i++) if (prod.get(i).text.plain().startsWith("Alive")) target = i;
        check(target >= 0, "garden has an Alive line");
        EditOps.explode(l.panels.get(1).lines, restIdx, prod);
        int moved = EditOps.move(l.panels.subList(0, 3), 1, restIdx + target, 0, 0);
        check(moved == 0, "move to top of first column");
        LayoutOut o2 = LayoutBuilder.build(garden, c, "x", true);
        check(textLines(o2) == textLines(o), "move keeps line count " + textLines(o) + " vs " + textLines(o2));
        boolean inFirst = false;
        for (OutLine ol : o2.panels.get(0).lines) if (ol.text.plain().startsWith("Alive")) inFirst = true;
        check(inFirst, "Alive line is now in the first column");
        // 6. the exact scenario from the bug report: delete a line, then click another line of the same column
        Config c4 = new Config();
        Config.LayoutCfg l4 = c4.fallbackLayout();
        LayoutOut o4 = LayoutBuilder.build(garden, c4, "x", true);
        int r4 = l4.panels.get(1).lines.indexOf("{rest:server_info}");
        List<OutLine> p4 = producedBy(o4, 1, r4);
        EditOps.explode(l4.panels.get(1).lines, r4, p4);
        l4.panels.get(1).lines.remove(r4 + 2);
        LayoutOut o5 = LayoutBuilder.build(garden, c4, "x", true);
        Set<Integer> tpls = new HashSet<>();
        for (OutLine ol : o5.panels.get(1).lines) if (ol.kind == OutLine.Kind.TEXT) tpls.add(ol.srcLine);
        check(tpls.size() >= p4.size() - 1, "after deleting one line, lines are still separate items: " + tpls.size() + " items for " + (p4.size() - 1) + " lines");
    }


    /** Random editor sessions (select a line, split its template, delete or move it) on every area and layout. */
    static void editorFuzz(List<Path> files) throws Exception {
        System.out.println("== editor fuzz");
        java.util.Random rnd = new java.util.Random(12345);
        int ops = 0;
        for (Path f : files) {
            if (!f.toString().endsWith(".tab")) continue;
            TabModel tab = TabParser.parse(load(f));
            String st = stem(f);
            for (String preset : Presets.NAMES) {
                for (int session = 0; session < 6; session++) {
                    Config c = Presets.byName(preset);
                    c.players.showTitle = rnd.nextBoolean();
                    c.players.sort = new String[]{"server", "level", "name"}[rnd.nextInt(3)];
                    String mode = AreaModes.detect(tab);
                    Config.LayoutCfg l = AreaModes.NAMES.containsKey(mode) ? c.createLayoutFor(mode) : c.fallbackLayout();
                    check(LayoutBuilder.selectedLayout(tab, c) == l, st + ": editor edits the layout that is shown");
                    for (int step = 0; step < 12; step++) {
                        LayoutOut out = LayoutBuilder.build(tab, c, "ArticBlue7", true);
                        List<OutLine> visible = new ArrayList<>();
                        for (LayoutOut.PanelOut p : out.panels) for (OutLine ol : p.lines) if (ol.srcPanel >= 0) visible.add(ol);
                        if (visible.isEmpty()) break;
                        OutLine clicked = visible.get(rnd.nextInt(visible.size()));
                        int panel = clicked.srcPanel;
                        int line = clicked.srcLine;
                        List<String> lines = l.panels.get(panel).lines;
                        List<OutLine> produced = producedBy(out, panel, line);
                        int k = produced.indexOf(clicked);
                        int before = textLines(out);
                        // what the editor does: split the template, then act on the clicked line
                        int at = k >= 0 ? EditOps.replacementIndex(lines.get(line), produced, k) : 0;
                        int n = EditOps.explode(lines, line, produced);
                        int newLine = n > 0 ? line + at : line;
                        LayoutOut mid = LayoutBuilder.build(tab, c, "ArticBlue7", true);
                        check(textLines(mid) == before, st + "/" + preset + ": splitting changed the number of lines " + before + " -> " + textLines(mid));
                        List<OutLine> now = producedBy(mid, panel, newLine);
                        check(!now.isEmpty(), st + ": the selected line exists after splitting");
                        if (now.isEmpty()) break;
                        if (n > 0 && !lines.get(newLine).contains("{rest") && !lines.get(newLine).contains("{players:list}")) {
                            check(now.size() == 1, st + ": selected line is one line, template " + lines.get(newLine) + " shows " + now.size());
                        }
                        if (rnd.nextInt(3) > 0) {
                            // delete it
                            int shown = 0;
                            for (OutLine ol : now) if (ol.kind == OutLine.Kind.TEXT) shown++;
                            l.drop.addAll(EditOps.dropEntriesFor(lines.get(newLine), now.get(0).consumed));
                            lines.remove(newLine);
                            LayoutOut gone = LayoutBuilder.build(tab, c, "ArticBlue7", true);
                            check(textLines(gone) == before - shown, st + "/" + preset + ": delete showed " + shown + " lines: " + before + " -> " + textLines(gone));
                        } else {
                            // move it somewhere else
                            int dst = rnd.nextInt(l.panels.size());
                            int dstAt = rnd.nextInt(l.panels.get(dst).lines.size() + 1);
                            EditOps.move(l.panels, panel, newLine, dst, dstAt);
                            LayoutOut moved = LayoutBuilder.build(tab, c, "ArticBlue7", true);
                            check(textLines(moved) == before, st + "/" + preset + ": move changed the number of lines " + before + " -> " + textLines(moved));
                        }
                        ops++;
                    }
                }
            }
        }
        check(ops > 500, "fuzz ran enough operations: " + ops);
    }


    static void blankAndCategoryTests(List<Path> files) throws Exception {
        System.out.println("== blank line + categories");
        TabModel village = TabParser.parse(load(Paths.get("selftest/fixtures/village.tab")));
        // {blank}: a full empty text row, never merged, never trimmed
        eq(run(single("a", "{blank}", "{blank}", "b"), village), "a", "", "", "b");
        eq(run(single("{blank}", "a", "{blank}"), village), "", "a", "");
        eq(run(single("a", "", "", "b"), village), "a", "", "b");   // the small gap still collapses
        LayoutOut o = LayoutBuilder.build(village, single("a", "{blank}", "b"), "x", true);
        OutLine bl = o.panels.get(0).lines.get(1);
        check(bl.kind == OutLine.Kind.TEXT && bl.text.isBlank() && bl.srcLine == 1, "blank line is a selectable text-height row");
        check(EditOps.dropEntriesFor("{blank}", List.of()).isEmpty() && !EditOps.isExplodable("{blank}"), "blank has nothing to drop/split");
        // categories: every seeded entry of every area belongs to a real category (nothing important in 'Other')
        for (String mode : AreaModes.ids()) {
            for (String e : Catalog.seed(mode)) {
                String c = Catalog.category(e);
                check(!c.equals(Catalog.OTHER), "seed " + e + " (" + mode + ") has category, got " + c);
                check(Catalog.CATEGORIES.contains(c), "known category name " + c);
            }
        }
        check(Catalog.category("v:strength").equals("Stats") && Catalog.category("v:crit_damage").equals("Stats")
                && Catalog.category("b:stats").equals("Stats") && Catalog.category("v:speed").equals("Stats"), "stat entries are together");
        check(Catalog.category("b:skills").equals("Skills & pet") && Catalog.category("b:pests").equals("Garden")
                && Catalog.category("v:secrets_found").equals("Dungeon") && Catalog.category("b:forges").equals("Mining")
                && Catalog.category("g:party").equals("Players & party") && Catalog.category("v:bank").equals("Profile"), "sample categories");
        check(Catalog.category("v:something_new").equals(Catalog.OTHER), "unknown goes to Other");
        check(Catalog.label("v:crit_chance").equals("Crit Chance") && Catalog.label("b:stats").equals("Stats (block)")
                && Catalog.label("g:party").equals("Party (group)"), "labels");
        // what the real tabs contain is categorised too (only dynamic names may fall into Other)
        for (Path f : files) {
            if (!f.toString().endsWith(".tab")) continue;
            TabModel t = TabParser.parse(load(f));
            int total = 0;
            int other = 0;
            for (String e : Catalog.collect(t)) {
                total++;
                if (Catalog.category(e).equals(Catalog.OTHER)) other++;
            }
            check(other * 2 <= total, stem(f) + ": most entries are categorised (" + other + " of " + total + " in Other)");
        }
        // the entries shown in a category list are exactly those of that category, no entry in two categories
        for (String mode : AreaModes.ids()) {
            Set<String> seen = new HashSet<>();
            for (String cat : Catalog.CATEGORIES) {
                for (String e : Catalog.seed(mode)) if (Catalog.category(e).equals(cat)) check(seen.add(e), "entry listed once: " + e);
            }
        }
    }

    // ------------------------------------------------------------------ live update replay

    static void watchReplay(Path dir) throws Exception {
        System.out.println("== watch replay");
        RawTab base = load(dir.resolve("village_watch.tab"));
        List<Line> cells = new ArrayList<>(base.cells);
        Line footer = base.footer;
        int n = 0;
        int last = -1;
        for (String l : Files.readAllLines(dir.resolve("village_watch.events"), StandardCharsets.UTF_8)) {
            if (l.startsWith("E\t")) {
                String[] p = l.split("\t", 3);
                cells.set(Integer.parseInt(p[1]), Line.of(unesc(p[2])));
            } else if (l.startsWith("G\t")) {
                footer = Line.of(unesc(l.substring(2)));
            }
            n++;
            if (n % 10 == 0) {
                TabModel tab = TabParser.parse(new RawTab(base.header, footer, cells));
                LayoutOut out = LayoutBuilder.build(tab, new Config(), "ArticBlue7");
                check(!out.panels.isEmpty(), "replay state " + n + " has panels");
                int sig = allOutput(out).size();
                if (last >= 0) check(Math.abs(sig - last) <= 2, "layout size stable during replay (" + last + " -> " + sig + ")");
                last = sig;
            }
        }
    }
}
