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

    // MC text with a given shadow colour (drawn 1 px down-right), for colours whose spec shadow isn't MC's own.
    void text(String text, float x, float y, int argb, int shadowArgb);

    // A Minecraft item icon (16x16) drawn by Minecraft's item renderer; id like "minecraft:iron_sword".
    // Returns false if there is no such item.
    boolean item(String id, int count, float x, float y);

    // The same at a whole-number size (the Trade showcase draws items at 2x).
    default boolean item(String id, int count, float x, float y, int size) {
        return item(id, count, x, y);
    }

    // An item from its full data (SNBT text, as stalls send it, so enchanted or named items draw right); falls back to the id.
    default boolean stack(String snbt, String id, int count, float x, float y, int size) {
        return item(id, count, x, y, size);
    }

    // An item icon at a fraction of its size (the Builder brick badge draws Minecraft's bricks at half size).
    default boolean itemScaled(String id, float x, float y, float scale) {
        return item(id, 1, x, y);
    }

    // A player's face, 8x8 with the hat layer, from their skin (the default skin if it isn't known). shade 1 = normal.
    default void face(String uuid, String name, float x, float y, float shade) {
        beginPixels(x, y);
        for (int j = 0; j < 8; j++) for (int i = 0; i < 8; i++) pixel(i, j, 0xFF000000 | (int) (0x8A * shade) << 16 | (int) (0x6A * shade) << 8 | (int) (0x50 * shade));
        endPixels();
    }

    // A vanilla GUI sprite (textures/gui/sprites/<path>.png), for the toast panels of vanilla toasts.
    void vanillaSprite(String path, float x, float y, int w, int h);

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

    // A solid rectangle in GUI pixels (snapped).
    default void fill(float x, float y, int w, int h, int argb) {
        beginPixels(x, y);
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) pixel(i, j, argb);
        endPixels();
    }

    // A vanilla particle sprite (textures/particle/<name>.png, 8x8) at native size, tinted and faded.
    default void particle(String name, float x, float y, int rgb, float alpha) {
        fill(x + 3, y + 3, 2, 2, Anim.argb(alpha, rgb));
    }

    // The same, drawn scale times its size (whole numbers keep it crisp).
    default void particle(String name, float x, float y, int rgb, float alpha, float scale) {
        particle(name, x, y, rgb, alpha);
    }

    // The full vanilla tooltip of the item in one of your inventory slots (0-35), as the game shows it, at the mouse.
    // False when it can't (the preview tool), so the screen draws its own.
    default boolean invTooltip(int slot, int mx, int my) {
        return false;
    }

    // Draw above items until endLayer (items sit at z 150+, so tooltips need a higher layer).
    default void layer(int z) {}

    default void endLayer() {}
}
