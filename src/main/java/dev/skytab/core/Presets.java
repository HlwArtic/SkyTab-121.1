package dev.skytab.core;

import java.util.ArrayList;
import java.util.List;

/** Built-in layouts / presets. */
public final class Presets {
    private Presets() {
    }

    public static final List<String> NAMES = List.of("default", "compact", "minimal");

    public static Config.LayoutCfg defaultLayout() {
        Config.LayoutCfg l = new Config.LayoutCfg();
        l.name = "default";
        l.drop = new ArrayList<>(List.of("election", "pet_sitter", "active_effects"));
        l.panels.add(new Config.PanelCfg("players", 0,
                "{players}",
                "",
                "{group:island}",
                "{group:party}",
                "",
                "{group:player_stats}"));
        l.panels.add(new Config.PanelCfg("area", 0,
                "&b&l{area.plain}",
                "&7Server &f{server.plain}{? &8\u2022 &7Gems &a{gems.plain}?}",
                "{rest:server_info}"));
        l.panels.add(new Config.PanelCfg("you", 0,
                "&e&l{profile.plain}{? &r{sb_level}?}",
                "&6Bank &f{bank.plain}{? &8\u2022 &6Interest &f{interest.plain}?}",
                "&eMayor &a{current_mayor.plain}",
                "{block:skills}",
                "&e&lPet &r{inline:pet}",
                "{block:stats}",
                "{rest:account_info}",
                "{rest}"));
        return l;
    }

    public static Config.LayoutCfg compactLayout() {
        Config.LayoutCfg l = new Config.LayoutCfg();
        l.name = "compact";
        l.drop = new ArrayList<>(List.of("election", "pet_sitter", "active_effects"));
        l.panels.add(new Config.PanelCfg("players", 0,
                "{players}",
                "",
                "{group:island}",
                "{group:party}",
                "",
                "{group:player_stats}"));
        l.panels.add(new Config.PanelCfg("info", 0,
                "&b&l{area.plain} &8\u2022 &7{server.plain}{? &8\u2022 &a{gems.plain} &7gems?}",
                "&e&l{profile.plain}{? &r{sb_level}?}",
                "&6Bank &f{bank.plain}{? &8\u2022 &6Interest &f{interest.plain}?}",
                "&eMayor &a{current_mayor.plain}",
                "&e&lSkills &r{inline:skills}",
                "&e&lPet &r{inline:pet}",
                "{block:stats}",
                "{rest:server_info}",
                "{rest:account_info}",
                "{rest}"));
        return l;
    }

    public static Config.LayoutCfg minimalLayout() {
        Config.LayoutCfg l = new Config.LayoutCfg();
        l.name = "minimal";
        l.drop = new ArrayList<>(List.of("election", "pet_sitter", "active_effects"));
        l.panels.add(new Config.PanelCfg("players", 0,
                "{players}",
                "{group:party}",
                "{group:player_stats}"));
        l.panels.add(new Config.PanelCfg("info", 0,
                "&b&l{area.plain} &8\u2022 &7{server.plain}",
                "{block:stats}",
                "{rest:server_info}"));
        return l;
    }

    /** Panels/drop list of a named preset layout. */
    public static Config.LayoutCfg layoutByName(String name) {
        switch (name == null ? "" : name.toLowerCase(java.util.Locale.ROOT)) {
            case "compact":
                return compactLayout();
            case "minimal":
                return minimalLayout();
            default:
                return defaultLayout();
        }
    }

    /** A fresh config using the named preset; unknown names give the default. Keeps nothing from the old config. */
    public static Config byName(String name) {
        Config c = new Config();
        c.layouts = new ArrayList<>();
        switch (name == null ? "" : name.toLowerCase(java.util.Locale.ROOT)) {
            case "compact" -> {
                c.layouts.add(compactLayout());
                c.style.padding = 4;
                c.style.panelGap = 10;
            }
            case "minimal" -> {
                c.layouts.add(minimalLayout());
                c.footer.enabled = false;
                c.style.padding = 4;
                c.style.panelGap = 10;
                c.players.stripIcons = true;
            }
            default -> c.layouts.add(defaultLayout());
        }
        return c;
    }
}
