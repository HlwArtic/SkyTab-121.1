package dev.skytab.client;

import net.minecraft.text.Text;

/** Read-only access to the tab header/footer, implemented by the PlayerListHud mixin. */
public interface PlayerListHudAccess {
    Text skytab$getHeader();

    Text skytab$getFooter();
}
