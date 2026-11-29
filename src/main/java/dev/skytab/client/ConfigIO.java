package dev.skytab.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.skytab.core.Config;
import dev.skytab.core.Presets;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;

/** Loads / saves config/skytab.json. A broken file is never overwritten silently (a .broken copy is kept). */
public final class ConfigIO {
    private ConfigIO() {
    }

    private static final Logger LOG = LoggerFactory.getLogger("skytab");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("skytab.json");
    }

    public static Config load() {
        Path p = path();
        if (!Files.exists(p)) {
            Config c = new Config();
            save(c);
            return c;
        }
        try {
            String json = Files.readString(p, StandardCharsets.UTF_8);
            Config c = GSON.fromJson(json, Config.class);
            if (c == null) throw new IllegalStateException("empty config file");
            sanitize(c);
            return c;
        } catch (Exception e) {
            LOG.warn("[SkyTab] Could not read {} ({}). Using defaults; the broken file was kept as skytab.json.broken", p, e.toString());
            try {
                Files.copy(p, p.resolveSibling("skytab.json.broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // best effort
            }
            return new Config();
        }
    }

    public static void save(Config c) {
        try {
            Path p = path();
            Files.createDirectories(p.getParent());
            Files.writeString(p, GSON.toJson(c), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOG.warn("[SkyTab] Could not save config: {}", e.toString());
        }
    }

    /** Replaces missing / invalid values with defaults so a hand-edited file cannot crash rendering. */
    public static void sanitize(Config c) {
        if (c.serverMatch == null) c.serverMatch = new ArrayList<>();
        if (c.style == null) c.style = new Config.StyleCfg();
        if (c.players == null) c.players = new Config.PlayersCfg();
        if (c.header == null) c.header = new Config.HeaderCfg();
        if (c.footer == null) c.footer = new Config.FooterCfg();
        if (c.hide == null) c.hide = new ArrayList<>();
        if (c.header.lines == null) c.header.lines = new ArrayList<>();
        if (c.footer.lines == null) c.footer.lines = new ArrayList<>();
        if (c.layouts == null || c.layouts.isEmpty()) {
            c.layouts = new ArrayList<>();
            c.layouts.add(Presets.defaultLayout());
        }
        for (Config.LayoutCfg l : c.layouts) {
            if (l == null) continue;
            if (l.areas == null) l.areas = new ArrayList<>();
            if (l.drop == null) l.drop = new ArrayList<>();
            if (l.panels == null) l.panels = new ArrayList<>();
            if (l.name == null) l.name = "layout";
            if (l.mode == null) l.mode = "";
            if (l.hide == null) l.hide = new ArrayList<>();
            l.hide.removeIf(java.util.Objects::isNull);
            l.panels.removeIf(java.util.Objects::isNull);
            for (Config.PanelCfg p : l.panels) {
                if (p.lines == null) p.lines = new ArrayList<>();
                p.lines.removeIf(java.util.Objects::isNull);
                if (p.id == null) p.id = "panel";
                if (p.maxRows < 0) p.maxRows = 0;
            }
        }
        c.layouts.removeIf(java.util.Objects::isNull);
        if (c.layouts.isEmpty()) c.layouts.add(Presets.defaultLayout());
        c.fallbackLayout();   // guarantees a layout that works in every area
        if (c.seen == null) c.seen = new java.util.LinkedHashMap<>();
        c.seen.values().removeIf(java.util.Objects::isNull);
        c.header.lines.removeIf(java.util.Objects::isNull);
        c.footer.lines.removeIf(java.util.Objects::isNull);
        c.hide.removeIf(java.util.Objects::isNull);
        Config.StyleCfg s = c.style;
        s.scale = clamp(s.scale, 0.3f, 3f);
        s.minScale = clamp(s.minScale, 0.2f, 1f);
        s.backgroundOpacity = clamp(s.backgroundOpacity, 0f, 1f);
        s.top = Math.max(0, Math.min(400, s.top));
        s.padding = Math.max(0, Math.min(40, s.padding));
        s.panelGap = Math.max(0, Math.min(60, s.panelGap));
        s.lineSpacing = Math.max(0, Math.min(10, s.lineSpacing));
        s.bodyIndent = Math.max(0, Math.min(40, s.bodyIndent));
        s.blockGap = Math.max(0, Math.min(20, s.blockGap));
        if (s.inlineSeparator == null) s.inlineSeparator = "&8 \u2022 ";
        if (s.backgroundColor == null) s.backgroundColor = "#101010";
        if (s.separatorColor == null) s.separatorColor = "#55FFFFFF";
        if (s.selfHighlightColor == null) s.selfHighlightColor = "#33FFFFFF";
        if (c.players.sort == null) c.players.sort = "server";
        if (c.players.max < 0) c.players.max = 0;
    }

    private static float clamp(float v, float lo, float hi) {
        if (Float.isNaN(v)) return lo;
        return Math.max(lo, Math.min(hi, v));
    }

    /** "#RRGGBB" or "#AARRGGBB" (the # is optional) to an ARGB int. */
    public static int parseColor(String s, int fallback) {
        if (s == null) return fallback;
        String t = s.trim();
        if (t.startsWith("#")) t = t.substring(1);
        try {
            if (t.length() == 6) return 0xFF000000 | Integer.parseInt(t, 16);
            if (t.length() == 8) return (int) Long.parseLong(t, 16);
        } catch (NumberFormatException ignored) {
            // fall through
        }
        return fallback;
    }
}
