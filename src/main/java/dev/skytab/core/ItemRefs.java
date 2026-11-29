package dev.skytab.core;

/**
 * Stable text references to single tab lines: "group/block/key" with "#n" for the n-th line with the same key
 * in that block, "@header" for a block's header and "@title" for a group title ("server_info/pests/alive",
 * "server_info/pests/@header", "players//@title"). Used by {item:...}, {flat:...} and the drop list.
 */
public final class ItemRefs {
    private ItemRefs() {
    }

    public static String ref(TabModel.Item it) {
        String g = it.group == null ? "" : it.group.key;
        String b = it.block == null ? "" : it.block.key;
        if (it.isTitle) return g + "//@title";
        if (it.isHeader) return g + "/" + b + "/@header";
        String key = it.key.isEmpty() ? "_" : it.key;
        int n = 0;
        if (it.group != null) {
            outer:
            for (TabModel.Block blk : it.group.blocks) {
                if (!blk.key.equals(b)) continue;
                for (TabModel.Item i : blk.items) {
                    if (i.key.equals(it.key)) {
                        n++;
                        if (i == it) break outer;
                    }
                }
            }
        }
        return g + "/" + b + "/" + key + (n > 1 ? "#" + n : "");
    }

    /** The line a reference points to in this tab, or null. */
    public static TabModel.Item find(TabModel tab, String ref) {
        if (ref == null) return null;
        String[] p = ref.trim().split("/", -1);
        if (p.length != 3) return null;
        TabModel.Group g = tab.group(p[0]);
        if (g == null) return null;
        String b = p[1];
        String key = p[2];
        if (key.equals("@title")) return g.title;
        if (key.equals("@header")) {
            for (TabModel.Block blk : g.blocks) if (blk.key.equals(b) && blk.header != null) return blk.header;
            return null;
        }
        int want = 1;
        int hash = key.indexOf('#');
        if (hash >= 0) {
            try {
                want = Integer.parseInt(key.substring(hash + 1));
            } catch (NumberFormatException e) {
                return null;
            }
            key = key.substring(0, hash);
        }
        if (key.equals("_")) key = "";
        int n = 0;
        for (TabModel.Block blk : g.blocks) {
            if (!blk.key.equals(b)) continue;
            for (TabModel.Item i : blk.items) {
                if (i.key.equals(key)) {
                    n++;
                    if (n == want) return i;
                }
            }
        }
        return null;
    }
}
