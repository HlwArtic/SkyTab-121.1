package dev.skytab.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Groups of Skyblock areas that can have their own tab layout (Private Island, Hub, Crimson Isle, ...).
 * Detection uses the server id shown in the tab ("sbdung-7" -> dungeon) with the area name as a fallback.
 */
public final class AreaModes {
    private AreaModes() {
    }

    public static final String ISLAND = "island";
    public static final String HUB = "hub";
    public static final String CRIMSON = "crimson_isle";
    public static final String DUNGEON = "dungeon";
    public static final String GARDEN = "garden";
    public static final String DWARVEN = "dwarven_mines";
    public static final String HOLLOWS = "crystal_hollows";
    public static final String OTHER = "other";

    /** id -> display name, in menu order. */
    public static final Map<String, String> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put(ISLAND, "Private Island");
        NAMES.put(HUB, "Hub");
        NAMES.put(CRIMSON, "Crimson Isle");
        NAMES.put(DUNGEON, "Dungeons");
        NAMES.put(GARDEN, "The Garden");
        NAMES.put(DWARVEN, "Dwarven Mines");
        NAMES.put(HOLLOWS, "Crystal Hollows");
    }

    public static List<String> ids() {
        return new ArrayList<>(NAMES.keySet());
    }

    public static String displayName(String mode) {
        String n = NAMES.get(mode);
        return n == null ? "Other areas" : n;
    }

    private static final Map<String, String> SERVER_PREFIX = new LinkedHashMap<>();
    private static final Map<String, String> AREA_NAME = new LinkedHashMap<>();

    static {
        SERVER_PREFIX.put("sbi", ISLAND);
        SERVER_PREFIX.put("skyblock", HUB);
        SERVER_PREFIX.put("sboris", CRIMSON);
        SERVER_PREFIX.put("sbcris", CRIMSON);
        SERVER_PREFIX.put("sbdung", DUNGEON);
        SERVER_PREFIX.put("sbg", GARDEN);
        SERVER_PREFIX.put("sbm", DWARVEN);
        SERVER_PREFIX.put("sbch", HOLLOWS);

        for (String a : new String[]{"private island"}) AREA_NAME.put(Keys.norm(a), ISLAND);
        for (String a : new String[]{"hub", "village", "farm", "coal mine", "forest", "graveyard", "ruins", "wilderness",
                "high level", "fishing hut", "bazaar alley", "flower house", "library", "tavern", "colosseum",
                "mountain", "builder's house", "farmhouse", "artist's abode", "community center", "auction house"}) {
            AREA_NAME.put(Keys.norm(a), HUB);
        }
        for (String a : new String[]{"crimson isle", "stronghold", "dragontail", "scarleton", "cathedral", "mage outpost",
                "barbarian outpost", "blazing volcano", "burning desert", "dojo", "mystic marsh", "forgotten skull",
                "smoldering tomb", "odger's hut", "dragontail townsquare", "belly of the beast", "minion shop",
                "ruins of ashfang", "kuudra's hollow", "matriarch's lair", "aura's lair"}) {
            AREA_NAME.put(Keys.norm(a), CRIMSON);
        }
        for (String a : new String[]{"dungeon", "dungeons", "catacombs"}) AREA_NAME.put(Keys.norm(a), DUNGEON);
        for (String a : new String[]{"the garden", "garden"}) AREA_NAME.put(Keys.norm(a), GARDEN);
        for (String a : new String[]{"dwarven village", "dwarven mines", "gates to the mines", "royal palace", "the forge",
                "great ice wall", "the mist", "palace bridge", "aristocrat passage", "hanging court", "cliffside veins",
                "rampart's quarry", "far reserve", "upper mines", "royal mines", "goblin burrows", "lava springs",
                "glacite walker lair"}) {
            AREA_NAME.put(Keys.norm(a), DWARVEN);
        }
        for (String a : new String[]{"crystal hollows", "jungle", "goblin holdout", "mithril deposits", "precursor remnants",
                "magma fields", "crystal nucleus", "dragon's lair", "khazad-dum", "fairy grotto", "jungle temple",
                "goblin queen's den", "lost precursor city", "mines of divan", "dragon's lair"}) {
            AREA_NAME.put(Keys.norm(a), HOLLOWS);
        }
    }

    /** Mode id for a parsed tab; {@link #OTHER} when unknown. */
    public static String detect(TabModel tab) {
        TabModel.Var server = tab.vars.get("server");
        if (server != null) {
            String s = server.value.plain().trim().toLowerCase(Locale.ROOT);
            int dash = s.indexOf('-');
            String prefix = dash > 0 ? s.substring(0, dash) : s;
            String m = SERVER_PREFIX.get(prefix);
            if (m != null) return m;
        }
        String m = AREA_NAME.get(tab.areaKey);
        return m != null ? m : OTHER;
    }
}
