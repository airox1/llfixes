package llmarks.client.hud;

// Per-pixel drawing of our textures, for the effects a plain blit can't do: the Bayer dither dissolve, the white pop
// frame and pieces flying off. Colours come from the texture itself; nothing is redrawn.
public final class PixelArt {
    public interface Mapper {
        // Returns the colour to draw for this texture pixel (sprite-local px, py), or 0 to skip it.
        int map(int px, int py, int argb);
    }

    private PixelArt() {}

    public static void draw(HudCanvas c, String name, int texW, int u, int v, int w, int h, float x, float y, Mapper m) {
        int[] p = c.pixels(name);
        if (p == null) return;
        c.beginPixels(x, y);
        try {
            for (int j = 0; j < h; j++)
                for (int i = 0; i < w; i++) {
                    int idx = (v + j) * texW + u + i;
                    if (idx < 0 || idx >= p.length) continue;
                    int a = p[idx];
                    if ((a >>> 24) == 0) continue;
                    int o = m.map(i, j, a);
                    if ((o >>> 24) != 0) c.pixel(i, j, o);
                }
        } finally {
            c.endPixels();
        }
    }

    // A whole small texture (no atlas offset).
    public static void draw(HudCanvas c, String name, int w, int h, float x, float y, Mapper m) {
        draw(c, name, w, 0, 0, w, h, x, y, m);
    }

    public static int alpha(int argb, float alpha) {
        int a = Math.round((argb >>> 24) * Anim.clamp01(alpha));
        return a == 0 ? 0 : (a << 24) | (argb & 0xFFFFFF);
    }

    public static int tint(int argb, int rgb) {
        int r = ((argb >> 16) & 255) * ((rgb >> 16) & 255) / 255;
        int g = ((argb >> 8) & 255) * ((rgb >> 8) & 255) / 255;
        int b = (argb & 255) * (rgb & 255) / 255;
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    // The one white pop frame: the letters turn white, their dark shadow pixels stay as they are.
    public static int whiten(int argb) {
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        int lum = (r * 3 + g * 6 + b) / 10;
        return lum > 80 ? (argb & 0xFF000000) | 0xFFFFFF : argb;
    }

    // Dither dissolve frame k of a whole sprite at (x, y): rises 1 px every 5 frames, fades over the last 8.
    public static void dissolve(HudCanvas c, String name, int w, int h, float x, float y, int k, float alpha) {
        dissolve(c, name, w, 0, 0, w, h, x, y, k, alpha, 0, 0);
    }

    // ox, oy: where this sprite sits inside the piece, so one dither pattern runs across the whole piece.
    public static void dissolve(HudCanvas c, String name, int texW, int u, int v, int w, int h, float x, float y, int k, float alpha, int ox, int oy) {
        if (k >= Anim.DISSOLVE_FRAMES) return;
        float a = alpha * Anim.dissolveAlpha(k);
        draw(c, name, texW, u, v, w, h, x, y + Anim.dissolveRise(k),
                (px, py, argb) -> Anim.ditherKeep(px + ox, py + oy, k) ? alpha(argb, a) : 0);
    }
}
