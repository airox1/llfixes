package llmarks.client.hud;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

// HudCanvas on top of GuiGraphics. Every position is snapped to whole screen pixels, so pixel art and MC text never
// land between screen pixels while they move.
final class McCanvas implements HudCanvas {
    private static final Map<String, ResourceLocation> TEX = new HashMap<>();

    GuiGraphics g;
    Font font;
    int scale = 1;

    static ResourceLocation tex(String name) {
        return TEX.computeIfAbsent(name, n -> ResourceLocation.fromNamespaceAndPath("llfixes", "textures/gui/marks/hud/" + n + ".png"));
    }

    private float snap(float v) {
        return Math.round(v * scale) / (float) scale;
    }

    @Override
    public int guiScale() {
        return scale;
    }

    @Override
    public int width(String text) {
        return font.width(text);
    }

    @Override
    public void text(String text, float x, float y, int argb) {
        if ((argb >>> 24) < 4) return;
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
        g.drawString(font, text, 0, 0, argb, true);
        g.pose().popPose();
    }

    @Override
    public void sprite(String name, float x, float y, int u, int v, int w, int h, int texW, int texH, float drawScale, float alpha, int rgb) {
        if (alpha <= 0.004f) return;
        RenderSystem.enableBlend();
        g.setColor(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, Math.min(1f, alpha));
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
        if (drawScale != 1f) g.pose().scale(drawScale, drawScale, 1f);
        g.blit(tex(name), 0, 0, u, v, w, h, texW, texH);
        g.pose().popPose();
        g.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    @Override
    public void clip(int x0, int y0, int x1, int y1) {
        g.enableScissor(x0, y0, x1, y1);
    }

    @Override
    public void endClip() {
        g.disableScissor();
    }
}
