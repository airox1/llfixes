package llmarks.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// His test.13 note: the guide book (a written book) should sit in the middle of the screen, not up at the top.
// The game draws the book at y 2 with its page arrows at 159 and Done at 196 (216 px in all); this moves all of it,
// the page text and the click areas down by the same amount so the whole block is centred. Short windows keep y 2.
@Mixin(BookViewScreen.class)
public abstract class BookViewScreenMixin extends Screen {
    private BookViewScreenMixin(Component title) {
        super(title);
    }

    private int llmarks$dy() {
        return Math.max(0, (this.height - 214) / 2 - 2);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void llmarks$moveButtons(CallbackInfo ci) {
        int dy = llmarks$dy();
        if (dy == 0) return;
        for (GuiEventListener l : this.children()) if (l instanceof AbstractWidget w) w.setY(w.getY() + dy);
    }

    @ModifyArg(method = "renderBackground", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V"), index = 2)
    private int llmarks$bookY(int y) {
        return y + llmarks$dy();
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I"), index = 3)
    private int llmarks$pageNumberY(int y) {
        return y + llmarks$dy();
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I"), index = 3)
    private int llmarks$lineY(int y) {
        return y + llmarks$dy();
    }

    // links and page jumps in the text: the click is measured from the book's top
    @ModifyVariable(method = "getClickedComponentStyleAt", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private double llmarks$clickY(double y) {
        return y - llmarks$dy();
    }
}
