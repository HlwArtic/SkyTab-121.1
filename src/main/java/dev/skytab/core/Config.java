package dev.skytab.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * User configuration (plain data, serialised to JSON by the client with Gson).
 * Every field has a default so older/partial config files keep working.
 */
public final class Config {
    public int configVersion = 1;
    public boolean enabled = true;
    /** The custom tab is only used when the tab header contains one of these (case-insensitive). */
    public List<String> serverMatch = new ArrayList<>(List.of("fakepixel"));
    public StyleCfg style = new StyleCfg();
    public PlayersCfg players = new PlayersCfg();
    public HeaderCfg header = new HeaderCfg();
    public FooterCfg footer = new FooterCfg();
    /** Keys (e.g. "bank", "pet_sitter", "forges") that are never shown anywhere. */
    public List<String> hide = new ArrayList<>();
    public List<LayoutCfg> layouts = new ArrayList<>(List.of(Presets.defaultLayout()));
    /** Lines/blocks seen per area type (offered in the layout editor); filled automatically while playing. */
    public java.util.Map<String, List<String>> seen = new java.util.LinkedHashMap<>();

    public static final class StyleCfg {
        public String backgroundColor = "#101010";
        public float backgroundOpacity = 0.78f;
        public boolean separators = true;
        public String separatorColor = "#55FFFFFF";
        public String selfHighlightColor = "#33FFFFFF";
        public float scale = 1.0f;
        public int top = 8;
        public int padding = 5;
        public int panelGap = 12;
        public int lineSpacing = 1;
        public boolean shadow = true;
        public int bodyIndent = 4;
        public int blockGap = 3;
        public String inlineSeparator = "&8 \u2022 ";
        /** Show section titles such as "Server Info" / "Account Info" when {rest} prints them. */
        public boolean showGroupTitles = false;
        public boolean autoFit = true;
        public float minScale = 0.4f;
    }

    public static final class PlayersCfg {
        public boolean showTitle = true;
        /** "server" (as sent), "level" (highest first) or "name". */
        public String sort = "server";
        public boolean highlightSelf = true;
        public boolean selfFirst = false;
        /** Remove the trailing rank icon glyph after the name. */
        public boolean stripIcons = false;
        /** Maximum players shown, 0 = all. */
        public int max = 0;
    }

    public static final class HeaderCfg {
        public boolean enabled = true;
        public List<String> lines = new ArrayList<>();
    }

    public static final class FooterCfg {
        public boolean enabled = true;
        /** Hide the "Ranks, Boosters & MORE! WORLD.FAKEPIXEL.SHOP" advert. */
        public boolean hideAd = true;
        public List<String> lines = new ArrayList<>(Arrays.asList(
                "<center>&a&lEffects &f{effects.plain}{? &8\u2022 &d&lCookie Buff &r{inline:cookie_buff}?}",
                "<center>{rest:footer}"));
    }

    public static final class LayoutCfg {
        public String name = "default";
        /** Area type this layout is for (see AreaModes), empty = fallback for every area without its own layout. */
        public String mode = "";
        /** A disabled layout keeps its settings but is not used. */
        public boolean enabled = true;
        /** Keys hidden only in this layout. */
        public List<String> hide = new ArrayList<>();
        /** Area names (e.g. "Dungeon", "The Garden") this layout is used in; empty = any area. */
        public List<String> areas = new ArrayList<>();
        /** Keys that are not shown by {rest} (still usable by explicit placeholders). */
        public List<String> drop = new ArrayList<>();
        public List<PanelCfg> panels = new ArrayList<>();

        public LayoutCfg copy() {
            LayoutCfg c = new LayoutCfg();
            c.name = name;
            c.mode = mode;
            c.enabled = enabled;
            c.hide = new ArrayList<>(hide);
            c.areas = new ArrayList<>(areas);
            c.drop = new ArrayList<>(drop);
            for (PanelCfg p : panels) c.panels.add(p.copy());
            return c;
        }
    }

    public static final class PanelCfg {
        public String id = "panel";
        public boolean enabled = true;
        /** Split the panel into several columns after this many lines, 0 = never. */
        public int maxRows = 0;
        public List<String> lines = new ArrayList<>();

        public PanelCfg() {
        }

        public PanelCfg copy() {
            PanelCfg p = new PanelCfg();
            p.id = id;
            p.enabled = enabled;
            p.maxRows = maxRows;
            p.lines = new ArrayList<>(lines);
            return p;
        }

        public PanelCfg(String id, int maxRows, String... lines) {
            this.id = id;
            this.maxRows = maxRows;
            this.lines = new ArrayList<>(Arrays.asList(lines));
        }
    }

    /** The layout used for areas that have no layout of their own. */
    public LayoutCfg fallbackLayout() {
        for (LayoutCfg l : layouts) {
            if (l != null && (l.mode == null || l.mode.isEmpty()) && (l.areas == null || l.areas.isEmpty())) return l;
        }
        LayoutCfg d = Presets.defaultLayout();
        layouts.add(0, d);
        return d;
    }

    /** The layout dedicated to an area type, or null. */
    public LayoutCfg layoutFor(String mode) {
        for (LayoutCfg l : layouts) if (l != null && mode.equals(l.mode)) return l;
        return null;
    }

    /** Returns the area's own layout, creating it as a copy of the fallback layout when missing. */
    public LayoutCfg createLayoutFor(String mode) {
        LayoutCfg l = layoutFor(mode);
        if (l == null) {
            l = fallbackLayout().copy();
            l.mode = mode;
            l.name = AreaModes.displayName(mode);
            l.enabled = true;
            l.hide = new ArrayList<>();
            l.areas = new ArrayList<>();
            layouts.add(l);
        }
        return l;
    }

    public boolean isHidden(String key) {
        for (String h : hide) if (Keys.norm(h).equals(key)) return true;
        return false;
    }
}
