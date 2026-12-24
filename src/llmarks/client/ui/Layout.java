package llmarks.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import llmarks.client.hud.HudCanvas;

// One screen's layout.json (positions, colours) and sizes.json (each texture's real size), read from the handoff
// files shipped in the jar. Every position a screen draws at comes from here. Plain Java (Gson only).
public final class Layout {
    public final String folder;      // "trade" or "bank"
    public final JsonObject root;
    private final JsonObject sizes;

    public Layout(String folder, JsonObject layout, JsonObject sizes) {
        this.folder = folder;
        this.root = layout;
        this.sizes = sizes;
    }

    public JsonObject obj(String key) {
        JsonElement e = root.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }

    public JsonArray arr(String key) {
        JsonElement e = root.get(key);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    public static int i(JsonObject o, String k, int def) {
        try {
            return o.has(k) ? Math.round(o.get(k).getAsFloat()) : def;
        } catch (Throwable t) {
            return def;
        }
    }

    public static float f(JsonObject o, String k, float def) {
        try {
            return o.has(k) ? o.get(k).getAsFloat() : def;
        } catch (Throwable t) {
            return def;
        }
    }

    // [r,g,b] -> 0xRRGGBB
    public static int rgb(JsonObject o, String k, int def) {
        try {
            JsonArray a = o.getAsJsonArray(k);
            return (a.get(0).getAsInt() << 16) | (a.get(1).getAsInt() << 8) | a.get(2).getAsInt();
        } catch (Throwable t) {
            return def;
        }
    }

    public int x(String key) {
        return i(obj(key), "x", 0);
    }

    public int y(String key) {
        return i(obj(key), "y", 0);
    }

    public int texW(String name) {
        try {
            return sizes.getAsJsonArray(name).get(0).getAsInt();
        } catch (Throwable t) {
            return 16;
        }
    }

    public int texH(String name) {
        try {
            return sizes.getAsJsonArray(name).get(1).getAsInt();
        } catch (Throwable t) {
            return 16;
        }
    }

    public boolean has(String name) {
        return sizes.has(name);
    }

    public String tex(String name) {
        return folder + "/" + name;
    }

    // The whole texture at (ox + x, oy + y), native size.
    public void draw(HudCanvas c, String name, float x, float y, float alpha) {
        int w = texW(name), h = texH(name);
        c.sprite(tex(name), x, y, 0, 0, w, h, w, h, 1f, alpha, 0xFFFFFF);
    }

    // The texture at its layout.json position, offset by the screen origin.
    public void place(HudCanvas c, String name, float ox, float oy) {
        place(c, name, ox, oy, 0, 0, 1f);
    }

    public void place(HudCanvas c, String name, float ox, float oy, float dx, float dy, float alpha) {
        JsonObject o = obj(name);
        draw(c, name, ox + i(o, "x", 0) + dx, oy + i(o, "y", 0) + dy, alpha);
    }

    // A texture drawn at half size (the *_2x icons) at even GUI scales, or its 1x fallback at odd ones.
    public void halfOrSmall(HudCanvas c, String name2x, String small, float x, float y, float boxW, float boxH) {
        int s = c.guiScale();
        if (s % 2 == 0 || small == null || !has(small)) {
            int w = texW(name2x), h = texH(name2x);
            float dx = (boxW - w / 2f) / 2f, dy = (boxH - h / 2f) / 2f;
            c.sprite(tex(name2x), x + dx, y + dy, 0, 0, w, h, w, h, 0.5f, 1f, 0xFFFFFF);
        } else {
            int w = texW(small), h = texH(small);
            c.sprite(tex(small), x + Math.round((boxW - w) / 2f), y + Math.round((boxH - h) / 2f), 0, 0, w, h, w, h, 1f, 1f, 0xFFFFFF);
        }
    }

    // Nine-slice: corners kept, edges and centre stretched (never animated).
    public void nine(HudCanvas c, String name, float x, float y, int w, int h, int border) {
        int tw = texW(name), th = texH(name), b = border;
        String t = tex(name);
        int cw = tw - 2 * b, ch = th - 2 * b;
        int iw = Math.max(0, w - 2 * b), ih = Math.max(0, h - 2 * b);
        // corners
        c.sprite(t, x, y, 0, 0, b, b, tw, th, 1f, 1f, 0xFFFFFF);
        c.sprite(t, x + w - b, y, tw - b, 0, b, b, tw, th, 1f, 1f, 0xFFFFFF);
        c.sprite(t, x, y + h - b, 0, th - b, b, b, tw, th, 1f, 1f, 0xFFFFFF);
        c.sprite(t, x + w - b, y + h - b, tw - b, th - b, b, b, tw, th, 1f, 1f, 0xFFFFFF);
        // edges and centre, tiled in whole pieces (stretching would scale the pixels)
        for (int dx = 0; dx < iw; dx += cw) {
            int pw = Math.min(cw, iw - dx);
            c.sprite(t, x + b + dx, y, b, 0, pw, b, tw, th, 1f, 1f, 0xFFFFFF);
            c.sprite(t, x + b + dx, y + h - b, b, th - b, pw, b, tw, th, 1f, 1f, 0xFFFFFF);
            for (int dy = 0; dy < ih; dy += ch) {
                int ph = Math.min(ch, ih - dy);
                c.sprite(t, x + b + dx, y + b + dy, b, b, pw, ph, tw, th, 1f, 1f, 0xFFFFFF);
            }
        }
        for (int dy = 0; dy < ih; dy += ch) {
            int ph = Math.min(ch, ih - dy);
            c.sprite(t, x, y + b + dy, 0, b, b, ph, tw, th, 1f, 1f, 0xFFFFFF);
            c.sprite(t, x + w - b, y + b + dy, tw - b, b, b, ph, tw, th, 1f, 1f, 0xFFFFFF);
        }
    }

    // MC text centred on (cx, cy): MC glyphs are 7 px tall plus a 1 px shadow.
    public static void textCentred(HudCanvas c, String s, float cx, float cy, int rgb, int shadow) {
        float x = cx - c.width(s) / 2f;
        float y = cy - 4;
        if (shadow < 0) c.text(s, Math.round(x), Math.round(y), 0xFF000000 | rgb, 0x00000000);
        else c.text(s, Math.round(x), Math.round(y), 0xFF000000 | rgb, 0xFF000000 | shadow);
    }
}
