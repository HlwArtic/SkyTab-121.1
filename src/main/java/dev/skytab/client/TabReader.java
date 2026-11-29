package dev.skytab.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Reads the server's fake "tab cells" (profiles named " " + one character, index = that character).
 * Strictly read-only: nothing here changes the player list, so other mods that read it keep working.
 */
public final class TabReader {
    private TabReader() {
    }

    /** The display texts of the cell entries in order, or null when this does not look like a cell-based tab. */
    public static List<Text> readCells(MinecraftClient mc) {
        ClientPlayNetworkHandler handler = mc.getNetworkHandler();
        if (handler == null) return null;
        List<PlayerListEntry> cells = new ArrayList<>();
        for (PlayerListEntry e : handler.getListedPlayerListEntries()) {
            if (e == null || e.getProfile() == null) continue;
            String n = e.getProfile().getName();
            if (n != null && n.length() == 2 && n.charAt(0) == ' ') cells.add(e);
        }
        if (cells.size() < 20) return null;
        cells.sort(Comparator.comparing((PlayerListEntry e) -> e.getProfile().getName()));
        List<Text> out = new ArrayList<>(cells.size());
        for (PlayerListEntry e : cells) out.add(e.getDisplayName());
        return out;
    }
}
