package llmarks.client.hud;

// What the HUD pieces draw with. In the game this wraps GuiGraphics (McCanvas); the preview tool draws the same calls
// into a picture. Units are GUI pixels; positions are snapped to whole screen pixels by the canvas.
public interface HudCanvas {
    // The whole-number GUI scale (1, 2, 3...).
    int guiScale();

    // Width of MC text in GUI pixels (the font's advance, shadow not included).
    int width(String text);

    // MC text with MC's own shadow. argb alpha below 4 draws nothing (MC would draw it opaque).
    void text(String text, float x, float y, int argb);

    // Part of one of our textures (textures/gui/marks/hud/<name>.png), drawn at drawScale (1 = native),
    // with alpha and an RGB tint multiplied in (0xFFFFFF = none).
    void sprite(String name, float x, float y, int u, int v, int w, int h, int texW, int texH, float drawScale, float alpha, int rgb);

    // The ARGB pixels of one of our textures (row by row, texture width wide), or null if it can't be read.
    int[] pixels(String name);

    // Single GUI pixels for per-pixel effects (dither dissolve, white pop, pieces): beginPixels sets the origin
    // (snapped), pixel draws one GUI pixel at a whole-pixel offset from it.
    void beginPixels(float x, float y);

    void pixel(int px, int py, int argb);

    void endPixels();

    // Clip to a rectangle in GUI pixels until endClip.
    void clip(int x0, int y0, int x1, int y1);

    void endClip();
}
