package dev.skytab.client;

import dev.skytab.client.SkyTabScreen.OptionFactory;
import dev.skytab.core.Catalog;
import dev.skytab.core.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** The settings pages. Kept deliberately small; every option has a hover tooltip. */
public final class SkyTabMenus {
    private SkyTabMenus() {
    }

    private static final int[] OPACITY = {0, 20, 40, 60, 70, 78, 90, 100};
    private static final int[] SCALE = {50, 60, 70, 80, 90, 100, 110, 125, 150};
    private static final String[] SORTS = {"server", "level", "name"};

    // ------------------------------------------------------------------ option helpers (all take a tooltip)

    private static void open(Screen s) {
        MinecraftClient.getInstance().setScreen(s);
    }

    private static Config cfg() {
        return SkyTabMod.config();
    }

    private static Text label(String name, String value) {
        return Text.literal(name + ": " + value);
    }

    private static ButtonWidget make(int x, int y, int w, Text text, String tip, ButtonWidget.PressAction action) {
        ButtonWidget b = ButtonWidget.builder(text, action).dimensions(x, y, w, 20).build();
        if (tip != null && !tip.isEmpty()) b.setTooltip(Tooltip.of(Text.literal(tip)));
        return b;
    }

    private static OptionFactory nav(String name, String tip, Supplier<Screen> target) {
        return (x, y, w) -> make(x, y, w, Text.literal(name), tip, b -> open(target.get()));
    }

    private static OptionFactory action(String name, String tip, Runnable run) {
        return (x, y, w) -> make(x, y, w, Text.literal(name), tip, b -> run.run());
    }

    private static OptionFactory toggle(String name, String tip, BooleanSupplier get, Consumer<Boolean> set) {
        return (x, y, w) -> make(x, y, w, label(name, get.getAsBoolean() ? "ON" : "OFF"), tip, b -> {
            set.accept(!get.getAsBoolean());
            b.setMessage(label(name, get.getAsBoolean() ? "ON" : "OFF"));
            SkyTabMod.changed();
        });
    }

    private static OptionFactory stringCycle(String name, String tip, Supplier<String> get, String[] values, Consumer<String> set) {
        return (x, y, w) -> make(x, y, w, label(name, get.get()), tip, b -> {
            int i = 0;
            for (int k = 0; k < values.length; k++) if (values[k].equalsIgnoreCase(get.get())) i = k;
            set.accept(values[(i + 1) % values.length]);
            b.setMessage(label(name, get.get()));
            SkyTabMod.changed();
        });
    }

    private static OptionFactory intCycle(String name, String tip, IntSupplier get, int[] steps, String suffix, IntConsumer set) {
        return (x, y, w) -> make(x, y, w, label(name, get.getAsInt() + suffix), tip, b -> {
            int cur = get.getAsInt();
            int next = steps[0];
            for (int s : steps) {
                if (s > cur) {
                    next = s;
                    break;
                }
            }
            set.accept(next);
            b.setMessage(label(name, get.getAsInt() + suffix));
            SkyTabMod.changed();
        });
    }

    // ------------------------------------------------------------------ main menu

    public static SkyTabScreen main(Screen parent) {
        return new SkyTabScreen(parent, "SkyTab", "", self -> {
            List<OptionFactory> o = new ArrayList<>();
            o.add(nav("Edit tab >", "Edit the tab of the area you are in, live: drag lines to move them, add or delete lines. Each area keeps its own layout.",
                    () -> new TabEditScreen(self)));
            o.add(toggle("Custom tab", "ON: SkyTab's tab list. OFF: the normal Minecraft tab list.",
                    () -> cfg().enabled, v -> cfg().enabled = v));
            o.add(nav("Players >", "How the player list looks.", () -> players(self)));
            o.add(nav("Appearance >", "Background, size and extras of the tab list.", () -> appearance(self)));
            return o;
        });
    }

    private static SkyTabScreen players(Screen parent) {
        return new SkyTabScreen(parent, "Players", "", self -> {
            List<OptionFactory> o = new ArrayList<>();
            o.add(toggle("Title", "Show the 'Players (n)' heading above the list.",
                    () -> cfg().players.showTitle, v -> cfg().players.showTitle = v));
            o.add(toggle("Highlight me", "Mark your own name with a lighter background.",
                    () -> cfg().players.highlightSelf, v -> cfg().players.highlightSelf = v));
            o.add(toggle("Hide rank icons", "Remove the small icon after each player name.",
                    () -> cfg().players.stripIcons, v -> cfg().players.stripIcons = v));
            o.add(stringCycle("Order", "server: as the server sends them. level: highest level first. name: A to Z.",
                    () -> cfg().players.sort, SORTS, v -> cfg().players.sort = v));
            return o;
        });
    }

    private static SkyTabScreen appearance(Screen parent) {
        return new SkyTabScreen(parent, "Appearance", "", self -> {
            List<OptionFactory> o = new ArrayList<>();
            o.add(intCycle("Background", "How dark the tab background is. Click to step through the values.",
                    () -> Math.round(cfg().style.backgroundOpacity * 100), OPACITY, "%",
                    v -> cfg().style.backgroundOpacity = v / 100f));
            o.add(intCycle("Size", "Make the whole tab list bigger or smaller. Click to step through the values.",
                    () -> Math.round(cfg().style.scale * 100), SCALE, "%", v -> cfg().style.scale = v / 100f));
            o.add(toggle("Fit to screen", "Shrink the tab automatically when it would not fit on your screen.",
                    () -> cfg().style.autoFit, v -> cfg().style.autoFit = v));
            o.add(toggle("Separators", "Thin lines between the columns and above the footer.",
                    () -> cfg().style.separators, v -> cfg().style.separators = v));
            o.add(toggle("Text shadow", "Draw a shadow behind the text.",
                    () -> cfg().style.shadow, v -> cfg().style.shadow = v));
            o.add(toggle("Footer", "Show the bar at the bottom (effects, cookie buff ...).",
                    () -> cfg().footer.enabled, v -> cfg().footer.enabled = v));
            o.add(toggle("Hide shop advert", "Remove the 'Ranks, Boosters & MORE' advert from the footer.",
                    () -> cfg().footer.hideAd, v -> cfg().footer.hideAd = v));
            return o;
        });
    }

    // ------------------------------------------------------------------ add-line picker (used by the editor)

    /**
     * "Add to tab": a list of categories; each opens the options of that category. Picking one calls onPick and
     * returns to {@code root} (the editor).
     */
    public static SkyTabScreen picker(Screen root, String mode, Consumer<String> onPick) {
        return new SkyTabScreen(root, "Add to tab", "", self -> {
            List<OptionFactory> o = new ArrayList<>();
            o.add(nav("Spacing & text >", "Blank lines, gaps, dividers, your own text and 'everything else'.",
                    () -> spacing(self, root, onPick)));
            List<String> entries = SkyTabMod.knownEntries(mode);
            List<String> cats = new ArrayList<>(Catalog.CATEGORIES);
            cats.add(Catalog.OTHER);
            for (String cat : cats) {
                int count = 0;
                for (String e : entries) if (Catalog.category(e).equals(cat)) count++;
                if (count == 0) continue;
                o.add(nav(cat + " >", count + " things you can add: " + cat + ".", () -> category(self, root, cat, mode, onPick)));
            }
            return o;
        });
    }

    private static SkyTabScreen spacing(Screen parent, Screen root, Consumer<String> onPick) {
        return new SkyTabScreen(parent, "Spacing & text", "", self -> {
            List<OptionFactory> o = new ArrayList<>();
            o.add(add("Blank line", "{blank}", "A completely empty line, as tall as a text line. Nothing is shown in it.", onPick, root));
            o.add(add("Small gap", "", "A thin gap between two lines (smaller than a blank line).", onPick, root));
            o.add(add("Divider line", "---", "A thin horizontal line.", onPick, root));
            o.add(add("Custom text", "&7Your text", "Your own text; use Edit text afterwards. &a = colours.", onPick, root));
            o.add(add("Everything else", "{rest}", "Shows every line that is not placed anywhere else, so nothing gets lost.", onPick, root));
            return o;
        });
    }

    private static SkyTabScreen category(Screen parent, Screen root, String cat, String mode, Consumer<String> onPick) {
        return new SkyTabScreen(parent, cat, "", self -> {
            List<OptionFactory> o = new ArrayList<>();
            for (String entry : SkyTabMod.knownEntries(mode)) {
                if (!Catalog.category(entry).equals(cat)) continue;
                char kind = Catalog.kind(entry);
                String name = Catalog.pretty(Catalog.key(entry));
                String what = kind == 'g' ? "the whole group" : kind == 'b' ? "the whole block with its title" : "the value";
                o.add(add(Catalog.label(entry), Catalog.template(entry), "Adds " + what + " '" + name + "'.", onPick, root));
            }
            return o;
        });
    }

    private static OptionFactory add(String name, String template, String tip, Consumer<String> onPick, Screen back) {
        String shown = name.length() <= 26 ? name : name.substring(0, 25) + "\u2026";
        return (x, y, w) -> make(x, y, w, Text.literal(shown), tip, b -> {
            onPick.accept(template);
            open(back);
        });
    }
}
