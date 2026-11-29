package dev.skytab.mixin;

import dev.skytab.client.PlayerListHudAccess;
import dev.skytab.client.SkyTabMod;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Only the drawing of the tab list is replaced (and only when SkyTab can draw it).
 * The player list data, header and footer are never modified, so other mods reading them are unaffected.
 */
@Mixin(PlayerListHud.class)
public abstract class PlayerListHudMixin implements PlayerListHudAccess {
    @Shadow
    private Text header;

    @Shadow
    private Text footer;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void skytab$render(DrawContext context, int scaledWindowWidth, Scoreboard scoreboard,
                               ScoreboardObjective objective, CallbackInfo ci) {
        if (SkyTabMod.renderTab(context, scaledWindowWidth, this.header, this.footer)) {
            ci.cancel();
        }
    }

    @Override
    public Text skytab$getHeader() {
        return this.header;
    }

    @Override
    public Text skytab$getFooter() {
        return this.footer;
    }
}
