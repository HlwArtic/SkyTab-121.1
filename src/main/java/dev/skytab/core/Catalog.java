package dev.skytab.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The things a tab offers that the user can place or hide, as prefixed keys:
 * "g:party" (group), "b:skills" (block), "v:strength" (label: value line).
 */
public final class Catalog {
    private Catalog() {
    }

    public static List<String> collect(TabModel tab) {
        Set<String> groups = new LinkedHashSet<>();
        Set<String> blocks = new LinkedHashSet<>();
        Set<String> values = new LinkedHashSet<>();
        List<TabModel.Group> all = new ArrayList<>(tab.groups);
        if (tab.footer != null) all.add(tab.footer);
        for (TabModel.Group g : all) {
            boolean listLike = g.key.equals("players") || g.key.equals("island") || g.key.equals("party");
            if (!g.key.isEmpty() && !g.key.equals("main") && !g.key.equals("server_info")
                    && !g.key.equals("account_info") && !g.key.equals("footer")) {
                groups.add("g:" + g.key);
            }
            for (TabModel.Block b : g.blocks) {
                if (b.header != null && !b.key.isEmpty() && !b.header.ad) blocks.add("b:" + b.key);
                if (b.header != null && b.header.value != null && !b.key.isEmpty()) values.add("v:" + b.key);
                if (listLike) continue;
                for (TabModel.Item it : b.items) {
                    if (it.ad || it.key.isEmpty() || it.value == null) continue;
                    values.add("v:" + it.key);
                }
            }
        }
        LinkedHashSet<String> out = new LinkedHashSet<>(groups);
        out.addAll(blocks);
        out.addAll(values);
        return new ArrayList<>(out);
    }


    private static final List<String> COMMON = List.of(
            "b:area", "b:skills", "b:pet", "b:stats", "b:profile", "b:election", "b:event", "b:cookie_buff", "b:active_effects",
            "v:area", "v:server", "v:gems", "v:mining", "v:combat", "v:farming", "v:speed", "v:strength", "v:crit_chance",
            "v:crit_damage", "v:attack_speed", "v:profile", "v:sb_level", "v:pet_sitter", "v:interest", "v:bank",
            "v:current_mayor", "v:event", "v:starts_in", "v:effects");

    /** Entries known to exist in an area type even before the player has visited it (from real tab dumps). */
    public static List<String> seed(String mode) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (!AreaModes.DUNGEON.equals(mode) && !AreaModes.ISLAND.equals(mode)) out.add("g:players");
        out.addAll(COMMON);
        switch (mode == null ? "" : mode) {
            case AreaModes.ISLAND -> out.addAll(List.of("g:island", "b:minions", "v:minions", "v:enchanting_wisdom"));
            case AreaModes.CRIMSON -> out.add("v:volcano");
            case AreaModes.DUNGEON -> out.addAll(List.of("g:party", "g:player_stats", "b:downed", "b:deaths", "b:discoveries",
                    "b:dungeon", "b:dungeon_buffs", "v:time", "v:revive", "v:damage_dealt", "v:healing_done", "v:milestone",
                    "v:secrets_found", "v:crypts", "v:dungeon", "v:opened_rooms", "v:completed_rooms"));
            case AreaModes.GARDEN -> out.addAll(List.of("b:pests", "b:visitors", "b:composter", "b:crop_milestone",
                    "b:farming_contest", "v:alive", "v:plots", "v:spray", "v:repellent", "v:bonus", "v:cooldown",
                    "v:next_visitor", "v:organic_matter", "v:machine_fuel", "v:time_left", "v:compost",
                    "v:bonus_pest_chance", "v:farming_fortune", "v:wheat_fortune"));
            case AreaModes.DWARVEN -> out.addAll(List.of("b:powders", "b:commissions", "b:forges", "v:mithril_powder",
                    "v:gemstone_powder", "v:mining_spread", "v:mining_speed", "v:mining_fortune"));
            case AreaModes.HOLLOWS -> out.addAll(List.of("b:powders", "b:commissions", "b:crystals", "v:mithril_powder",
                    "v:gemstone_powder", "v:mining_spread", "v:mining_speed", "v:mining_fortune", "v:gemstone_fortune",
                    "v:pristine", "v:jade", "v:sapphire", "v:topaz", "v:amethyst", "v:amber"));
            default -> out.addAll(List.of("v:fishing_speed", "v:sea_creature_chance"));
        }
        return new ArrayList<>(out);
    }

    /** "g:party" -> "party" */
    public static String key(String entry) {
        int c = entry.indexOf(':');
        return c < 0 ? entry : entry.substring(c + 1);
    }

    /** "b" / "g" / "v" */
    public static char kind(String entry) {
        return entry.length() > 1 && entry.charAt(1) == ':' ? entry.charAt(0) : 'v';
    }

    /** "crit_chance" -> "Crit Chance" */
    public static String pretty(String key) {
        StringBuilder sb = new StringBuilder();
        for (String part : key.split("_")) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1).toLowerCase(java.util.Locale.ROOT));
        }
        return sb.toString();
    }

    /** Template line that shows the entry. */
    public static String template(String entry) {
        String k = key(entry);
        switch (kind(entry)) {
            case 'g':
                return k.equals("players") ? "{players}" : "{group:" + k + "}";
            case 'b':
                return "{block:" + k + "}";
            default:
                return "&7" + pretty(k) + " &r{" + k + "}";
        }
    }

    // ------------------------------------------------------------------ categories for the "Add to tab" list

    /** Category names in menu order ("Other" is always last). */
    public static final List<String> CATEGORIES = List.of("Area & server", "Players & party", "Profile", "Mayor & events",
            "Stats", "Skills & pet", "Mining", "Garden", "Dungeon", "Island");

    public static final String OTHER = "Other";

    private static final java.util.Map<String, String> CATEGORY_OF = new java.util.HashMap<>();

    private static void cat(String category, String... keys) {
        for (String k : keys) CATEGORY_OF.put(k, category);
    }

    static {
        cat("Area & server", "area", "server", "gems", "volcano");
        cat("Players & party", "players", "party", "island", "player_stats");
        cat("Profile", "profile", "sb_level", "bank", "interest", "pet_sitter", "cookie_buff", "active_effects", "effects");
        cat("Mayor & events", "election", "current_mayor", "event", "starts_in", "ends_in");
        cat("Stats", "stats", "speed", "strength", "crit_chance", "crit_damage", "attack_speed", "ferocity", "health",
                "defense", "intelligence", "magic_find", "fishing_speed", "sea_creature_chance", "enchanting_wisdom");
        cat("Skills & pet", "skills", "pet", "mining", "combat", "farming", "foraging", "fishing", "enchanting", "alchemy",
                "taming", "carpentry", "runecrafting", "social", "mining_level", "combat_level", "farming_level");
        cat("Mining", "powders", "commissions", "forges", "crystals", "mithril_powder", "gemstone_powder", "mining_spread",
                "mining_speed", "mining_fortune", "gemstone_fortune", "pristine", "jade", "sapphire", "topaz", "amethyst", "amber");
        cat("Garden", "pests", "visitors", "composter", "crop_milestone", "farming_contest", "alive", "plots", "spray",
                "repellent", "bonus", "cooldown", "next_visitor", "organic_matter", "machine_fuel", "time_left", "compost",
                "bonus_pest_chance", "farming_fortune", "wheat_fortune");
        cat("Dungeon", "downed", "deaths", "discoveries", "dungeon", "dungeon_buffs", "time", "revive", "damage_dealt",
                "healing_done", "milestone", "secrets_found", "crypts", "opened_rooms", "completed_rooms");
        cat("Island", "minions");
    }

    /** Category of an entry such as "v:crit_chance" ("Stats"), or {@link #OTHER}. */
    public static String category(String entry) {
        String c = CATEGORY_OF.get(key(entry));
        return c == null ? OTHER : c;
    }

    /** Menu label: values by name, blocks and groups marked. */
    public static String label(String entry) {
        String n = pretty(key(entry));
        switch (kind(entry)) {
            case 'b':
                return n + " (block)";
            case 'g':
                return n + " (group)";
            default:
                return n;
        }
    }
}
