package llmarks.client;

import llmarks.client.hud.HudCanvas;
import net.minecraft.client.gui.GuiGraphics;

// The HUD's GuiGraphics canvas, for the Marks screens.
final class UiCanvas {
    private UiCanvas() {}

    static HudCanvas of(GuiGraphics g) {
        return llmarks.client.hud.MarksHud.canvas(g);
    }

    static HudCanvas of(GuiGraphics g, int scale) {
        return llmarks.client.hud.ToastEngine.canvas(g).atScale(scale);
    }
}
