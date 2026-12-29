package llmarks.mixin;

import llmarks.client.TabTitles;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// TAB list (his ask Dec 29): a player's title goes before their head, then the name: "[Wayfarer] (head) itsairo".
// Vanilla draws the head, then the whole name 9 px to its right. The head is held back, and when the name comes the title
// part ("[...] ", with an earned title's glyph) is drawn where the head was, then the head, then the rest of the name.
// The row is just as wide as before, so nothing else moves.
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/PlayerFaceRenderer;draw(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/resources/ResourceLocation;IIIZZ)V"))
    private void llmarks$holdHead(GuiGraphics g, ResourceLocation skin, int x, int y, int size, boolean hat, boolean upsideDown) {
        TabTitles.holdHead(g, skin, x, y, size, hat, upsideDown);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)I"))
    private int llmarks$name(GuiGraphics g, Font font, Component name, int x, int y, int colour) {
        return TabTitles.drawName(g, font, name, x, y, colour);
    }
}
