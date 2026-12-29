package llmarks.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

// The TAB list's title-before-head order (PlayerTabOverlayMixin). Plain helpers so the mixin stays small.
public final class TabTitles {
    private TabTitles() {}

    private static ResourceLocation heldSkin;
    private static int hx, hy, hsize;
    private static boolean hhat, hflip, held;

    public static void holdHead(GuiGraphics g, ResourceLocation skin, int x, int y, int size, boolean hat, boolean upsideDown) {
        if (held) flush(g);                       // a head that never got its name (shouldn't happen): draw it as vanilla
        heldSkin = skin;
        hx = x;
        hy = y;
        hsize = size;
        hhat = hat;
        hflip = upsideDown;
        held = true;
    }

    private static void flush(GuiGraphics g) {
        PlayerFaceRenderer.draw(g, heldSkin, hx, hy, hsize, hhat, hflip);
        held = false;
    }

    public static int drawName(GuiGraphics g, Font font, Component name, int x, int y, int colour) {
        if (!held || hy != y || x != hx + 9) {   // no head on this row (heads off on this server), or not the name
            if (held) flush(g);
            return g.drawString(font, name, x, y, colour);
        }
        Component[] parts = split(name);
        if (parts == null) {
            flush(g);
            return g.drawString(font, name, x, y, colour);
        }
        int tx = hx;
        int end = g.drawString(font, parts[0], tx, y, colour);
        int tw = font.width(parts[0]);
        PlayerFaceRenderer.draw(g, heldSkin, hx + tw, hy, hsize, hhat, hflip);
        held = false;
        return g.drawString(font, parts[1], hx + tw + 9, y, colour);
    }

    // "[Title] name" (optionally "<glyph> [Title] name", or "[AFK] name") -> {"[Title] ", "name"}; null if there is no title.
    static Component[] split(Component name) {
        String plain = name.getString();
        int start = 0;
        if (!plain.isEmpty() && (plain.charAt(0) == '\ue7a0' || plain.charAt(0) == '\ue7a1')) start = plain.indexOf('[');
        if (start < 0 || !plain.startsWith("[", start)) return null;
        int close = plain.indexOf("] ", start);
        if (close < 0 || close + 2 >= plain.length()) return null;
        int cut = close + 2;
        MutableComponent a = Component.empty(), b = Component.empty();
        int[] pos = {0};
        name.visit((Style style, String text) -> {
            int p0 = pos[0], p1 = p0 + text.length();
            if (p1 <= cut) a.append(Component.literal(text).withStyle(style));
            else if (p0 >= cut) b.append(Component.literal(text).withStyle(style));
            else {
                a.append(Component.literal(text.substring(0, cut - p0)).withStyle(style));
                b.append(Component.literal(text.substring(cut - p0)).withStyle(style));
            }
            pos[0] = p1;
            return Optional.empty();
        }, Style.EMPTY);
        return new Component[]{a, b};
    }
}
