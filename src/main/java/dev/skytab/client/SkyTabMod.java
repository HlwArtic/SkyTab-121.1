package dev.skytab.client;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.skytab.core.AreaModes;
import dev.skytab.core.Catalog;
import dev.skytab.core.Config;
import dev.skytab.core.LayoutBuilder;
import dev.skytab.core.LayoutOut;
import dev.skytab.core.Line;
import dev.skytab.core.Presets;
import dev.skytab.core.RawTab;
import dev.skytab.core.TabModel;
import dev.skytab.core.TabParser;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * SkyTab entry point and shared state.
 *
 * Safety design: the mod only draws. If anything is unexpected (not FakePixel, not a cell based tab,
 * an exception while building or drawing) {@link #renderTab} returns false and the vanilla tab list is drawn.
 */
public final class SkyTabMod implements ClientModInitializer {
    public static final String ID = "skytab";
    private static final Logger LOG = LoggerFactory.getLogger(ID);

    private static Config config = new Config();
    private static int revision = 0;
    private static boolean sessionDisabled = false;
    private static int errors = 0;

    // cache of the last built layout
    private static List<Text> lastCells;
    private static Text lastHeader;
    private static Text lastFooter;
    private static int lastRevision = -1;
    private static String lastSelf = "";
    private static Object lastTextRenderer;
    private static boolean lastValid = false;
    private static LayoutOut lastOut;
    private static TabRenderer.Measured lastMeasured;
    private static TabModel lastModel;

    private static boolean pendingOpen = false;
    private static boolean pendingEditor = false;
    private static boolean seenDirty = false;
    private static int saveTicks = 0;
    private static KeyBinding openKey;
    private static KeyBinding toggleKey;

    @Override
    public void onInitializeClient() {
        config = ConfigIO.load();
        revision++;

        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.skytab.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.skytab"));
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.skytab.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.skytab"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) pendingOpen = true;
            while (toggleKey.wasPressed()) toggle(client);
            if (seenDirty && ++saveTicks >= 200) {
                saveTicks = 0;
                seenDirty = false;
                save();
            }
            if (pendingOpen && client.currentScreen == null) {
                pendingOpen = false;
                client.setScreen(pendingEditor ? new TabEditScreen(null) : SkyTabMenus.main(null));
                pendingEditor = false;
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            LiteralArgumentBuilder<FabricClientCommandSource> root = ClientCommandManager.literal("skytab");
            root.executes(ctx -> {
                pendingOpen = true;
                return 1;
            });
            root.then(ClientCommandManager.literal("edit").executes(ctx -> {
                pendingEditor = true;
                pendingOpen = true;
                return 1;
            }));
            root.then(ClientCommandManager.literal("config").executes(ctx -> {
                pendingOpen = true;
                return 1;
            }));
            root.then(ClientCommandManager.literal("toggle").executes(ctx -> {
                toggle(ctx.getSource().getClient());
                return 1;
            }));
            root.then(ClientCommandManager.literal("reload").executes(ctx -> {
                reload();
                ctx.getSource().sendFeedback(Text.literal("[SkyTab] Config reloaded."));
                return 1;
            }));
            root.then(ClientCommandManager.literal("dump").executes(ctx -> {
                ctx.getSource().sendFeedback(Text.literal("[SkyTab] " + dumpToFile()));
                return 1;
            }));
            LiteralArgumentBuilder<FabricClientCommandSource> preset = ClientCommandManager.literal("preset");
            for (String name : Presets.NAMES) {
                preset.then(ClientCommandManager.literal(name).executes(ctx -> {
                    applyPreset(name);
                    ctx.getSource().sendFeedback(Text.literal("[SkyTab] Preset '" + name + "' applied."));
                    return 1;
                }));
            }
            root.then(preset);
            dispatcher.register(root);
        });
        LOG.info("[SkyTab] loaded");
    }

    // ------------------------------------------------------------------ state api (used by the screen)

    public static Config config() {
        return config;
    }

    /** Call after changing the config object so the layout is rebuilt. */
    public static void changed() {
        revision++;
    }

    public static void save() {
        ConfigIO.save(config);
    }

    public static void reload() {
        config = ConfigIO.load();
        sessionDisabled = false;
        errors = 0;
        revision++;
    }

    public static void applyPreset(String name) {
        Config old = config;
        Config c = Presets.byName(name);
        c.enabled = old.enabled;
        c.serverMatch = old.serverMatch;
        c.seen = old.seen;
        ConfigIO.sanitize(c);
        config = c;
        revision++;
        save();
    }

    private static void toggle(MinecraftClient client) {
        config.enabled = !config.enabled;
        sessionDisabled = false;
        errors = 0;
        revision++;
        save();
        if (client != null && client.player != null) {
            client.player.sendMessage(Text.literal("SkyTab: " + (config.enabled ? "ON" : "OFF")), true);
        }
    }

    /** The last parsed Skyblock tab, or null. */
    public static TabModel model() {
        return lastModel;
    }

    public static String selfName() {
        return lastSelf == null ? "" : lastSelf;
    }

    /**
     * The layout the editor should change for this tab: the area's own layout (created from the default layout
     * the first time), or the default layout for areas that are not one of the listed types.
     */
    public static Config.LayoutCfg layoutForEditing(TabModel tab) {
        String mode = AreaModes.detect(tab);
        if (AreaModes.NAMES.containsKey(mode)) {
            Config.LayoutCfg l = config.layoutFor(mode);
            if (l == null) l = config.createLayoutFor(mode);
            l.enabled = true;
            changed();
        }
        return LayoutBuilder.selectedLayout(tab, config);
    }

    /** Area type of the last Skyblock tab seen (or {@link AreaModes#OTHER}); null before any tab was seen. */
    public static String currentMode() {
        TabModel m = lastModel;
        return m == null ? null : AreaModes.detect(m);
    }

    /**
     * Blocks / groups / lines that can be placed in a layout for an area type (null = every area):
     * built-in knowledge + what was seen while playing + the tab on screen right now. Prefixed, see {@link Catalog}.
     */
    public static List<String> knownEntries(String mode) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        List<String> modes = new ArrayList<>();
        if (mode == null || mode.isEmpty()) {
            modes.addAll(AreaModes.ids());
            modes.add(AreaModes.OTHER);
        } else {
            modes.add(mode);
        }
        for (String m : modes) {
            out.addAll(Catalog.seed(m));
            List<String> seen = config.seen.get(m);
            if (seen != null) out.addAll(seen);
        }
        TabModel cur = lastModel;
        if (cur != null && (mode == null || mode.isEmpty() || AreaModes.detect(cur).equals(mode))) {
            out.addAll(Catalog.collect(cur));
        }
        return new ArrayList<>(out);
    }

    /** Keys that can be hidden for an area type (null = all). */
    public static List<String> knownKeys(String mode) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (String e : knownEntries(mode)) {
            if (e.equals("g:players")) continue;
            keys.add(Catalog.key(e));
        }
        keys.remove("");
        return new ArrayList<>(keys);
    }

    private static void recordSeen(TabModel tab) {
        String mode = AreaModes.detect(tab);
        List<String> known = Catalog.seed(mode);
        List<String> seen = config.seen.computeIfAbsent(mode, k -> new ArrayList<>());
        for (String e : Catalog.collect(tab)) {
            if (known.contains(e) || seen.contains(e) || seen.size() >= 200) continue;
            seen.add(e);
            seenDirty = true;
        }
    }

    /** Builds the layout from the current tab data without drawing (for the settings screen). */
    public static void refreshFromGame() {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.inGameHud == null) return;
            PlayerListHud hud = mc.inGameHud.getPlayerListHud();
            PlayerListHudAccess a = (PlayerListHudAccess) (Object) hud;
            ensure(mc, a.skytab$getHeader(), a.skytab$getFooter());
        } catch (Throwable t) {
            LOG.debug("[SkyTab] refresh failed", t);
        }
    }

    // ------------------------------------------------------------------ rendering (called from the mixin)

    /** @return true when SkyTab drew the tab list (vanilla must then be skipped). Never throws. */
    public static boolean renderTab(DrawContext ctx, int scaledWidth, Text header, Text footer) {
        if (sessionDisabled || !config.enabled) return false;
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (!ensure(mc, header, footer)) return false;
            TabRenderer.draw(ctx, scaledWidth, mc.getWindow().getScaledHeight(), lastMeasured, config, mc.textRenderer);
            return true;
        } catch (Throwable t) {
            errors++;
            LOG.error("[SkyTab] Error while drawing the tab list, falling back to the vanilla tab list (" + errors + "/3)", t);
            if (errors >= 3) {
                sessionDisabled = true;
                LOG.error("[SkyTab] Disabled for this session. Use /skytab reload to try again.");
            }
            return false;
        }
    }

    private static boolean headerMatches(Text header) {
        List<String> match = config.serverMatch;
        if (match == null || match.isEmpty()) return true;
        if (header == null) return false;
        String h = header.getString().toLowerCase(Locale.ROOT);
        for (String m : match) {
            if (m != null && !m.isBlank() && h.contains(m.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private static boolean sameCells(List<Text> a, List<Text> b) {
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (a.get(i) != b.get(i)) return false;
        return true;
    }

    /** Re-parses and re-lays-out only when the tab data / config changed. Returns whether a custom tab is available. */
    private static boolean ensure(MinecraftClient mc, Text header, Text footer) {
        if (mc == null || mc.getNetworkHandler() == null) return false;
        if (!headerMatches(header)) return false;
        List<Text> cells = TabReader.readCells(mc);
        if (cells == null) return false;
        String self = mc.getSession() == null ? "" : mc.getSession().getUsername();
        if (self == null) self = "";

        boolean same = revision == lastRevision && header == lastHeader && footer == lastFooter
                && self.equals(lastSelf) && lastTextRenderer == mc.textRenderer && sameCells(cells, lastCells);
        if (same) return lastValid;

        lastCells = cells;
        lastHeader = header;
        lastFooter = footer;
        lastRevision = revision;
        lastSelf = self;
        lastTextRenderer = mc.textRenderer;
        lastValid = false;
        lastOut = null;
        lastMeasured = null;

        List<Line> lines = new ArrayList<>(cells.size());
        for (Text t : cells) lines.add(TextConv.toLine(t));
        RawTab raw = new RawTab(TextConv.toLine(header), TextConv.toLine(footer), lines);
        TabModel tab = TabParser.parse(raw);
        if (!tab.looksLikeSkyblock()) return false;
        lastModel = tab;
        recordSeen(tab);
        LayoutOut out = LayoutBuilder.build(tab, config, self);
        if (out.isEmpty()) return false;
        lastOut = out;
        lastMeasured = TabRenderer.measure(out, mc.textRenderer, config);
        lastValid = true;
        return true;
    }

    // ------------------------------------------------------------------ debugging aid

    private static String dumpToFile() {
        try {
            refreshFromGame();
            StringBuilder sb = new StringBuilder();
            sb.append("# SkyTab dump - raw tab text as sent by the server (section signs kept)\n");
            sb.append("HEADER: ").append(lastHeader == null ? "" : lastHeader.getString().replace("\n", "\\n")).append('\n');
            sb.append("FOOTER: ").append(lastFooter == null ? "" : lastFooter.getString().replace("\n", "\\n")).append('\n');
            if (lastCells != null) {
                for (int i = 0; i < lastCells.size(); i++) {
                    Text t = lastCells.get(i);
                    sb.append(String.format("CELL %02d: ", i)).append(t == null ? "" : t.getString()).append('\n');
                }
            }
            TabModel m = lastModel;
            if (m != null) {
                sb.append("\n# parsed structure (area: ").append(m.areaName).append(")\n");
                for (TabModel.Group g : m.groups) {
                    sb.append("group ").append(g.key).append('\n');
                    for (TabModel.Block b : g.blocks) {
                        sb.append("  block ").append(b.key.isEmpty() ? "(no header)" : b.key).append('\n');
                        for (TabModel.Item it : b.items) {
                            sb.append("    ").append(it.key).append(" = ").append(it.line.plain()).append('\n');
                        }
                    }
                }
            } else {
                sb.append("\n# no Skyblock tab was detected (join FakePixel Skyblock and hold Tab first)\n");
            }
            Path p = ConfigIO.path().resolveSibling("skytab-dump.txt");
            Files.writeString(p, sb.toString(), StandardCharsets.UTF_8);
            return "Wrote " + p;
        } catch (Throwable t) {
            return "Dump failed: " + t;
        }
    }
}
