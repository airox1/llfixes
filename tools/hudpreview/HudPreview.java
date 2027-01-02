import llmarks.client.hud.BalanceHud;
import llmarks.client.hud.BountyHud;
import llmarks.client.hud.HudCanvas;
import llmarks.client.hud.HudFrame;
import llmarks.client.hud.StatusLeftHud;
import llmarks.client.hud.ToastArt;
import llmarks.client.hud.ToastData;
import llmarks.client.hud.ToastLayout;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Off-screen preview of the Marks HUD: runs the mod's own HUD classes (the same code the game runs) and draws their
// calls into PNG frames with MC's ascii font and the vanilla HUD sprites. Not a game window: no shaders, no blur.
// Usage: java HudPreview <mcAssetsDir> <ourTexturesDir> <outDir> <scenario>
public final class HudPreview {
    static Path mc, ours;

    // "trade/x" -> <marks textures>/trade/x.png; plain names are HUD textures (ours).
    static Path tex(String name) {
        return name.indexOf('/') >= 0 ? ours.getParent().resolve(name + ".png") : ours.resolve(name + ".png");
    }
    static final Map<String, BufferedImage> CACHE = new HashMap<>();

    static BufferedImage img(Path p) {
        return CACHE.computeIfAbsent(p.toString(), k -> {
            try {
                return ImageIO.read(p.toFile());
            } catch (Exception e) {
                throw new RuntimeException(p.toString(), e);
            }
        });
    }

    // ---- MC ascii bitmap font ----
    static final Map<Character, int[]> GLYPH = new HashMap<>(); // char -> {col,row,width}

    static void loadFont() throws Exception {
        String json = Files.readString(mc.resolve("assets/minecraft/font/include/default.json"));
        int i = json.indexOf("font/ascii.png");
        int a = json.indexOf("\"chars\"", i);
        int b = json.indexOf(']', a);
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json.substring(json.indexOf('[', a) + 1, b));
        BufferedImage im = img(mc.resolve("assets/minecraft/textures/font/ascii.png"));
        int row = 0;
        while (m.find()) {
            String s = unescape(m.group(1));
            for (int col = 0; col < s.length(); col++) {
                char ch = s.charAt(col);
                int w = 0;
                for (int x = 7; x >= 0 && w == 0; x--)
                    for (int y = 0; y < 8; y++)
                        if ((im.getRGB(col * 8 + x, row * 8 + y) >>> 24) != 0) { w = x + 1; break; }
                GLYPH.put(ch, new int[]{col, row, w});
            }
            row++;
        }
    }

    static String unescape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && s.charAt(i + 1) == 'u') { b.append((char) Integer.parseInt(s.substring(i + 2, i + 6), 16)); i += 5; }
            else if (c == '\\') { b.append(s.charAt(i + 1)); i++; }
            else b.append(c);
        }
        return b.toString();
    }

    static int advance(char c) {
        if (c == ' ') return 4;
        if (c == '\ue7a0' || c == '\ue7a1') return 8;
        int[] g = GLYPH.get(c);
        return g == null ? 6 : g[2] + 1;
    }

    // ---- canvas ----
    static final class Canvas implements HudCanvas {
        final BufferedImage out;
        final Graphics2D g;
        final int s;

        Canvas(BufferedImage out, int scale) {
            this.out = out;
            this.g = out.createGraphics();
            this.s = scale;
        }

        float snap(float v) { return Math.round(v * s) / (float) s; }

        public int guiScale() { return s; }

        public int width(String t) {
            int w = 0;
            for (char c : t.toCharArray()) w += advance(c);
            return w;
        }

        public void text(String t, float x, float y, int argb) {
            if ((argb >>> 24) < 4) return;
            int shadow = (argb & 0xFF000000) | ((argb & 0xFCFCFC) >> 2);
            glyphs(t, snap(x) + 1, snap(y) + 1, shadow);
            glyphs(t, snap(x), snap(y), argb);
        }

        void glyphs(String t, float x, float y, int argb) {
            BufferedImage im = img(mc.resolve("assets/minecraft/textures/font/ascii.png"));
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (argb >>> 24) / 255f));
            g.setColor(new Color(argb & 0xFFFFFF));
            float cx = x;
            for (char c : t.toCharArray()) {
                if (c == '\ue7a0' || c == '\ue7a1') {   // the title glyphs (font provider llfixes:font/title_glyphs.png), drawn unshadowed in their own colours
                    if ((argb & 0xFFFFFF) != (((argb & 0xFCFCFC) >> 2) & 0xFFFFFF) || true) {
                        BufferedImage gi = img(ours.getParent().getParent().getParent().resolve("font/title_glyphs.png"));
                        int gx = c == '\ue7a0' ? 0 : 7;
                        boolean shadowPass = false;
                        for (int py = 0; py < 7; py++)
                            for (int px = 0; px < 7; px++) {
                                int p = gi.getRGB(gx + px, py);
                                if ((p >>> 24) == 0) continue;
                                int col = (argb & 0xFFFFFF) == 0xFFFFFF ? p & 0xFFFFFF : (((p >> 16 & 255) * (argb >> 16 & 255) / 255) << 16 | ((p >> 8 & 255) * (argb >> 8 & 255) / 255) << 8 | (p & 255) * (argb & 255) / 255);
                                g.setColor(new Color(col));
                                g.fillRect(Math.round((cx + px) * s), Math.round((y + py + 1) * s), s, s);
                            }
                        g.setColor(new Color(argb & 0xFFFFFF));
                    }
                    cx += 8;
                    continue;
                }
                int[] gl = GLYPH.get(c);
                if (gl != null) {
                    for (int py = 0; py < 8; py++)
                        for (int px = 0; px < gl[2]; px++)
                            if ((im.getRGB(gl[0] * 8 + px, gl[1] * 8 + py) >>> 24) != 0)
                                g.fillRect(Math.round((cx + px) * s), Math.round((y + py) * s), s, s);
                }
                cx += advance(c);
            }
            g.setComposite(AlphaComposite.SrcOver);
        }

        public void sprite(String name, float x, float y, int u, int v, int w, int h, int texW, int texH, float ds, float alpha, int rgb) {
            blit(img(tex(name)), snap(x), snap(y), u, v, w, h, ds, alpha, rgb);
        }

        public void particle(String name, float x, float y, int rgb, float alpha) {
            particle(name, x, y, rgb, alpha, 1f);
        }

        public void particle(String name, float x, float y, int rgb, float alpha, float scale) {
            Path f = name.startsWith("llfixes:") ? ours.getParent().getParent().getParent().resolve("particle/" + name.substring(8) + ".png")
                    : mc.resolve("assets/minecraft/textures/particle/" + name + ".png");
            blit(img(f), snap(x), snap(y), 0, 0, 8, 8, scale, alpha, rgb);
        }

        void blit(BufferedImage im, float x, float y, int u, int v, int w, int h, float ds, float alpha, int rgb) {
            if (alpha <= 0.004f) return;
            float tr = ((rgb >> 16) & 255) / 255f, tg = ((rgb >> 8) & 255) / 255f, tb = (rgb & 255) / 255f;
            for (int j = 0; j < h; j++)
                for (int i = 0; i < w; i++) {
                    int p = im.getRGB(u + i, v + j);
                    int a = p >>> 24;
                    if (a == 0) continue;
                    int x0 = (int) Math.floor((x + i * ds) * s + 1e-4), x1 = (int) Math.floor((x + (i + 1) * ds) * s + 1e-4);
                    int y0 = (int) Math.floor((y + j * ds) * s + 1e-4), y1 = (int) Math.floor((y + (j + 1) * ds) * s + 1e-4);
                    if (x1 <= x0 || y1 <= y0) continue;
                    Color c = new Color(Math.round(((p >> 16) & 255) * tr), Math.round(((p >> 8) & 255) * tg), Math.round((p & 255) * tb));
                    g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a / 255f * Math.min(1f, alpha)));
                    g.setColor(c);
                    g.fillRect(x0, y0, x1 - x0, y1 - y0);
                }
            g.setComposite(AlphaComposite.SrcOver);
        }

        public void text(String t, float x, float y, int argb, int shadowArgb) {
            if ((argb >>> 24) < 4) return;
            if ((shadowArgb >>> 24) >= 4) glyphs(t, snap(x) + 1, snap(y) + 1, shadowArgb);
            glyphs(t, snap(x), snap(y), argb);
        }

        public boolean item(String id, int count, float x, float y) { return item(id, count, x, y, 1); }

        public void face(String uuid, String name, float x, float y, float shade) { // a default skin, picked from the name
            String[] sk = {"steve", "alex", "ari", "efe", "kai", "makena", "noor", "sunny", "zuri"};
            BufferedImage im = img(mc.resolve("assets/minecraft/textures/entity/player/wide/" + sk[Math.floorMod(name.hashCode(), sk.length)] + ".png"));
            int rgb = shade == 1f ? 0xFFFFFF : (Math.round(255 * shade) * 0x10101);
            blit(im, snap(x), snap(y), 8, 8, 8, 8, 1, 1, rgb);
            blit(im, snap(x), snap(y), 40, 8, 8, 8, 1, 1, rgb);
        }

        public boolean itemScaled(String id, float x, float y, float sc) {
            if (!model(id, snap(x), snap(y), sc)) { g.setColor(new Color(0x8A7A66)); g.fillRect(Math.round(snap(x) * s), Math.round(snap(y) * s), Math.round(16 * s * sc), Math.round(16 * s * sc)); }
            return true;
        }

        public boolean item(String id, int count, float x, float y, int k) {
            // Draw it as the inventory / JEI does: the item model (3D for blocks), not a raw texture. Preview only.
            if (!model(id, snap(x), snap(y), k)) {
                // No model here (entity-drawn like chests, or a modded item): a plain stand-in square.
                g.setColor(new Color(0x8A7A66)); g.fillRect(Math.round(snap(x) * s) + 2 * s * k, Math.round(snap(y) * s) + 2 * s * k, 12 * s * k, 12 * s * k);
            }
            if (count > 1) { String n2 = llmarks.client.hud.Anim.commas(count); text(n2, snap(x) + 17 - width(n2), snap(y) + 9, 0xFFFFFFFF); }
            return true;
        }

        // ---- a small item-model reader: parents, textures, item/generated layers, and box elements drawn in the GUI view ----

        com.google.gson.JsonObject modelJson(String ref) {
            String ns = ref.contains(":") ? ref.substring(0, ref.indexOf(':')) : "minecraft", p = ref.substring(ref.indexOf(':') + 1);
            Path f = mc.resolve("assets/" + ns + "/models/" + p + ".json");
            if (!Files.exists(f)) return null;
            try { return com.google.gson.JsonParser.parseString(Files.readString(f)).getAsJsonObject(); } catch (Exception e) { return null; }
        }

        boolean model(String id, float x, float y, float k) {
            String ns = id.substring(0, id.indexOf(':')), n = id.substring(id.indexOf(':') + 1);
            java.util.Map<String, String> tex = new java.util.HashMap<>();
            com.google.gson.JsonArray elements = null;
            boolean generated = false;
            String ref = ns + ":item/" + n;
            for (int depth = 0; depth < 12 && ref != null; depth++) {
                String r = ref.contains(":") ? ref : "minecraft:" + ref;
                if (r.equals("minecraft:item/generated") || r.equals("minecraft:item/handheld") || r.equals("minecraft:item/handheld_rod")) { generated = true; break; }
                if (r.equals("minecraft:builtin/entity")) return false;
                com.google.gson.JsonObject m = modelJson(r);
                if (m == null) return false;
                if (m.has("textures")) for (var e : m.getAsJsonObject("textures").entrySet()) tex.putIfAbsent(e.getKey(), e.getValue().getAsString());
                if (elements == null && m.has("elements")) elements = m.getAsJsonArray("elements");
                ref = m.has("parent") ? m.get("parent").getAsString() : null;
            }
            if (generated || elements == null) {
                boolean any = false;
                for (int l = 0; l < 4; l++) {
                    String t = resolve(tex, "layer" + l);
                    if (t == null) continue;
                    BufferedImage im = texImg(t);
                    if (im == null) continue;
                    int tw = im.getWidth();
                    blit(im, x, y, 0, 0, tw, Math.min(tw, im.getHeight()), k * 16f / tw, 1, 0xFFFFFF);
                    any = true;
                }
                return any;
            }
            // elements, back to front
            java.util.List<com.google.gson.JsonObject> els = new java.util.ArrayList<>();
            for (var e : elements) els.add(e.getAsJsonObject());
            els.sort(java.util.Comparator.comparingDouble(e -> { double[] f = v3(e, "from"), t = v3(e, "to"); return -((f[0] + t[0]) + (f[2] + t[2])) * 0.5 + (f[1] + t[1]) * 0.25; }));
            BufferedImage out = new BufferedImage(Math.max(1, Math.round(16 * s * k)), Math.max(1, Math.round(16 * s * k)), BufferedImage.TYPE_INT_ARGB);
            for (com.google.gson.JsonObject e : els) {
                double[] f = v3(e, "from"), t = v3(e, "to");
                com.google.gson.JsonObject faces = e.has("faces") ? e.getAsJsonObject("faces") : new com.google.gson.JsonObject();
                face(out, k, tex, faces, "up", P(f[0], t[1], f[2]), P(t[0], t[1], f[2]), P(f[0], t[1], t[2]), new double[]{f[0], f[2], t[0], t[2]}, 1f);
                face(out, k, tex, faces, "north", P(t[0], t[1], f[2]), P(f[0], t[1], f[2]), P(t[0], f[1], f[2]), new double[]{16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]}, 0.8f);
                face(out, k, tex, faces, "west", P(f[0], t[1], f[2]), P(f[0], t[1], t[2]), P(f[0], f[1], f[2]), new double[]{f[2], 16 - t[1], t[2], 16 - f[1]}, 0.6f);
            }
            g.drawImage(out, Math.round(x * s), Math.round(y * s), null);
            return true;
        }

        static double[] v3(com.google.gson.JsonObject e, String k) {
            var a = e.getAsJsonArray(k);
            return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
        }

        // GUI view of a block (rotation 30 / 225): north face on the left, west on the right, top above (the front
        // corner is x 0, z 0). That's why the crafting table shows its tools on both sides and a furnace faces left.
        static double[] P(double x, double y, double z) {
            double[] C = {8, 8.6}, L = {1.05, 4.75}, R = {14.95, 4.75}, BC = {8, 15.4};
            double a = x / 16, b = z / 16, c = (16 - y) / 16;
            return new double[]{C[0] + a * (L[0] - C[0]) + b * (R[0] - C[0]) + c * (BC[0] - C[0]), C[1] + a * (L[1] - C[1]) + b * (R[1] - C[1]) + c * (BC[1] - C[1])};
        }

        String resolve(java.util.Map<String, String> tex, String key) {
            String v = tex.get(key);
            for (int i = 0; i < 8 && v != null && v.startsWith("#"); i++) v = tex.get(v.substring(1));
            return v;
        }

        BufferedImage texImg(String ref) {
            String ns = ref.contains(":") ? ref.substring(0, ref.indexOf(':')) : "minecraft", p = ref.substring(ref.indexOf(':') + 1);
            Path f = mc.resolve("assets/" + ns + "/textures/" + p + ".png");
            return Files.exists(f) ? img(f) : null;
        }

        void face(BufferedImage out, float k, java.util.Map<String, String> tex, com.google.gson.JsonObject faces, String name, double[] o, double[] a, double[] b, double[] uvDef, float shade) {
            if (!faces.has(name)) return;
            com.google.gson.JsonObject fc = faces.getAsJsonObject(name);
            String t = fc.has("texture") ? fc.get("texture").getAsString() : null;
            if (t == null) return;
            t = t.startsWith("#") ? resolve(tex, t.substring(1)) : t;
            BufferedImage im = t == null ? null : texImg(t);
            if (im == null) return;
            double[] uv = uvDef;
            if (fc.has("uv")) { var u = fc.getAsJsonArray("uv"); uv = new double[]{u.get(0).getAsDouble(), u.get(1).getAsDouble(), u.get(2).getAsDouble(), u.get(3).getAsDouble()}; }
            int tint = -1;
            if (fc.has("tintindex")) tint = t.contains("leaves") || t.contains("vine") ? 0x77AB2F : 0x91BD59;
            int fs = im.getWidth(); // animated strips: first frame
            double ax = a[0] - o[0], ay = a[1] - o[1], bx = b[0] - o[0], by = b[1] - o[1], det = ax * by - ay * bx;
            if (Math.abs(det) < 1e-9) return;
            float S = s * k;
            for (int py = 0; py < out.getHeight(); py++)
                for (int px = 0; px < out.getWidth(); px++) {
                    double gx = (px + 0.5) / S, gy = (py + 0.5) / S, dx = gx - o[0], dy = gy - o[1];
                    double u = (dx * by - dy * bx) / det, v = (ax * dy - ay * dx) / det;
                    if (u < 0 || u >= 1 || v < 0 || v >= 1) continue;
                    double tu = uv[0] + (uv[2] - uv[0]) * u, tv = uv[1] + (uv[3] - uv[1]) * v;
                    int ix = Math.max(0, Math.min(fs - 1, (int) (tu / 16 * fs))), iy = Math.max(0, Math.min(fs - 1, (int) (tv / 16 * fs)));
                    int p = im.getRGB(ix, iy);
                    if ((p >>> 24) < 128) continue;
                    int r = (p >> 16) & 255, gg = (p >> 8) & 255, bb = p & 255;
                    if (tint != -1) { r = r * ((tint >> 16) & 255) / 255; gg = gg * ((tint >> 8) & 255) / 255; bb = bb * (tint & 255) / 255; }
                    out.setRGB(px, py, 0xFF000000 | (Math.round(r * shade) << 16) | (Math.round(gg * shade) << 8) | Math.round(bb * shade));
                }
        }

        static boolean opaque(BufferedImage im) {
            for (int j = 0; j < Math.min(16, im.getHeight()); j++)
                for (int i = 0; i < Math.min(16, im.getWidth()); i++) if ((im.getRGB(i, j) >>> 24) < 255) return false;
            return true;
        }

        // A full block as Minecraft's GUI draws it (isometric cube, top light, left 80%, right 60%). Preview only:
        // in the game MC's item renderer draws the real model.
        void cube(String n, BufferedImage side, float x, float y, int k) {
            Path tp = mc.resolve("assets/minecraft/textures/block/" + n + "_top.png");
            Path sp = mc.resolve("assets/minecraft/textures/block/" + n + "_side.png");
            BufferedImage top = Files.exists(tp) ? img(tp) : side;
            if (Files.exists(sp)) side = img(sp);
            double[] T = {8, 0.9}, Lf = {1.05, 4.75}, R = {14.95, 4.75}, C = {8, 8.6}, BL = {1.05, 11.55}, BR = {14.95, 11.55}, BC = {8, 15.4};
            for (int py = 0; py < 16 * s * k; py++)
                for (int px = 0; px < 16 * s * k; px++) {
                    double gx = (px + 0.5) / (s * k), gy = (py + 0.5) / (s * k);
                    double[] uv;
                    int rgb = -1; float shade = 1f;
                    if ((uv = inv(gx, gy, T, R, Lf)) != null) { rgb = texel(top, uv[0], uv[1]); }
                    else if ((uv = inv(gx, gy, Lf, C, BL)) != null) { rgb = texel(side, uv[0], uv[1]); shade = 0.8f; }
                    else if ((uv = inv(gx, gy, C, R, BC)) != null) { rgb = texel(side, uv[0], uv[1]); shade = 0.6f; }
                    if (rgb == -1) continue;
                    g.setColor(new Color(Math.round(((rgb >> 16) & 255) * shade), Math.round(((rgb >> 8) & 255) * shade), Math.round((rgb & 255) * shade)));
                    g.fillRect(Math.round(x * s) + px, Math.round(y * s) + py, 1, 1);
                }
        }

        static int texel(BufferedImage im, double u, double v) {
            return im.getRGB(Math.min(15, (int) (u * 16)), Math.min(15, (int) (v * 16))) & 0xFFFFFF;
        }

        // Point in the parallelogram o + u*(a-o) + v*(b-o)? Returns {u, v} or null.
        static double[] inv(double x, double y, double[] o, double[] a, double[] b) {
            double ax = a[0] - o[0], ay = a[1] - o[1], bx = b[0] - o[0], by = b[1] - o[1];
            double det = ax * by - ay * bx, dx = x - o[0], dy = y - o[1];
            double u = (dx * by - dy * bx) / det, v = (ax * dy - ay * dx) / det;
            return u >= 0 && u < 1 && v >= 0 && v < 1 ? new double[]{u, v} : null;
        }

        public void fill(float x, float y, int w, int h, int argb) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (argb >>> 24) / 255f));
            g.setColor(new Color(argb & 0xFFFFFF));
            g.fillRect(Math.round(snap(x) * s), Math.round(snap(y) * s), w * s, h * s);
            g.setComposite(AlphaComposite.SrcOver);
        }

        public void vanillaSprite(String path, float x, float y, int w, int h) {
            BufferedImage im = img(mc.resolve("assets/minecraft/textures/gui/sprites/" + path + ".png"));
            blit(im, snap(x), snap(y), 0, 0, Math.min(w, im.getWidth()), Math.min(h, im.getHeight()), 1, 1, 0xFFFFFF);
        }

        public int[] pixels(String name) {
            BufferedImage im = img(tex(name));
            return im.getRGB(0, 0, im.getWidth(), im.getHeight(), null, 0, im.getWidth());
        }

        float ox, oy;

        public void beginPixels(float x, float y) { ox = snap(x); oy = snap(y); }

        public void pixel(int px, int py, int argb) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (argb >>> 24) / 255f));
            g.setColor(new Color(argb & 0xFFFFFF));
            g.fillRect(Math.round((ox + px) * s), Math.round((oy + py) * s), s, s);
            g.setComposite(AlphaComposite.SrcOver);
        }

        public void endPixels() {}

        public void clip(int x0, int y0, int x1, int y1) { g.setClip(x0 * s, y0 * s, (x1 - x0) * s, (y1 - y0) * s); }

        public void endClip() { g.setClip(null); }

        void vanilla(String sprite, int x, int y) {
            BufferedImage im = img(mc.resolve("assets/minecraft/textures/gui/sprites/hud/" + sprite + ".png"));
            blit(im, x, y, 0, 0, im.getWidth(), im.getHeight(), 1, 1, 0xFFFFFF);
        }

        void item(String path, int x, int y) {
            BufferedImage im = img(mc.resolve("assets/minecraft/textures/" + path + ".png"));
            blit(im, x, y, 0, 0, 16, 16, 1, 1, 0xFFFFFF);
        }
    }

    // A plain scene: background, hotbar, hearts, food (+ off-hand slot and attack indicator when asked).
    static void scene(Canvas c, HudFrame f) {
        c.g.setColor(new Color(0x7A5A3C));
        c.g.fillRect(0, 0, c.out.getWidth(), c.out.getHeight());
        c.g.setColor(new Color(0x6E5034));
        for (int y = 0; y < c.out.getHeight(); y += 4 * c.s) c.g.fillRect(0, y, c.out.getWidth(), c.s);
        c.vanilla("hotbar", f.hotbarX, f.hotbarY);
        c.vanilla("hotbar_selection", f.hotbarX - 1, f.hotbarY - 1);
        c.item("item/iron_sword", f.hotbarX + 3, f.hotbarY + 3);
        c.item("item/bread", f.hotbarX + 23, f.hotbarY + 3);
        if (f.offhandShows) {
            if (f.offhandLeft) { c.vanilla("hotbar_offhand_left", f.hotbarX - 29, f.hotbarY - 1); c.item("block/torch", f.hotbarX - 26, f.hotbarY + 3); }
            else { c.vanilla("hotbar_offhand_right", f.hotbarX + 182, f.hotbarY - 1); c.item("block/torch", f.hotbarX + 192, f.hotbarY + 3); }
        }
        if (f.attackIndicatorHotbar) {
            int x = f.offhandLeft ? f.hotbarX + 182 + 6 : f.hotbarX - 22;
            c.vanilla("hotbar_attack_indicator_background", x, f.screenH - 20);
        }
        int hy = f.screenH - 39;
        for (int i = 0; i < 10; i++) {
            c.vanilla("heart/container", f.hotbarX + i * 8, hy);
            c.vanilla("heart/full", f.hotbarX + i * 8, hy);
            c.vanilla("food_empty", f.hotbarX + 181 - 9 - i * 8, hy);
            c.vanilla("food_full", f.hotbarX + 181 - 9 - i * 8, hy);
        }
    }

    public static void main(String[] args) throws Exception {
        mc = Path.of(args[0]);
        ours = Path.of(args[1]);
        Path out = Path.of(args[2]);
        Files.createDirectories(out);
        loadFont();
        String sc = args[3];
        if (sc.equals("flash")) flash(out);
        else if (sc.equals("scales")) scales(out);
        else if (sc.equals("status")) status(out);
        else if (sc.equals("bounty")) bounty(out);
        else if (sc.equals("toasts")) toasts(out);
        else if (sc.equals("trade1")) trade1(out, Path.of(args[4]));
        else if (sc.equals("tabanim")) tabanim(out, Path.of(args[4]));
        else if (sc.equals("trade3")) trade3(out, Path.of(args[4]), Path.of(args[5]), Path.of(args[6]));
        else if (sc.equals("bignums")) bignums(out, Path.of(args[4]), Path.of(args[5]));
        else if (sc.equals("trade4")) trade4(out, Path.of(args[4]), Path.of(args[5]));
        else if (sc.equals("trade5")) trade5(out, Path.of(args[4]), Path.of(args[5]));
        else if (sc.equals("bank1")) bank1(out);
        else if (sc.equals("stall")) stall(out);
        else if (sc.equals("engraver")) engraver(out);
        else if (sc.equals("outfitter")) outfitter(out);
        else if (sc.equals("tips")) tips(out);
        else if (sc.equals("bank2")) bank2(out);
        else if (sc.equals("items")) items(out, args[4].split(","));
        else if (sc.equals("trade2")) trade2(out, Path.of(args[4]), Path.of(args[5]), mc);
    }

    // Gain +64, loss -250, then two close gains (+25, +10) that add up and grow the number from 9,990 to 10,025.
    static void flash(Path out) throws Exception {
        int scale = 3, W = 427, H = 240;
        BalanceHud hud = new BalanceHud();
        hud.set(12416, true, 0);
        int frameMs = 40;
        int n = 0;
        for (long t = 0; t <= 16500; t += frameMs) {
            if (t == 200) hud.set(12480, false, t);
            if (t == 5600) hud.set(12230, false, t);
            if (t == 10800) hud.set(9990, true, t);
            if (t == 11000) hud.set(10015, false, t);
            if (t == 11600) hud.set(10025, false, t);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            HudFrame f = HudFrame.of(W, H);
            scene(c, f);
            hud.render(c, f, t);
            int cx0 = (f.hotbarX - 72) * scale, cy0 = (H - 50) * scale;
            BufferedImage crop = img.getSubimage(cx0, cy0, 132 * scale, 50 * scale);
            ImageIO.write(crop, "png", out.resolve(String.format("f%04d.png", n++)).toFile());
        }
        System.out.println("frames " + n);
    }

    // AFK on, idle, wake; then the login streak (day 11, no roll); then the streak paying 11 -> 12 with armor on (row above
    // the hearts), and a missed-days drop 12 -> 10.
    static void status(Path out) throws Exception {
        int scale = 3, W = 427, H = 240;
        StatusLeftHud st = new StatusLeftHud();
        int n = 0;
        for (long t = 0; t <= 23000; t += 40) {
            if (t == 200) st.setAfk(true, t);
            if (t == 4600) st.setAfk(false, t);
            if (t == 5800) st.setStreak(11, 11, false, t);
            if (t == 12200) st.setStreak(12, 11, true, t);
            if (t == 18600) st.setStreak(10, 12, true, t);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            HudFrame f = HudFrame.of(W, H);
            boolean armor = t >= 12000;
            f.leftHeight = armor ? 59 : 49;
            scene(c, f);
            if (armor) for (int i = 0; i < 10; i++) c.vanilla("armor_full", f.hotbarX + i * 8, H - 49);
            st.render(c, f, t);
            BufferedImage crop = img.getSubimage((f.hotbarX - 8) * scale, (H - 74) * scale, 110 * scale, 52 * scale);
            ImageIO.write(crop, "png", out.resolve(String.format("f%04d.png", n++)).toFile());
        }
        System.out.println("frames " + n);
    }

    // Lock-on at 500, close call A (watched), pot rises to 750, close call B (searched), shot away on timeout,
    // then a 1,250 bounty locks on and is cancelled (dissolve).
    static void bounty(Path out) throws Exception {
        int scale = 3, W = 427, H = 240;
        BountyHud b = new BountyHud();
        int n = 0;
        for (long t = 0; t <= 18000; t += 40) {
            if (t == 200) b.set(500L, null, t);
            if (t == 2000) b.forceCall(true, t);
            if (t == 6200) b.set(750L, null, t);
            if (t == 8000) b.forceCall(false, t);
            if (t == 12800) b.set(null, "expired", t);
            if (t == 14400) b.set(1250L, null, t);
            if (t == 16400) b.set(null, "cancelled", t);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            HudFrame f = HudFrame.of(W, H);
            f.leftHeight = f.rightHeight = 49; // after the hearts and food rows
            scene(c, f);
            b.render(c, f, t);
            BufferedImage crop = img.getSubimage((f.hotbarX + 70) * scale, (H - 66) * scale, 120 * scale, 44 * scale);
            ImageIO.write(crop, "png", out.resolve(String.format("f%04d.png", n++)).toFile());
        }
        System.out.println("frames " + n);
    }

    // Toasts through ToastLayout: quest reward, weekly stock (waits for the first to land), a vanilla advancement toast,
    // the bounty toast and the streak toast. Each stays 5 s after landing, like vanilla.
    static final class PToast {
        ToastData d; boolean vanilla; long hold = 5000; long landedAt = -1;
    }

    static ToastData td(String kind, String icon, String title, String text) {
        ToastData d = new ToastData(); d.kind = kind; d.icon = icon; d.title = title; d.text = text; return d;
    }

    static void toasts(Path out) throws Exception {
        int scale = 3, W = 427, H = 240;
        ToastLayout<PToast> layout = new ToastLayout<>();
        java.util.ArrayDeque<PToast> q = new java.util.ArrayDeque<>();
        int n = 0;
        for (long t = 0; t <= 15000; t += 40) {
            final long now = t;
            if (t == 200) { PToast p = new PToast(); p.d = td("marks_in", "minecraft:book", "Quest reward", "+250 M"); q.add(p); }
            if (t == 320) { PToast p = new PToast(); p.d = td("info", "minecraft:clock", "Weekly stock", "New stock is in."); q.add(p); }
            if (t == 440) { PToast p = new PToast(); p.vanilla = true; p.d = td("", "minecraft:diamond", "Advancement Made!", "Diamonds!"); q.add(p); }
            if (t == 2400) { PToast p = new PToast(); p.d = td("bounty", "target", "Bounty on your head!", "750 M, set by Steve"); q.add(p); }
            if (t == 6600) { PToast p = new PToast(); ToastData d = new ToastData(); d.kind = "streak"; d.day = 12; d.weekPos = 7; d.reward = 80; p.d = d; q.add(p); }
            if (t == 6700) { PToast p = new PToast(); p.d = td("marks_in", "coin", "Playtime pay", "+15 M"); q.add(p); }
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            c.g.setColor(new Color(0x78A8E8)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            c.g.setColor(Color.WHITE); c.g.fillRect(250 * scale, 120 * scale, 40 * scale, 8 * scale); c.g.fillRect(330 * scale, 60 * scale, 50 * scale, 8 * scale);
            layout.render(W, q, new ToastLayout.Adapter<>() {
                public int width(PToast p) { return 160; }
                public int slots(PToast p) { return 1; }
                public boolean render(PToast p, float x, float y, long since) {
                    ToastLayout<PToast>.Entry e = layout.find(p);
                    boolean landed = e != null && e.landed(now);
                    Shifted sh = new Shifted(c, x, y);
                    if (p.vanilla) {
                        sh.vanillaSprite("toast/advancement", 0, 0, 160, 32);
                        sh.text("Advancement Made!", 30, 7, 0xFFFFFF00, 0xFF3F3F00);
                        sh.text("Diamonds!", 30, 18, 0xFFFFFFFF);
                        sh.item("minecraft:diamond", 1, 8, 8);
                    } else {
                        ToastArt.render(sh, p.d, landed ? since : -1);
                    }
                    return landed && since >= p.hold;
                }
                public void sound(PToast p, boolean in) {}
            }, now);
            BufferedImage crop = img.getSubimage((W - 180) * scale, 0, 180 * scale, 200 * scale);
            ImageIO.write(crop, "png", out.resolve(String.format("f%04d.png", n++)).toFile());
        }
        System.out.println("frames " + n);
    }

    // A canvas moved to a toast's position (the game does this with the pose stack).
    static final class Shifted implements HudCanvas {
        final Canvas c; final float ox, oy;
        Shifted(Canvas c, float ox, float oy) { this.c = c; this.ox = c.snap(ox); this.oy = oy; }
        public int guiScale() { return c.guiScale(); }
        public int width(String t) { return c.width(t); }
        public void text(String t, float x, float y, int argb) { c.text(t, ox + x, oy + y, argb); }
        public void text(String t, float x, float y, int argb, int sh) { c.text(t, ox + x, oy + y, argb, sh); }
        public boolean item(String id, int count, float x, float y) { return c.item(id, count, ox + x, oy + y); }
        public boolean item(String id, int count, float x, float y, int k) { return c.item(id, count, ox + x, oy + y, k); }
        public boolean itemScaled(String id, float x, float y, float k) { return c.itemScaled(id, ox + x, oy + y, k); }
        public void face(String u, String n, float x, float y, float sh) { c.face(u, n, ox + x, oy + y, sh); }
        public void vanillaSprite(String p, float x, float y, int w, int h) { c.vanillaSprite(p, ox + x, oy + y, w, h); }
        public void sprite(String n, float x, float y, int u, int v, int w, int h, int tw, int th, float ds, float a, int rgb) { c.sprite(n, ox + x, oy + y, u, v, w, h, tw, th, ds, a, rgb); }
        public int[] pixels(String n) { return c.pixels(n); }
        public void beginPixels(float x, float y) { c.beginPixels(ox + x, oy + y); }
        public void pixel(int px, int py, int argb) { c.pixel(px, py, argb); }
        public void endPixels() { c.endPixels(); }
        public void clip(int x0, int y0, int x1, int y1) { c.clip((int) ox + x0, (int) oy + y0, (int) ox + x1, (int) oy + y1); }
        public void endClip() { c.endClip(); }
    }

    static com.google.gson.JsonObject json(Path p) throws Exception {
        return com.google.gson.JsonParser.parseString(Files.readString(p)).getAsJsonObject();
    }

    static llmarks.client.ui.Layout layout(String folder) throws Exception {
        Path d = ours.getParent().resolve(folder);
        return new llmarks.client.ui.Layout(folder, json(d.resolve("layout.json")), json(d.resolve("sizes.json")));
    }

    // Trade step 1: the static screen from the server's sample model, sell and buy, GUI scale 2 and 3, a few hovers.
    static void trade1(Path out, Path sample) throws Exception {
        com.google.gson.JsonObject env = json(sample);
        com.google.gson.JsonObject model = env.getAsJsonObject("model");
        String[][] shots = {{"sell", "2", "-1", "-1", "side:all"}, {"buy", "2", "-1", "-1", "side:all"}, {"sell", "3", "-1", "-1", "top:ores"}, {"sell", "2", "205", "60", "side:all"}, {"sell", "2", "-1", "-1", "side:favs"}, {"sell", "3", "-1", "-1", "side:favs"}, {"sell", "2", "-1", "-1", "side:all"}};
        for (int k = 0; k < shots.length; k++) {
            int scale = Integer.parseInt(shots[k][1]);
            int W = 360, H = 250;
            com.google.gson.JsonObject m = model.deepCopy();
            m.addProperty("mode", shots[k][0]);
            if (shots[k][0].equals("buy")) {
                com.google.gson.JsonArray st = new com.google.gson.JsonArray();
                for (String[] t : new String[][]{{"all", "minecraft:chest"}, {"favs", "minecraft:nether_star"}, {"weekly", "minecraft:clock"}, {"builder", "minecraft:bricks"}}) {
                    com.google.gson.JsonObject o = new com.google.gson.JsonObject(); o.addProperty("id", t[0]); o.addProperty("icon", t[1]); st.add(o);
                }
                m.add("sideTabs", st);
            }
            llmarks.client.ui.TradeView v = new llmarks.client.ui.TradeView(layout("trade"), (a, f) -> {}, STAND_IN);
            v.setModel(m);
            java.nio.file.Path catP = sample.resolveSibling("trader-catalog-" + shots[k][0] + ".json");
            if (java.nio.file.Files.exists(catP)) { com.google.gson.JsonObject ce = json(catP); v.setCatalog(shots[k][0], ce.has("rows") ? ce : ce.getAsJsonObject("env")); }
            v.setOpenTab(shots[k][4]);
            if (k == 6) v.previewState("enchanted netherite pickaxe", "az", 0);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            int ox = (W - 340) / 2, oy = (H - 233) / 2;
            int mx = Integer.parseInt(shots[k][2]), my = Integer.parseInt(shots[k][3]);
            v.render(c, W, H, mx < 0 ? -1000 : ox + mx, my < 0 ? -1000 : oy + my, 0);
            ImageIO.write(img, "png", out.resolve("t" + k + ".png").toFile());
        }
    }

    // Tab switch animation frames: a top tab (Ores -> Combat) and a side tab (All -> Favourites), every 15 ms.
    static void tabanim(Path out, Path sample) throws Exception {
        com.google.gson.JsonObject env = json(sample);
        String[][] runs = {{"top:tech", "top:blocks", "a"}, {"side:all", "side:favs", "b"}};
        for (String[] r : runs) {
            com.google.gson.JsonObject m = env.getAsJsonObject("model").deepCopy();
            m.addProperty("mode", "sell");
            llmarks.client.ui.TradeView v = new llmarks.client.ui.TradeView(layout("trade"), (a2, f) -> {}, STAND_IN);
            v.setModel(m);
            java.nio.file.Path catP = sample.resolveSibling("trader-catalog-sell.json");
            com.google.gson.JsonObject ce = json(catP); v.setCatalog("sell", ce.has("rows") ? ce : ce.getAsJsonObject("env"));
            v.setOpenTab(r[0]);
            int W = 360, H = 250, scale = 3;
            for (int f = -1; f <= 20; f++) {
                long t = f < 0 ? 1985 : 2000 + f * 15L;
                if (f == 0) v.previewTab(r[1], 2000);
                BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
                Canvas c = new Canvas(img, scale);
                c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
                v.render(c, W, H, -1000, -1000, t);
                ImageIO.write(img, "png", out.resolve(r[2] + (f < 0 ? "pre" : String.format("%02d", f)) + ".png").toFile());
            }
        }
    }

    // The Engraver (his spec Dec 28): states on the approved anvil with the steel tray, at the x16 prices.
    static void engraver(Path out) throws Exception {
        String inv = "'inventory':{'slots':[{'slot':0,'id':'minecraft:diamond_sword','count':1,'name':'Diamond Sword','state':'ok'},{'slot':1,'id':'minecraft:iron_pickaxe','count':1,'name':'Iron Pickaxe','state':'ok'},"
                + "{'slot':2,'id':'minecraft:bread','count':23,'name':'Bread','state':'ok'},{'slot':3,'id':'minecraft:golden_apple','count':2,'name':'Golden Apple','state':'ok'},{'slot':7,'id':'minecraft:bow','count':1,'name':'Bow','state':'ok'},{'slot':8,'id':'minecraft:arrow','count':48,'name':'Arrow','state':'ok'},"
                + "{'slot':9,'id':'minecraft:name_tag','count':1,'name':'Name Tag','state':'ok'},{'slot':10,'id':'minecraft:iron_ingot','count':32,'name':'Iron Ingot','state':'ok'},{'slot':11,'id':'minecraft:diamond','count':5,'name':'Diamond','state':'ok'},"
                + "{'slot':13,'id':'minecraft:paper','count':1,'name':'Bank Note','state':'no','why':'Bank notes can~t be renamed'},{'slot':18,'id':'minecraft:golden_carrot','count':12,'name':'Golden Carrot','state':'ok'},{'slot':20,'id':'minecraft:emerald','count':9,'name':'Emerald','state':'ok'},{'slot':31,'id':'minecraft:book','count':3,'name':'Book','state':'ok'}]}";
        String sword = "'item':{'slot':0,'id':'minecraft:diamond_sword','stack':'','count':1,'name':'Diamond Sword','customName':'','ok':true}";
        String btnsOk = "'buttons':[{'id':'tag','state':'ok','tooltip':['Buy a name tag for 320 M','You~ll have 186,880 M left']},{'id':'clear','state':'ok','tooltip':['Clear the name (free)']},{'id':'undo','state':'disabled'},{'id':'rename','state':'ok','tooltip':['Rename for 400 M','You~ll have 186,800 M left']}]";
        String btnsPoor = "'buttons':[{'id':'tag','state':'ok'},{'id':'clear','state':'ok'},{'id':'undo','state':'disabled'},{'id':'rename','state':'poor','tooltip':['Rename for 400 M','You need 250 more']}]";
        String btnsUndo = "'buttons':[{'id':'tag','state':'ok'},{'id':'clear','state':'ok'},{'id':'undo','state':'ok','tooltip':['Undo: refunds 400 M']},{'id':'rename','state':'ok','tooltip':['Rename for 400 M','You~ll have 12,344,878 M left']}]";
        Object[][] shots = {
                // name, model, typed name, focused, notice, mouse x/y on the anvil (-1 none), time after the model
                {"e0_empty", "{'v':1,'screen':'engraver','balance':187200,'price':400,'tagPrice':320,'maxName':50," + inv + ",'buttons':[{'id':'tag','state':'ok'},{'id':'clear','state':'disabled'},{'id':'undo','state':'disabled'},{'id':'rename','state':'disabled'}]}", "", false, null, -1, -1, 2000L},
                {"e1_typing", "{'v':1,'screen':'engraver','balance':187200,'price':400,'tagPrice':320,'maxName':50," + sword + "," + inv + "," + btnsOk + "}", "Edgebreaker", true, null, 290, 50, 2000L},
                {"e2_poor", "{'v':1,'screen':'engraver','balance':150,'price':400,'tagPrice':320,'maxName':50," + sword + "," + inv + "," + btnsPoor + "}", "Edgebreaker", true, "{'kind':'err','text':'Not enough Marks'}", -1, -1, 100L},
                {"e3_done", "{'v':1,'screen':'engraver','balance':12345678,'price':400,'tagPrice':320,'maxName':50,'item':{'slot':0,'id':'minecraft:diamond_sword','stack':'','count':1,'name':'Edgebreaker','customName':'Edgebreaker','ok':true}," + inv + "," + btnsUndo + ",'undo':{'msLeft':10000,'refund':400}}", "Edgebreaker", false, "{'kind':'ok','text':'Renamed to Edgebreaker'}", -1, -1, 80L},
                {"e4_undo_tip", "{'v':1,'screen':'engraver','balance':12345678,'price':400,'tagPrice':320,'maxName':50,'item':{'slot':0,'id':'minecraft:diamond_sword','stack':'','count':1,'name':'Edgebreaker','customName':'Edgebreaker','ok':true}," + inv + "," + btnsUndo + ",'undo':{'msLeft':10000,'refund':400}}", "The Very Long Name Of The Sword Of Ages", true, null, 188, 50, 4200L},
                {"e5_note_tip", "{'v':1,'screen':'engraver','balance':187200,'price':400,'tagPrice':320,'maxName':50," + sword + "," + inv + "," + btnsOk + "}", "Edgebreaker", true, null, 225, 145, 2000L},
                // an item picked up from the tray (slot 11, diamonds) and held over the anvil's input slot
                {"e6_carry", "{'v':1,'screen':'engraver','balance':187200,'price':400,'tagPrice':320,'maxName':50," + inv + ",'buttons':[{'id':'tag','state':'ok'},{'id':'clear','state':'disabled'},{'id':'undo','state':'disabled'},{'id':'rename','state':'disabled'}]}", "", false, null, 140, 26, 2000L},
                // hovering a tray item: in game the game's own full tooltip; the preview draws the stand-in
                {"e7_tray_tip", "{'v':1,'screen':'engraver','balance':187200,'price':400,'tagPrice':320,'maxName':50," + sword + "," + inv + "," + btnsOk + "}", "Edgebreaker", true, null, 172, 145, 2000L},
        };
        for (Object[] sh : shots) {
            int W = 480, H = 270, scale = 3;   // Auto GUI scale on a 1080p screen (480 x 270)
            llmarks.client.ui.EngraverView v = new llmarks.client.ui.EngraverView(layout("engraver"), (a2, f) -> {});
            BufferedImage img0 = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            v.render(new Canvas(img0, scale), W, H, -1000, -1000, 9000);
            v.setModel(J((String) sh[1]));
            v.previewName((String) sh[2], (Boolean) sh[3]);
            v.render(new Canvas(img0, scale), W, H, -1000, -1000, 10000);
            if (sh[4] != null) v.setNotice(J((String) sh[4]), null);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            int ox = W / 2 - 227, oy = (H - 220) / 2 - 15;
            int mx = (Integer) sh[5], my = (Integer) sh[6];
            if (sh[0].equals("e6_carry")) {   // press on the diamonds (tray slot 11), then move to the anvil slot
                float[] p = v.slotPosPublic(11);
                v.mouseClicked(p[0] + 8, p[1] + 8, 0);
            }
            v.render(c, W, H, mx < 0 ? -1000 : ox + mx, my < 0 ? -1000 : oy + my, 10000 + (Long) sh[7]);
            ImageIO.write(img, "png", out.resolve(sh[0] + ".png").toFile());
        }
    }


    // The Outfitter (approved wardrobe, Dec 25): tabs, tags, mirror, button bar, confirm, strip, at his x4 prices.
    static void outfitter(Path out) throws Exception {
        String titles = "'titles':[{'id':'wanderer','name':'Wanderer','rgb':[176,226,255],'kind':'marks','price':4000,'state':'owned','tip':'A title shown before your name in chat and above your head.'},"
                + "{'id':'wayfarer','name':'Wayfarer','rgb':[96,226,196],'kind':'marks','price':16000,'state':'worn','tip':'A title shown before your name in chat and above your head.'},"
                + "{'id':'sweetpea','name':'Sweetpea','rgb':[255,166,210],'kind':'marks','price':4000,'state':'buy','tip':'A title shown before your name in chat and above your head.'},"
                + "{'id':'legend','name':'Legend','rgb':[255,170,0],'kind':'marks','price':60000,'state':'buy','tip':'A title shown before your name in chat and above your head.'},"
                + "{'id':'chicken_whisperer','name':'Chicken Whisperer','rgb':[255,168,136],'kind':'marks','price':6000,'state':'buy','tip':'A title shown before your name in chat and above your head.'},"
                + "{'id':'lost_again','name':'Lost Again','rgb':[160,236,128],'kind':'marks','price':4000,'state':'buy'},"
                + "{'id':'bounty_hunter','name':'Bounty Hunter','rgb':[236,222,190],'kind':'earned','state':'locked','how':'claim 5 bounties'},"
                + "{'id':'slayer','name':'Slayer','rgb':[226,64,56],'kind':'earned','state':'locked','how':'defeat the weekly boss'}]";
        String colors = "'colors':[{'id':'white','name':'White','rgb':[255,255,255],'price':0,'state':'worn'},{'id':'gold','name':'Gold','rgb':[255,170,0],'price':12000,'state':'owned'},"
                + "{'id':'aqua','name':'Aqua','rgb':[85,255,255],'price':6000,'state':'buy'},{'id':'red','name':'Red','rgb':[255,85,85],'price':12000,'state':'buy'},"
                + "{'id':'green','name':'Green','rgb':[85,255,85],'price':6000,'state':'buy','tip':'Your name in this colour in chat and the TAB list.'},{'id':'light_purple','name':'Light purple','rgb':[255,85,255],'price':12000,'state':'buy'}]";
        String joins = "'joins':[{'id':'wandered','text':'{name} wandered in','price':4000,'state':'owned'},{'id':'hopped','text':'{name} hopped in','price':4000,'state':'buy'},"
                + "{'id':'edge','text':'{name} is back from the edge of the map','price':14000,'state':'buy'},{'id':'valuables','text':'{name} is back. Hide your valuables.','price':20000,'state':'buy'},{'id':'static','text':'Static crackles. {name} is back.','price':14000,'state':'buy'}]";
        String trails = "'trails':[{'id':'sprout','name':'Sprout','particle':'minecraft:happy_villager','price':12000,'state':'buy','tip':'Green sparkles at your feet while you walk.'},"
                + "{'id':'embers','name':'Embers','particle':'minecraft:flame','price':24000,'state':'buy','tip':'Small flames and smoke at your feet while you walk.'},{'id':'t_bubbles','name':'Bubbles','price':12000,'state':'buy'},{'id':'t_glyphs','name':'Glyphs','particle':'minecraft:enchant','price':32000,'state':'buy'},{'id':'t_snowfall','name':'Snowfall','particle':'minecraft:snowflake','price':16000,'state':'buy'},{'id':'t_ash','name':'Ash','particle':'minecraft:white_ash','price':16000,'state':'buy'},{'id':'t_wildflowers','name':'Wildflowers','particle':'llfixes:wildflower','price':16000,'state':'buy'},"
                + "{'id':'snowfall','name':'Snowfall','price':16000,'state':'buy'},{'id':'notes','name':'Notes','price':16000,'state':'buy'}]";
        String base = "{'v':1,'bal':18450,'me':'itsairo','lists':{" + titles + "," + colors + "," + joins + "," + trails + ",'statues':[]},'statuesWip':true";
        Object[][] shots = {
                // name, model, tab, pick, yaw, confirm, notice, mouse x/y on the wardrobe (-1 none)
                {"o1_titles", base + "}", "titles", "sweetpea", 0f, false, null, -1, -1},
                {"o2_colors_tip", base + "}", "colors", "gold", 0f, false, null, 150, 160},
                {"o3_joins_bought", base + ",'undo':{'id':'hopped','tab':'joins','ms':9000}}", "joins", "edge", 0f, false, "{'kind':'ok','text':'Bought. It plays when you join.'}", -1, -1},
                {"o4_trails", base + "}", "trails", "embers", 0.45f, false, null, -1, -1},
                {"o15_snowfall", base + "}", "trails", "t_snowfall", 0.5f, false, null, -1, -1},
                {"o16_ash", base + "}", "trails", "t_ash", -0.4f, false, null, -1, -1},
                {"o17_bought_strip", base + "}", "trails", "t_ash", 0f, false, "{'kind':'ok','text':'Bought Moonbeam'}", -1, -1},
                {"o14_glyphs_turned", base + "}", "trails", "t_glyphs", -0.5f, false, null, -1, -1},
                {"o18_bubbles", base + "}", "trails", "t_bubbles", 0.5f, false, null, -1, -1},
                {"o19_glyphs", base + "}", "trails", "t_glyphs", 0.5f, false, null, -1, -1},
                {"o20_wildflowers", base + "}", "trails", "t_wildflowers", 0.5f, false, null, -1, -1},
                {"o5_statues", base + "}", "statues", null, 0f, false, null, -1, -1},
                {"o6_confirm", base + "}", "titles", "chicken_whisperer", 0f, true, null, -1, -1},
                {"o7_poor", base + "}", "titles", "legend", 0f, false, "{'kind':'err','text':'Not enough Marks'}", -1, -1},
                {"o8_tab_tip", base + "}", "titles", "bounty_hunter", 0f, false, null, 112, 48},
                {"o9_slayer", base + "}", "titles", "slayer", 0f, false, null, -1, -1},
                {"o10_worn", base + "}", "titles", "wayfarer", 0f, false, null, -1, -1},
                {"o10_switch_tip", base + "}", "titles", "wayfarer", 0f, false, null, 318, 302},
                {"o11_hidden", base + ",'titleHidden':true}", "titles", "wayfarer", 0f, false, "{'kind':'ok','text':'Your title is hidden above your name'}", -1, -1},
                {"o12_hidden_colors", base + ",'titleHidden':true}", "colors", "gold", 0f, false, null, -1, -1},
                {"o13_tab_hover", base + "}", "titles", "wayfarer", 0f, false, null, 140, 40},
        };
        for (Object[] sh : shots) {
            int W = 400, H = 360, scale = 2;
            llmarks.client.ui.OutfitterView v = new llmarks.client.ui.OutfitterView(layout("outfitter"), new llmarks.client.ui.OutfitterView.Host() {
                public void act(String a, com.google.gson.JsonObject f) {}
                public void mirror(HudCanvas c, int x0, int y0, int x1, int y1, float cx, float feet, float sc, float yaw, boolean walking) {
                    // stand-in for the 3D player the game draws here
                    float u = sc * 1.8f / 32f, k = (float) Math.abs(Math.cos(Math.toRadians(yaw))) * 0.75f + 0.25f;
                    int[][] parts = {{-4, 24, 8, 8, 0xC8946E}, {-4, 12, 8, 12, 0x2FA4A8}, {-8, 12, 4, 12, 0xC8946E}, {4, 12, 4, 12, 0xC8946E}, {-4, 0, 4, 12, 0x3A3A9A}, {0, 0, 4, 12, 0x34348A}};
                    c.clip(x0, y0, x1, y1);
                    for (int[] p : parts) c.fill(Math.round(cx + p[0] * u * k), Math.round(feet - (p[1] + p[3]) * u), Math.round(p[2] * u * k), Math.round(p[3] * u), 0xFF000000 | p[4]);
                    c.fill(Math.round(cx - 4 * u * k), Math.round(feet - 32 * u), Math.round(8 * u * k), Math.round(3 * u), 0xFF4A2E1A);
                    c.endClip();
                }
            });
            BufferedImage img0 = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            v.render(new Canvas(img0, scale), W, H, -1000, -1000, 9000);
            v.setModel(J((String) sh[1]));
            v.previewTab((String) sh[2], (String) sh[3], (Float) sh[4], (Boolean) sh[5]);
            v.render(new Canvas(img0, scale), W, H, -1000, -1000, 9500);
            if (sh[6] != null) v.setNotice(J((String) sh[6]));
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            int ox = Math.round((W - 381) / 2f) - 2, oy = Math.round((H - 347) / 2f) - 1;
            int mx = (Integer) sh[7], my = (Integer) sh[8];
            v.render(c, W, H, mx < 0 ? -1000 : ox + mx, my < 0 ? -1000 : oy + my, 10200);
            ImageIO.write(img, "png", out.resolve(sh[0] + ".png").toFile());
        }
    }

    // Item tooltips (his spec Dec 28), drawn as ItemTips draws them in the game: frame 2 px, 2 px padding, lines 10 px apart.
    static void tips(Path out) throws Exception {
        int W = 240, H = 200, scale = 4;
        BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
        Canvas c = new Canvas(img, scale);
        c.g.setColor(new Color(0x5A7A4A)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
        llmarks.client.ui.Layout bank = layout("bank"), trade = layout("trade");
        Object[][] tts = {
                {bank, "tooltip_9slice", 7, 4, 4, new String[]{"Bank Note - 7,500 M", "Serial K3QD-9XTW-2MBA", "Right-click the Banker or use /deposit"}, new int[]{0xFFD66E, 0xAAAAAA, 0x808696}},
                {bank, "tooltip_void_9slice", 7, 4, 50, new String[]{"Void Note", "Already used or not genuine. Worth nothing."}, new int[]{0xFF5555, 0xAAAAAA}},
                {trade, "tooltip", 16, 4, 82, new String[]{"Oak Planks|| (Build-only)", "Builder's stock: for building only.", "Can't be crafted with, used, or broken", "by machines."}, new int[]{0xFFFFFF, 0xAAAAAA, 0xAAAAAA, 0xAAAAAA}},
        };
        for (Object[] t : tts) {
            llmarks.client.ui.Layout L = (llmarks.client.ui.Layout) t[0];
            String[] ls = (String[]) t[5]; int[] cs = (int[]) t[6];
            int tw = 0;
            for (String l : ls) tw = Math.max(tw, c.width(l.replace("||", "")));
            int w = tw + 1 + 8, h = 10 * ls.length - 2 + 8, x = (Integer) t[3], y = (Integer) t[4];
            L.nine(c, (String) t[1], x, y, w, h, 3);
            for (int i = 0; i < ls.length; i++) {
                String l = ls[i];
                if (l.contains("||")) { String[] p2 = l.split("\\|\\|"); c.text(p2[0], x + 4, y + 4 + 10 * i, 0xFF000000 | cs[i]); c.text(p2[1], x + 4 + c.width(p2[0]), y + 4 + 10 * i, 0xFFEC926C); }
                else c.text(l, x + 4, y + 4 + 10 * i, 0xFF000000 | cs[i]);
            }
        }
        // a vanilla tooltip with the value line (vanilla's own box, drawn here as a stand-in)
        String[][] vt = {{"Diamond", "Hold Shift for value"}, {"Diamond", "Value: 128 M · Trader pays 64 M"}};
        for (int k = 0; k < 2; k++) {
            int x = 4, y = 136 + k * 32, w = Math.max(c.width(vt[k][0]), c.width(vt[k][1])) + 8, h = 26;
            c.fill(x + 1, y, w - 2, h, 0xF0100010); c.fill(x, y + 1, w, h - 2, 0xF0100010);
            c.fill(x + 1, y + 1, w - 2, 1, 0xFF5000FF); c.fill(x + 1, y + h - 2, w - 2, 1, 0xFF28007F);
            c.fill(x + 1, y + 1, 1, h - 2, 0xFF5000FF); c.fill(x + w - 2, y + 1, 1, h - 2, 0xFF28007F);
            c.text(vt[k][0], x + 4, y + 4, 0xFF55FFFF);
            if (k == 0) c.text(vt[k][1], x + 4, y + 16, 0xFF787878);
            else { int xx = x + 4; for (String[] seg : new String[][]{{"Value: ", "AAAAAA"}, {"128 M", "FFD66E"}, {" · Trader pays ", "AAAAAA"}, {"64 M", "FFD66E"}}) { c.text(seg[0], xx, y + 16, 0xFF000000 | Integer.parseInt(seg[1], 16)); xx += c.width(seg[0]); } }
        }
        ImageIO.write(img, "png", out.resolve("tips.png").toFile());
    }

    // Market stalls (Trade part 6): buyer, owner, setup, Add a trade steps 1 to 3, close confirm; models as zz_marks_ui_stall.js sends.
    static void stall(Path out) throws Exception {
        String gold = "'give':{'id':'minecraft:gold_ingot','n':16,'stack':'','name':'Gold Ingot'}";
        String iron = "'give':{'id':'minecraft:iron_ingot','n':32,'stack':'','name':'Iron Ingot'}";
        String em2 = "'price':{'kind':'item','id':'minecraft:emerald','n':2,'stack':'','name':'Emerald'}";
        String m12 = "'price':{'kind':'marks','n':12,'text':'12'}";
        String buyer = "{'v':1,'screen':'stall','view':'buyer','title':'Airo~s stall','owner':'Airo','tag':{'state':'open','label':'Open'},'balance':1250,'undo':null,"
                + "'trades':[{'i':0," + gold + "," + em2 + ",'stock':5,'soldOut':false,'stockText':'5'},{'i':1," + iron + "," + m12 + ",'stock':0,'soldOut':true,'stockText':'0'}],'selected':0,"
                + "'panel':{'i':0,'title':'Gold Ingot'," + gold + ",'qty':4,'max':5,'tradesLeft':5,'lines':[{'label':'Per trade','value':'2','icon':'minecraft:emerald'},{'label':'Trades left','value':'5'}],'total':{'kind':'item','id':'minecraft:emerald','stack':'','n':8},'have':30,'button':'buy','note':''},"
                + "'buttons':[{'id':'buy','label':'Buy','state':'ok'},{'id':'undo','label':'Undo','state':'disabled'},{'id':'close','label':'Close','state':'ok'}]}";
        String owner = "{'v':1,'screen':'stall','view':'owner','title':'Your stall','tag':{'state':'open','label':'Open'},'balance':1250,'canAdd':true,"
                + "'trades':[{'i':0," + gold + "," + em2 + ",'stock':5,'soldOut':false,'stockText':'5 left'},{'i':1," + iron + "," + m12 + ",'stock':0,'soldOut':true,'stockText':'0 left'}],'selected':0,"
                + "'ledger':{'earned':342,'earnedText':'342','toCollect':[{'id':'minecraft:emerald','n':12,'stack':'','name':'Emerald'}],'toCollectCount':12,'rent':{'free':true,'text':'First stall free','due':0,'tip':'A second stall pays 500 M/week.'},'tip':'Marks sales pay 5% tax.'},"
                + "'panel':{'i':0,'mode':'restock','title':'Restock'," + gold + ",'qty':3,'max':6,'lines':[{'label':'Per trade','value':'16'},{'label':'Takes','value':'48','icon':'minecraft:gold_ingot'}],'button':'restock','note':'','remove':true},"
                + "'buttons':[{'id':'restock','label':'Restock','state':'ok'},{'id':'remove','label':'Remove trade','state':'ok'},{'id':'add','label':'Add a trade','state':'ok'},{'id':'collect','label':'Collect','state':'ok'},{'id':'close_stall','label':'Close stall','state':'ok'},{'id':'close','label':'Close','state':'ok'}]}";
        String setup = "{'v':1,'screen':'stall','view':'setup','title':'New stall','balance':1250,'canAdd':true,"
                + "'trades':[{'i':0," + gold + "," + em2 + ",'stock':5,'soldOut':false,'stockText':'5 trades'},{'i':1," + iron + "," + m12 + ",'stock':3,'soldOut':false,'stockText':'3 trades'}],'selected':0,"
                + "'info':{'ready':2,'readyText':'2 trades ready','lines':['Stock comes from your inventory','First stall free']},"
                + "'panel':{'i':0,'mode':'stock','title':'Stock'," + gold + ",'qty':5,'max':6,'lines':[{'label':'Price','value':'2','icon':'minecraft:emerald'},{'label':'Takes','value':'80','icon':'minecraft:gold_ingot'}],'button':'open_stall','remove':true,'note':''},"
                + "'buttons':[{'id':'open_stall','label':'Open stall','state':'ok'},{'id':'add','label':'Add a trade','state':'ok'},{'id':'remove','label':'Remove trade','state':'ok'},{'id':'close','label':'Close','state':'ok'}]}";
        String inv = "[{'g':0,'id':'minecraft:gold_ingot','n':96,'stack':'G','name':'Gold Ingot','max':64},{'g':1,'id':'minecraft:iron_ingot','n':64,'stack':'I','name':'Iron Ingot','max':64},{'g':2,'id':'minecraft:diamond','n':12,'stack':'D','name':'Diamond','max':64},{'g':3,'id':'minecraft:emerald','n':30,'stack':'E','name':'Emerald','max':64},{'g':4,'id':'minecraft:apple','n':8,'stack':'A','name':'Apple','max':64},{'g':5,'id':'minecraft:bread','n':20,'stack':'B','name':'Bread','max':64},{'g':6,'id':'minecraft:barrel','n':4,'stack':'R','name':'Barrel','max':64},{'g':7,'id':'minecraft:iron_sword','n':1,'stack':'S','name':'Iron Sword','max':1},{'g':8,'id':'minecraft:potion','n':2,'stack':'P','name':'Potion','max':1}]";
        String btnsAdd = "'buttons':[{'id':'next','label':'Next','state':'ok'},{'id':'add_done','label':'Add trade','state':'disabled'},{'id':'back','label':'Back','state':'ok'},{'id':'add_cancel','label':'Cancel','state':'ok'}]";
        String addG = "'give':{'id':'minecraft:gold_ingot','n':16,'stack':'G','name':'Gold Ingot'}";
        String add1 = "{'v':1,'screen':'stall','view':'add','title':'Add a trade','balance':1250,'step':1,'steps':[{'n':1,'id':'sell','label':'Sell','state':'on'},{'n':2,'id':'price','label':'Price','state':'ok'},{'n':3,'id':'stock','label':'Stock','state':'locked'}],"
                + "'grid':" + inv + ",'selectedStack':'G','panel':{'title':'What to sell'," + addG + ",'qty':16,'max':64,'lines':[{'label':'You have','value':'96'},{'label':'Max trades','value':'6'}],'button':'next'}," + btnsAdd + "}";
        String kinds = "'priceKinds':[{'id':'marks','label':'Marks','state':'ok','note':''},{'id':'item','label':'Item','state':'ok'}]";
        String add2m = "{'v':1,'screen':'stall','view':'add','title':'Add a trade','balance':1250,'step':2,'steps':[{'n':1,'id':'sell','label':'Sell','state':'done'},{'n':2,'id':'price','label':'Price','state':'on'},{'n':3,'id':'stock','label':'Stock','state':'ok'}]," + kinds + ",'priceKind':'marks'," + addG + ","
                + "'grid':" + inv.replace("'max'", "'dim':true,'max'") + ",'panel':{'title':'Gold Ingot'," + addG + ",'qty':12,'max':1000000,'unit':'marks','lines':[{'label':'They pay','value':'12','icon':'marks'},{'label':'You get','value':'11','icon':'marks'}],'tip':'Marks sales pay 5% tax.','button':'next'}," + btnsAdd + "}";
        String want = "[{'id':'minecraft:gold_ingot','n':1,'stack':'g','name':'Gold Ingot'},{'id':'minecraft:iron_ingot','n':1,'stack':'i','name':'Iron Ingot'},{'id':'minecraft:diamond','n':1,'stack':'d','name':'Diamond'},{'id':'minecraft:emerald','n':1,'stack':'e','name':'Emerald','max':64},{'id':'minecraft:apple','n':1,'stack':'a','name':'Apple'},{'id':'minecraft:bread','n':1,'stack':'b','name':'Bread'},{'id':'minecraft:barrel','n':1,'stack':'r','name':'Barrel'},{'id':'minecraft:iron_sword','n':1,'stack':'s','name':'Iron Sword'},{'id':'minecraft:potion','n':1,'stack':'p','name':'Potion'}]";
        String add2i = "{'v':1,'screen':'stall','view':'add','title':'Add a trade','balance':1250,'step':2,'steps':[{'n':1,'id':'sell','label':'Sell','state':'done'},{'n':2,'id':'price','label':'Price','state':'on'},{'n':3,'id':'stock','label':'Stock','state':'ok'}]," + kinds + ",'priceKind':'item'," + addG + ",'search':'',"
                + "'grid':" + want + ",'selectedStack':'e','panel':{'title':'Gold Ingot'," + addG + ",'qty':2,'max':64,'unit':'item','unitItem':{'id':'minecraft:emerald','stack':'e','name':'Emerald'},'lines':[{'label':'They pay','value':'2','icon':'minecraft:emerald'}],'button':'next'}," + btnsAdd + "}";
        String add3 = "{'v':1,'screen':'stall','view':'add','title':'Add a trade','balance':1250,'step':3,'steps':[{'n':1,'id':'sell','label':'Sell','state':'done'},{'n':2,'id':'price','label':'Price','state':'done'},{'n':3,'id':'stock','label':'Stock','state':'on'}],"
                + "'grid':" + inv + ",'selectedStack':'G','panel':{'title':'Stock'," + addG + ",'qty':5,'max':6,'lines':[{'label':'Takes','value':'80','icon':'minecraft:gold_ingot'},{'label':'Max trades','value':'6'}],'button':'add_done'},"
                + btnsAdd.replace("{'id':'next','label':'Next','state':'ok'},{'id':'add_done','label':'Add trade','state':'disabled'}", "{'id':'next','label':'Next','state':'disabled'},{'id':'add_done','label':'Add trade','state':'ok'}") + "}";
        com.google.gson.JsonObject conf = J(owner);
        conf.add("confirm", J("{'kind':'close_stall','token':'c1','title':'Close your stall?','text':'Everything in it comes back to you.','confirm':'Close stall','cancel':'Keep it open'}"));
        Object[][] shots = {{J(buyer), -1, -1}, {J(owner), -1, -1}, {J(setup), -1, -1}, {J(add1), -1, -1}, {J(add2m), -1, -1}, {J(add2i), -1, -1}, {J(add3), -1, -1}, {conf, -1, -1}, {J(owner), 100, 140}, {J(buyer), 60, 80}};
        for (int k = 0; k < shots.length; k++) {
            int scale = 2, W = 360, H = 250;
            llmarks.client.ui.StallView v = new llmarks.client.ui.StallView(layout("trade"), (a, f) -> {}, STAND_IN);
            v.setModel((com.google.gson.JsonObject) shots[k][0]);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            int ox = (W - 340) / 2, oy = (H - 233) / 2, mx = (Integer) shots[k][1], my = (Integer) shots[k][2];
            v.render(c, W, H, mx < 0 ? -1000 : ox + mx, my < 0 ? -1000 : oy + my, 0);
            c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            v.render(c, W, H, mx < 0 ? -1000 : ox + mx, my < 0 ? -1000 : oy + my, 700);
            ImageIO.write(img, "png", out.resolve("s" + k + ".png").toFile());
        }
    }

    // Step 4: Sell all confirm, history sheet, Your inventory, favourite sparkle.
    static void trade4(Path out, Path catSample, Path sellSample) throws Exception {
        com.google.gson.JsonObject cat = json(catSample);
        com.google.gson.JsonObject base = json(sellSample).getAsJsonObject("model");
        base.addProperty("balance", 1250);
        // sell all preview
        com.google.gson.JsonObject sa = base.deepCopy();
        sa.addProperty("view", "sellall");
        com.google.gson.JsonObject pv = new com.google.gson.JsonObject();
        com.google.gson.JsonArray ls = new com.google.gson.JsonArray();
        Object[][] L = {{"gold_ingot", 23, 92}, {"iron_ingot", 64, 64}, {"apple", 5, 10}, {"bread", 20, 20}, {"oak_log", 48, 6}, {"cobblestone", 1284, 32}};
        long tot = 0;
        for (Object[] o : L) { com.google.gson.JsonObject e = new com.google.gson.JsonObject(); e.addProperty("id", "minecraft:" + o[0]); e.addProperty("n", (Integer) o[1]); e.addProperty("pay", (Integer) o[2]); ls.add(e); tot += (Integer) o[2]; }
        pv.add("lines", ls); pv.addProperty("total", tot); pv.addProperty("skippedFavs", 2); pv.addProperty("token", "abc");
        sa.add("preview", pv);
        // history
        com.google.gson.JsonObject hi = base.deepCopy();
        hi.addProperty("view", "history");
        com.google.gson.JsonArray hr = new com.google.gson.JsonArray();
        Object[][] HR = {{"gold_ingot", "+16", "bought", "64", "2m"}, {"iron_ingot", "-32", "sold", "96", "5m"}, {"diamond", "+1", "bought", "210", "9m"}, {"apple", "+8", "bought", "40", "12m"},
                {"bread", "-3", "sold", "27", "1h"}, {"diamond_sword", "+1", "bought", "150", "2h"}, {"oak_log", "-48", "sold", "6", "3h"}, {"crafting_table", "+1", "bought", "4", "5h"}, {"bricks", "+64", "bought", "128", "1d"}, {"wheat", "-64", "sold", "8", "2d"}};
        for (Object[] o : HR) { com.google.gson.JsonObject e = new com.google.gson.JsonObject(); e.addProperty("id", "minecraft:" + o[0]); e.addProperty("amountText", (String) o[1]); e.addProperty("color", (String) o[2]); e.addProperty("priceText", (String) o[3]); e.addProperty("ago", (String) o[4]); hr.add(e); }
        hi.add("history", hr);
        // your inventory
        com.google.gson.JsonObject inv = base.deepCopy();
        com.google.gson.JsonArray slots = new com.google.gson.JsonArray();
        String[] ids = {"iron_ingot", "iron_ingot", "gold_ingot", "iron_sword", "apple", "bread", "", "", "", "bread", "emerald", "oak_log", "", "diamond", "", "", "apple", "",
                "oak_log", "", "", "gold_ingot", "", "", "", "", "iron_ingot", "diamond_pickaxe", "bread", "apple", "", "", "", "", "", "torch"};
        int[] cnt = {64, 64, 23, 1, 5, 20, 0, 0, 0, 12, 12, 30, 0, 4, 0, 0, 8, 0, 16, 0, 0, 30, 0, 0, 0, 0, 64, 1, 32, 8, 0, 0, 0, 0, 0, 64};
        for (int i = 0; i < 36; i++) {
            com.google.gson.JsonObject e = new com.google.gson.JsonObject(); e.addProperty("slot", i); e.addProperty("pos", i);
            if (ids[i].isEmpty()) e.addProperty("state", "empty");
            else {
                e.addProperty("id", "minecraft:" + ids[i]); e.addProperty("count", cnt[i]);
                String st = ids[i].equals("apple") || ids[i].equals("diamond") ? "fav_locked" : ids[i].contains("sword") || ids[i].contains("pickaxe") || ids[i].equals("torch") ? "not_taken" : "ok";
                e.addProperty("state", st);
                if (st.equals("fav_locked")) e.addProperty("note", "Unfavourite it to sell");
                if (st.equals("not_taken")) e.addProperty("note", "The Trader doesn't take this: tools, weapons and armour");
            }
            slots.add(e);
        }
        com.google.gson.JsonObject iv = new com.google.gson.JsonObject(); iv.add("slots", slots); inv.add("inventory", iv);
        com.google.gson.JsonArray st = new com.google.gson.JsonArray();
        for (String[] t : new String[][]{{"all", "minecraft:chest", "All"}, {"favs", "minecraft:nether_star", "Favourites"}, {"inv", "minecraft:chest", "Your inventory"}}) {
            com.google.gson.JsonObject o = new com.google.gson.JsonObject(); o.addProperty("id", t[0]); o.addProperty("icon", t[1]); o.addProperty("label", t[2]); st.add(o);
        }
        inv.add("sideTabs", st);
        // favourites sparkle in the buy grid
        com.google.gson.JsonObject fav = base.deepCopy();
        fav.addProperty("mode", "buy");
        com.google.gson.JsonArray favs = new com.google.gson.JsonArray();
        for (String f : new String[]{"minecraft:acacia_log", "minecraft:amethyst_shard", "minecraft:andesite"}) favs.add(f);
        fav.add("favs", favs);
        Object[][] shots = {{sa, -1, -1, 600L, "side:all"}, {hi, 80, 115, 600L, "side:all"}, {inv, 120, 80, 600L, "side:inv"}, {fav, -1, -1, 700L, "side:all"}};
        for (int k = 0; k < shots.length; k++) {
            int scale = 2, W = 360, H = 250;
            llmarks.client.ui.TradeView v = new llmarks.client.ui.TradeView(layout("trade"), (a, f) -> {}, STAND_IN);
            v.setCatalog("sell", cat); v.setCatalog("buy", cat);
            v.setModel(((com.google.gson.JsonObject) shots[k][0]).deepCopy());
            v.setOpenTab((String) shots[k][4]);
            v.previewState("", "az", 0);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            int ox = (W - 340) / 2, oy = (H - 233) / 2;
            int mx = (Integer) shots[k][1], my = (Integer) shots[k][2];
            v.render(new Canvas(new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB), scale), W, H, -1000, -1000, 10000);
            c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            v.render(c, W, H, mx < 0 ? -1000 : ox + mx, my < 0 ? -1000 : oy + my, 10000 + (Long) shots[k][3]);
            ImageIO.write(img, "png", out.resolve("s" + k + ".png").toFile());
        }
    }

    static com.google.gson.JsonObject J(String s) { return com.google.gson.JsonParser.parseString(s.replace('\'', '"').replace('~', '\'')).getAsJsonObject(); }

    // Step 5: Weekly stock (plaque, sold out), big-buy confirm, Builder tab (badge, Build only strip, notice, confirm), Builder locked.
    static void trade5(Path out, Path catSample, Path sellSample) throws Exception {
        com.google.gson.JsonObject cat = json(catSample);
        com.google.gson.JsonObject base = json(sellSample).getAsJsonObject("model");
        base.addProperty("mode", "buy"); base.addProperty("balance", 1250);
        base.add("modes", com.google.gson.JsonParser.parseString("[{\"id\":\"buy\",\"label\":\"BUY\",\"state\":\"ok\"},{\"id\":\"sell\",\"label\":\"SELL\",\"state\":\"ok\"}]"));
        base.add("sideTabs", com.google.gson.JsonParser.parseString("[{\"id\":\"all\",\"label\":\"All\",\"icon\":\"minecraft:chest\",\"state\":\"ok\"},{\"id\":\"favs\",\"label\":\"Favourites\",\"icon\":\"minecraft:nether_star\",\"state\":\"ok\"},{\"id\":\"weekly\",\"label\":\"Weekly stock\",\"icon\":\"minecraft:clock\",\"state\":\"ok\"},{\"id\":\"builder\",\"label\":\"Builder\",\"icon\":\"minecraft:bricks\",\"state\":\"ok\"}]"));
        base.add("weekly", J("{'week':'2026-12-21','msLeft':191000000,'tip':'Limited stock, priced at its fair value.','slots':[{'id':'minecraft:shulker_box','price':1500,'stock':4,'left':3},{'id':'minecraft:netherite_ingot','price':4000,'stock':2,'left':2},{'id':'minecraft:elytra','price':15000,'stock':1,'left':0},{'id':'minecraft:diamond','price':80,'stock':16,'left':9},{'id':'minecraft:golden_apple','price':40,'stock':8,'left':0}]}"));
        com.google.gson.JsonObject wk = base.deepCopy();
        wk.add("item", J("{'id':'minecraft:elytra','lines':[{'label':'Each','value':'15,000'},{'label':'Server stock','value':'0'}],'max':0,'fav':false,'quote':{'ok':false,'state':'soldout','err':'Sold out until the new stock.'}}"));
        com.google.gson.JsonObject big = base.deepCopy();
        big.add("item", J("{'id':'minecraft:diamond','lines':[{'label':'Each','value':'80'},{'label':'Stock','value':'no limit'}],'max':15,'fav':false,'quote':{'ok':true,'n':8,'cost':640,'text':'Buy 8 Diamond for 640'}}"));
        big.add("confirm", J("{'kind':'bigbuy','id':'minecraft:diamond','label':'Diamond','n':8,'total':640,'token':'t1'}"));
        com.google.gson.JsonObject bld = base.deepCopy();
        bld.add("item", J("{'id':'minecraft:gold_block','lines':[{'label':'Each','value':'36'},{'label':'Stock','value':'no limit'}],'max':34,'fav':false,'quote':{'ok':true,'n':16,'cost':576,'text':'Buy 16 Block of Gold for 576'}}"));
        com.google.gson.JsonObject bcat = J("{'list':'builder','tabs':[],'rows':[['minecraft:gold_block',36,-1,0],['minecraft:iron_block',9,-1,0],['minecraft:diamond_block',72,-1,0],['minecraft:emerald_block',45,-1,0],['minecraft:lapis_block',9,-1,0],['minecraft:quartz_block',4,-1,0],['minecraft:amethyst_block',2,-1,0],['minecraft:copper_block',4,-1,0]]}");
        com.google.gson.JsonObject bcf = bld.deepCopy();
        bcf.add("confirm", J("{'kind':'builder','id':'minecraft:gold_block','n':16,'total':576,'token':'t2'}"));
        com.google.gson.JsonObject locked = base.deepCopy();
        locked.add("sideTabs", com.google.gson.JsonParser.parseString("[{\"id\":\"all\",\"label\":\"All\",\"icon\":\"minecraft:chest\",\"state\":\"ok\"},{\"id\":\"favs\",\"label\":\"Favourites\",\"icon\":\"minecraft:nether_star\",\"state\":\"ok\"},{\"id\":\"weekly\",\"label\":\"Weekly stock\",\"icon\":\"minecraft:clock\",\"state\":\"ok\"},{\"id\":\"builder\",\"label\":\"Builder\",\"icon\":\"minecraft:bricks\",\"state\":\"locked\",\"note\":\"Comes with the Builder step.\"}]"));
        // model, tab, mouse x, y, time, notice seen, amount
        Object[][] shots = {
                {wk, "side:weekly", -1, -1, 700L, true, 1},
                {wk, "side:weekly", 85, 80, 700L, true, 1},
                {big, "side:all", -1, -1, 700L, true, 8},
                {bld, "side:builder", 50, 80, 700L, true, 16},
                {bld, "side:builder", -1, -1, 700L, false, 16},
                {bcf, "side:builder", -1, -1, 700L, true, 16},
                {locked, "side:all", 25, 160, 700L, true, 1},
                {bld, "side:builder", -1, -1, 700L, true, 16},
        };
        for (int k = 0; k < shots.length; k++) {
            int scale = 2, W = 360, H = 250;
            llmarks.client.ui.TradeView.previewNoticeSeen((Boolean) shots[k][5]);
            llmarks.client.ui.TradeView v = new llmarks.client.ui.TradeView(layout("trade"), (a, f) -> {}, STAND_IN);
            v.setCatalog("sell", cat); v.setCatalog("buy", cat); v.setCatalog("builder", bcat);
            v.setOpenTab((String) shots[k][1]);
            v.setModel(((com.google.gson.JsonObject) shots[k][0]).deepCopy());
            v.setOpenTab((String) shots[k][1]);
            v.previewState("", "az", 0);
            v.previewAmount((Integer) shots[k][6]);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            int ox = (W - 340) / 2, oy = (H - 233) / 2;
            int mx = (Integer) shots[k][2], my = (Integer) shots[k][3];
            v.render(new Canvas(new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB), scale), W, H, -1000, -1000, 10000);
            c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            v.render(c, W, H, mx < 0 ? -1000 : ox + mx, my < 0 ? -1000 : oy + my, 10000 + (Long) shots[k][4]);
            ImageIO.write(img, "png", out.resolve("w" + k + ".png").toFile());
        }
    }

    static final String BANK_MODEL = "{'v':2,'screen':'bank','state':'ok','view':'overview','tab':null,'balance':12480,'balanceText':'12,480',"
            + "'tabs':[{'id':'notes','label':'Notes','state':'ok'},{'id':'pay','label':'Pay','state':'ok'},{'id':'history','label':'History','state':'ok'},{'id':'top','label':'Top','state':'ok'}],"
            + "'overviewButton':{'id':'overview','state':'active','tooltip':'Overview'},"
            + "'overview':{'today':{'earned':184,'spent':40},'streak':{'day':11,'today':25},"
            + "'bars':[{'id':'active','label':'Active play','used':64,'limit':120,'unit':'min','state':'green'},{'id':'afk','label':'AFK time','used':50,'limit':60,'unit':'min','state':'amber'},"
            + "{'id':'sold_today','label':'Sold today','used':800,'limit':800,'unit':'M','state':'red'},{'id':'sold_week','label':'Sold this week','used':2100,'limit':5000,'unit':'M','state':'green'}]}}";

    static void bankShot(Path out, String name, com.google.gson.JsonObject m, com.google.gson.JsonObject notice, int scale, int mx, int my, long[] times, String[] tabs) throws Exception {
        int W = 380, H = 300;
        llmarks.client.ui.BankView v = new llmarks.client.ui.BankView(layout("bank"), (a, f) -> {});
        BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
        Canvas scratch = new Canvas(new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB), scale);
        int ox = Math.round((W - 360) / 2f), oy = Math.round((H - 292) / 2f);
        if (m != null) { v.render(scratch, W, H, -1000, -1000, 10000); v.setModel(m.deepCopy()); }
        if (notice != null) v.setNotice(notice, null);
        v.render(scratch, W, H, -1000, -1000, 10000);
        for (int i = 0; tabs != null && i < tabs.length; i++) { // switch to these tabs, one after another
            com.google.gson.JsonObject m2 = m.deepCopy();
            if (tabs[i] == null) { m2.addProperty("view", "overview"); m2.add("tab", com.google.gson.JsonNull.INSTANCE); }
            else { m2.addProperty("view", "tab"); m2.addProperty("tab", tabs[i]); }
            v.render(scratch, W, H, -1000, -1000, 10000 + i * 1000);
            v.setModel(m2);
        }
        long t0 = 10000 + (tabs == null ? 0 : (tabs.length - 1) * 1000);
        for (int k = 0; k < times.length; k++) {
            Canvas c = new Canvas(img, scale);
            c.g.setColor(new Color(0x1E2028)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            v.render(c, W, H, mx < 0 ? -1000 : ox + mx, my < 0 ? -1000 : oy + my, t0 + times[k]);
            ImageIO.write(img, "png", out.resolve(name + (times.length > 1 ? "_" + k : "") + ".png").toFile());
        }
    }

    // Bank part 1: Overview, balance, tabs (switch frames), message strip, tooltips, loading.
    static void bank1(Path out) throws Exception {
        com.google.gson.JsonObject m = J(BANK_MODEL);
        bankShot(out, "overview", m, null, 2, -1, -1, new long[]{2000}, null);
        bankShot(out, "overview_s3", m, null, 3, -1, -1, new long[]{2000}, null);
        bankShot(out, "loading", null, null, 2, -1, -1, new long[]{0}, null);
        bankShot(out, "switch", m, null, 3, -1, -1, new long[]{0, 25, 75, 130, 300}, new String[]{null, "pay"});
        bankShot(out, "strip", m, J("{'kind':'ok','text':'Deposited 500 M.'}"), 2, 70, 154, new long[]{800}, null);
        com.google.gson.JsonObject big = m.deepCopy(); big.addProperty("balance", 12480000);
        bankShot(out, "bigbalance", big, J("{'kind':'err','text':'Not enough Marks.'}"), 2, 170, 118, new long[]{800}, null);
    }

    // Bank parts 2-5: Notes, Pay, History, Top, the B1 confirms and a frozen account.
    static void bank2(Path out) throws Exception {
        com.google.gson.JsonObject m = J(BANK_MODEL);
        m.add("notes", J("{'withdraw':{'min':10,'max':12480,'amount':500,'quote':{'ok':true,'amount':500},'buttons':[{'id':'wd_minus','state':'ok'},{'id':'wd_plus','state':'ok'},{'id':'wd_q10','state':'ok'},{'id':'wd_q100','state':'ok'},{'id':'wd_q1k','state':'ok'},{'id':'wd_max','state':'ok'},{'id':'withdraw','state':'ok','tooltip':'You~ll have 11,980 M left'}]},"
                + "'deposit':{'count':3,'total':1650,'button':{'id':'deposit_all','state':'ok','tooltip':'Adds 1,650 M to your balance'}},"
                + "'list':[{'serial':'A1','amount':500,'button':{'state':'ok','tooltip':'Adds 500 M to your balance'}},{'serial':'A2','amount':1000,'button':{'state':'ok','tooltip':'Adds 1,000 M to your balance'}},{'serial':'A3','amount':150,'button':{'state':'ok','tooltip':'Adds 150 M to your balance'}}],"
                + "'summary':{'count':3,'countText':'3 notes','total':1650}}"));
        m.add("pay", J("{'search':'','players':[{'uuid':'u1','name':'Wren','online':true},{'uuid':'u2','name':'Kestrel_09','online':true},{'uuid':'u3','name':'MossyBoots','online':false},{'uuid':'u4','name':'Tallow','online':false}],"
                + "'selected':'u2','selectedName':'Kestrel_09','max':12480,'amount':250,'quote':{'ok':true,'amount':250},'buttons':[{'id':'pay_minus','state':'ok'},{'id':'pay_plus','state':'ok'},{'id':'pay_all','state':'ok'},{'id':'pay','state':'ok','tooltip':'You~ll have 12,230 M left'}]}"));
        m.add("history", J("{'page':0,'pages':3,'pageText':'Page 1/3','rows':[{'kind':'in','desc':'Sold 64 Iron Ingot','amountText':'+128','ago':'2m ago'},{'kind':'out','desc':'Withdrew a note','amountText':'-500','ago':'15m ago'},"
                + "{'kind':'in','desc':'Quest: Into the Deep','amountText':'+250','ago':'1h ago'},{'kind':'in','desc':'From Wren','amountText':'+40','ago':'3h ago'},{'kind':'out','desc':'Bounty fee','amountText':'-100','ago':'1d ago'}],"
                + "'buttons':[{'id':'hist_prev','state':'disabled'},{'id':'hist_next','state':'ok'}]}"));
        m.add("top", J("{'count':5,'rows':[{'rank':1,'uuid':'u5','name':'GoldHoarder','balance':48200},{'rank':2,'uuid':'u1','name':'Wren','balance':21450},{'rank':3,'uuid':'u2','name':'Kestrel_09','balance':15020}],"
                + "'you':{'uuid':'me','name':'itsairo','balance':12480,'shown':true,'rankText':'4'},'toggle':{'id':'top_toggle','state':'ok','tooltip':'Hide me from the board'}}"));
        m.add("empty", J("{'notes':'No notes','history':'No activity yet','pay':'No players found','top':'Nobody on the board yet'}"));
        bankShot(out, "notes", m, null, 2, -1, -1, new long[]{1000}, new String[]{"notes"});
        bankShot(out, "notes_hover", m, null, 2, 140, 191, new long[]{1000}, new String[]{"notes"});
        bankShot(out, "pay", m, null, 2, 120, 205, new long[]{1000}, new String[]{"pay"});
        bankShot(out, "history", m, null, 2, -1, -1, new long[]{1000}, new String[]{"history"});
        bankShot(out, "top", m, null, 2, 275, 227, new long[]{1000}, new String[]{"top"});
        com.google.gson.JsonObject hid = m.deepCopy(); hid.getAsJsonObject("top").getAsJsonObject("you").addProperty("shown", false);
        hid.getAsJsonObject("top").getAsJsonObject("toggle").addProperty("tooltip", "Show me on the board");
        bankShot(out, "top_hidden", hid, null, 2, -1, -1, new long[]{1000}, new String[]{"top"});
        com.google.gson.JsonObject wd = m.deepCopy();
        wd.add("confirm", J("{'kind':'withdraw','title':'Confirm','text':'Withdraw a 2,000 M note?','extra':'You~ll have 10,480 M left. Notes can be lost or stolen.','token':'x'}"));
        bankShot(out, "confirm_note", wd, null, 2, -1, -1, new long[]{0, 50, 95, 300}, new String[]{"notes"});
        com.google.gson.JsonObject pc = m.deepCopy();
        pc.add("confirm", J("{'kind':'pay','title':'Confirm','text':'Send 2,500 M to Kestrel_09?','extra':'You~ll have 9,980 M left.','token':'y'}"));
        bankShot(out, "confirm_pay", pc, null, 2, 140, 200, new long[]{300}, new String[]{"pay"});
        com.google.gson.JsonObject fz = m.deepCopy(); fz.addProperty("state", "frozen");
        for (com.google.gson.JsonElement e : fz.getAsJsonObject("notes").getAsJsonObject("withdraw").getAsJsonArray("buttons")) { e.getAsJsonObject().addProperty("state", "disabled"); e.getAsJsonObject().addProperty("tooltip", "Your account is frozen."); }
        for (com.google.gson.JsonElement e : fz.getAsJsonObject("notes").getAsJsonArray("list")) { e.getAsJsonObject().getAsJsonObject("button").addProperty("state", "disabled"); e.getAsJsonObject().getAsJsonObject("button").addProperty("tooltip", "Your account is frozen."); }
        fz.getAsJsonObject("notes").getAsJsonObject("deposit").getAsJsonObject("button").addProperty("state", "disabled");
        bankShot(out, "frozen", fz, J("{'kind':'err','text':'Your account is frozen.'}"), 2, 237, 225, new long[]{600}, new String[]{"notes"});
        com.google.gson.JsonObject em = m.deepCopy(); em.getAsJsonObject("notes").add("list", new com.google.gson.JsonArray()); em.getAsJsonObject("notes").getAsJsonObject("summary").addProperty("count", 0); em.getAsJsonObject("notes").getAsJsonObject("summary").addProperty("countText", "0 notes"); em.getAsJsonObject("notes").getAsJsonObject("summary").addProperty("total", 0);
        bankShot(out, "notes_empty", em, null, 2, -1, -1, new long[]{1000}, new String[]{"notes"});
    }

    // A row of item icons on slots at GUI 3, to check icons look as in the inventory / JEI.
    static void items(Path out, String[] ids) throws Exception {
        int scale = 4, W = ids.length * 18 + 4, H = 22;
        BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
        Canvas c = new Canvas(img, scale);
        c.g.setColor(new Color(0x8B8B8B)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (int i = 0; i < ids.length; i++) {
            c.g.setColor(new Color(0x373737)); c.g.fillRect((2 + i * 18) * scale, 2 * scale, 18 * scale, 18 * scale);
            c.g.setColor(new Color(0x8B8B8B)); c.g.fillRect((3 + i * 18) * scale, 3 * scale, 16 * scale, 16 * scale);
            c.item(ids[i].contains(":") ? ids[i] : "minecraft:" + ids[i], 1, 3 + i * 18, 3);
        }
        ImageIO.write(img, "png", out.resolve("items.png").toFile());
    }

    // Preview stand-in for the game's item names (title-cased ids) and mods (the namespace).
    static final llmarks.client.ui.ItemInfo STAND_IN = new llmarks.client.ui.ItemInfo() {
        public boolean exists(String id) { return true; }
        public String name(String id) {
            StringBuilder b = new StringBuilder();
            for (String w : id.substring(id.indexOf(':') + 1).split("_")) if (!w.isEmpty()) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            return b.toString();
        }
        public String mod(String id) { return id.substring(0, id.indexOf(':')); }
        public java.util.List<String> tooltip(String id) { return java.util.List.of(name(id)); }
        public boolean tagMatches(String id, String t) { return id.contains(t); }
        public int maxStack(String id) { return 64; }
    };

    // Step 2: the grid with a real catalog (padded with vanilla items so it scrolls), hover tooltip, sort, search.
    static void trade2(Path out, Path openSample, Path catSample, Path mcRoot) throws Exception {
        com.google.gson.JsonObject model = json(openSample).getAsJsonObject("model");
        com.google.gson.JsonObject cat = json(catSample);
        com.google.gson.JsonArray rows = cat.getAsJsonArray("rows");
        String[] extra = {"iron_ingot", "gold_ingot", "copper_ingot", "diamond", "emerald", "coal", "redstone", "lapis_lazuli", "quartz", "netherite_scrap",
                "raw_iron", "raw_gold", "raw_copper", "wheat", "carrot", "potato", "beetroot", "apple", "melon_slice", "pumpkin_pie", "bread", "cooked_beef",
                "bone", "string", "spider_eye", "gunpowder", "rotten_flesh", "ender_pearl", "blaze_rod", "slime_ball", "leather", "feather", "arrow",
                "oak_log", "spruce_log", "birch_log", "cobblestone", "stone", "bricks", "sand", "gravel", "glass", "oak_planks", "deepslate", "tuff",
                "dirt", "clay_ball", "flint", "sugar_cane", "cactus", "kelp", "bamboo", "honeycomb", "ink_sac", "glow_ink_sac", "prismarine_shard",
                "nautilus_shell", "phantom_membrane", "ghast_tear", "magma_cream", "nether_wart", "glowstone_dust", "obsidian", "terracotta",
                "white_wool", "red_wool", "egg", "sweet_berries", "cocoa_beans", "pumpkin", "melon", "hay_block", "iron_block", "gold_block",
                "diamond_block", "coal_block", "bookshelf", "crafting_table", "chiseled_stone_bricks", "mossy_cobblestone", "netherrack", "soul_sand",
                "end_stone", "purpur_block", "blackstone", "basalt_side", "calcite", "amethyst_block", "copper_block", "mud_bricks", "packed_mud"};
        double[] px = {1, 3, 0.5, 40, 8, 0.25, 0.1, 0.2, 0.25, 12};
        for (int i = 0; i < extra.length; i++) {
            com.google.gson.JsonArray r = new com.google.gson.JsonArray();
            r.add("minecraft:" + extra[i]); r.add(px[i % px.length]); r.add(i % 6); r.add(i % 5 == 0 ? 32 : 0);
            rows.add(r);
        }
        com.google.gson.JsonObject own = new com.google.gson.JsonObject();
        own.addProperty("minecraft:iron_ingot", 20); own.addProperty("minecraft:wheat", 64); own.addProperty("minecraft:diamond", 3);
        own.addProperty("minecraft:cobblestone", 1284); own.addProperty("minecraft:oak_log", 48); own.addProperty("minecraft:bone", 7);
        own.addProperty("minecraft:bricks", 1);
        com.google.gson.JsonObject lim = new com.google.gson.JsonObject(); lim.addProperty("minecraft:iron_ingot", 12);
        com.google.gson.JsonArray favs = new com.google.gson.JsonArray(); favs.add("minecraft:diamond");
        com.google.gson.JsonObject states = new com.google.gson.JsonObject();
        com.google.gson.JsonObject fl = new com.google.gson.JsonObject(); fl.addProperty("state", "fav_locked"); fl.addProperty("note", "Favourite: kept out of Sell all"); states.add("minecraft:diamond", fl);
        // shots: mode, scale, mouse x, mouse y (screen-relative to the 340x233 origin), tab, search, sort, scroll
        Object[][] shots = {
                {"sell", 2, 50, 82, "side:all", "", "az", 0},
                {"sell", 2, 300, 200, "side:all", "", "az", 0},
                {"buy", 2, 104, 118, "side:all", "", "cheap", 0},
                {"buy", 3, 50, 82, "top:blocks", "", "az", 0},
                {"sell", 2, -1, -1, "side:all", "zzz", "az", 0},
                {"buy", 2, 78, 35, "side:all", "", "pricey", 2},
                {"sell", 2, 20, 160, "side:favs", "", "az", 0},
        };
        for (int k = 0; k < shots.length; k++) {
            int scale = (Integer) shots[k][1];
            int W = 360, H = 250;
            com.google.gson.JsonObject m = model.deepCopy();
            m.addProperty("mode", (String) shots[k][0]);
            m.add("own", own); m.add("limits", lim); m.add("favs", favs); m.add("states", states);
            if (shots[k][0].equals("buy")) {
                com.google.gson.JsonArray st = new com.google.gson.JsonArray();
                for (String[] t : new String[][]{{"all", "minecraft:chest", "All"}, {"favs", "minecraft:nether_star", "Favourites"}, {"weekly", "minecraft:clock", "Weekly stock"}, {"builder", "minecraft:bricks", "Builder"}}) {
                    com.google.gson.JsonObject o = new com.google.gson.JsonObject(); o.addProperty("id", t[0]); o.addProperty("icon", t[1]); o.addProperty("label", t[2]); st.add(o);
                }
                m.add("sideTabs", st);
                com.google.gson.JsonObject c2 = new com.google.gson.JsonObject(); c2.addProperty("list", "buy"); m.add("catalog", c2);
            }
            llmarks.client.ui.TradeView v = new llmarks.client.ui.TradeView(layout("trade"), (a, f) -> {}, STAND_IN);
            v.setCatalog("sell", cat);
            v.setCatalog("buy", cat);
            v.setModel(m);
            v.setOpenTab((String) shots[k][4]);
            v.previewState((String) shots[k][5], (String) shots[k][6], (Integer) shots[k][7]);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            int ox = (W - 340) / 2, oy = (H - 233) / 2;
            int mx = (Integer) shots[k][2], my = (Integer) shots[k][3];
            v.render(c, W, H, mx < 0 ? -1000 : ox + mx, my < 0 ? -1000 : oy + my, 0);
            ImageIO.write(img, "png", out.resolve("g" + k + ".png").toFile());
        }
    }

    // Step 3: the item panel, amount, trade button, undo timer and notice strip, from the real select / sell samples.
    // Whole-number economy (Dec 28, about 15x): big prices, balance, button totals and notices must fit their boxes.
    static void bignums(Path out, Path catSample, Path selSample) throws Exception {
        com.google.gson.JsonObject cat = json(catSample), sel = json(selSample);
        String[][] cases = {
                // mode, balance, Each, line 2 label, line 2 value, quote key, quote amount, n, notice kind, notice text
                {"buy", "12345678", "36,000", "Stock", "no limit", "cost", "2304000", "64", "", ""},
                {"sell", "1234567", "2,401", "You have", "1,024", "pay", "150000", "64", "ok", "Sold for 150,000"},
                {"buy", "98765432", "150,000", "Stock", "no limit", "cost", "23040000", "64", "ok", "Bought for 2,304,000"},
                {"sell", "1234567", "36,000", "You have", "1,024", "pay", "36000", "1", "err", "You can sell 2,000 more today"},
        };
        for (int k = 0; k < cases.length; k++) {
            String[] cs = cases[k];
            com.google.gson.JsonObject m = sel.getAsJsonObject("model").deepCopy();
            m.addProperty("mode", cs[0]); m.addProperty("balance", Long.parseLong(cs[1]));
            com.google.gson.JsonObject it = com.google.gson.JsonParser.parseString("{\"id\":\"minecraft:netherite_block\",\"label\":\"Block of Netherite\",\"max\":2304,\"stack\":64,\"have\":1024,"
                    + "\"lines\":[{\"label\":\"Each\",\"value\":\"" + cs[2] + "\"},{\"label\":\"" + cs[3] + "\",\"value\":\"" + cs[4] + "\"}],"
                    + "\"quote\":{\"ok\":true,\"n\":" + cs[7] + ",\"" + cs[5] + "\":" + cs[6] + "}}").getAsJsonObject();
            m.add("item", it);
            int W = 360, H = 250, scale = 3;
            llmarks.client.ui.TradeView v = new llmarks.client.ui.TradeView(layout("trade"), (a, f) -> {}, STAND_IN);
            v.setCatalog("sell", cat); v.setCatalog("buy", cat);
            v.setModel(m);
            v.previewAmount(Integer.parseInt(cs[7]));
            if (!cs[8].isEmpty()) v.setNotice(com.google.gson.JsonParser.parseString("{\"kind\":\"" + cs[8] + "\",\"text\":\"" + cs[9] + "\"}").getAsJsonObject(), null);
            v.render(new Canvas(new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB), scale), W, H, -1000, -1000, 10000);
            long[] at = {700, 1500, 2600, 3800};
            for (int j = 0; j < at.length; j++) {
                BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
                Canvas c = new Canvas(img, scale);
                c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
                v.render(c, W, H, -1000, -1000, 10000 + at[j]);
                ImageIO.write(img, "png", out.resolve("n" + k + (j == 0 ? "" : "t" + j) + ".png").toFile());
            }
        }
    }

    static void trade3(Path out, Path catSample, Path selSample, Path sellSample) throws Exception {
        com.google.gson.JsonObject cat = json(catSample);
        com.google.gson.JsonObject sel = json(selSample), sold = json(sellSample);
        // buy: a made-up gold ingot quote (16 for 64), and a long name
        com.google.gson.JsonObject buy = sel.getAsJsonObject("model").deepCopy();
        buy.addProperty("mode", "buy"); buy.addProperty("balance", 1250);
        com.google.gson.JsonObject it = com.google.gson.JsonParser.parseString("{\"id\":\"minecraft:gold_ingot\",\"label\":\"Gold Ingot\",\"lines\":[{\"label\":\"Each\",\"value\":\"4\"},{\"label\":\"Stock\",\"value\":\"no limit\"}],\"max\":312,\"fav\":true,\"stack\":64,\"todayText\":\"Today: 0 / 256\",\"quote\":{\"ok\":true,\"n\":16,\"cost\":64,\"text\":\"Buy 16 Gold Ingot for 64\",\"balanceAfterText\":\"You'll have 1,186 M left\"}}").getAsJsonObject();
        buy.add("item", it);
        com.google.gson.JsonObject poor = buy.deepCopy();
        poor.getAsJsonObject("item").addProperty("id", "minecraft:enchanted_golden_apple");
        poor.getAsJsonObject("item").add("quote", com.google.gson.JsonParser.parseString("{\"ok\":false,\"state\":\"poor\",\"err\":\"Not enough Marks.\",\"need\":2400}"));
        // shots: model, scale, mouse x/y on the 340x233 screen (-1 none), time of the shot after the model came, amount
        Object[][] shots = {
                {sel.getAsJsonObject("model"), 2, -1, -1, 900L, 1, null},
                {sel.getAsJsonObject("model"), 2, 284, 200, 900L, 1, null},
                {sold.getAsJsonObject("model"), 2, -1, -1, 700L, 4, sold},
                {sold.getAsJsonObject("model"), 2, 284, 200, 3600L, 4, null},
                {buy, 3, -1, -1, 900L, 16, null},
                {poor, 2, 260, 79, 2600L, 1, null},
        };
        for (int k = 0; k < shots.length; k++) {
            int scale = (Integer) shots[k][1];
            int W = 360, H = 250;
            llmarks.client.ui.TradeView v = new llmarks.client.ui.TradeView(layout("trade"), (a, f) -> {}, STAND_IN);
            v.setCatalog("sell", cat);
            v.setCatalog("buy", cat);
            com.google.gson.JsonObject m = ((com.google.gson.JsonObject) shots[k][0]).deepCopy();
            v.setModel(m);
            v.previewAmount((Integer) shots[k][5]);
            com.google.gson.JsonObject env = (com.google.gson.JsonObject) shots[k][6];
            if (env != null) v.setNotice(env.getAsJsonObject("notice"), null);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            int ox = (W - 340) / 2, oy = (H - 233) / 2;
            int mx = (Integer) shots[k][2], my = (Integer) shots[k][3];
            v.render(new Canvas(new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB), scale), W, H, -1000, -1000, 10000);
            c.g.setColor(new Color(0x2A2A30)); c.g.fillRect(0, 0, img.getWidth(), img.getHeight());
            v.render(c, W, H, mx < 0 ? -1000 : ox + mx, my < 0 ? -1000 : oy + my, 10000 + (Long) shots[k][4]);
            ImageIO.write(img, "png", out.resolve("p" + k + ".png").toFile());
        }
    }

    // Still: the balance at GUI scales 1-6, and the off-hand / left-handed placements, mid-flash.
    static void scales(Path out) throws Exception {
        int[][] cases = {{1, 0}, {2, 0}, {3, 0}, {4, 0}, {5, 0}, {6, 0}, {3, 1}, {3, 2}, {3, 3}};
        String[] names = {"scale 1", "scale 2", "scale 3", "scale 4", "scale 5", "scale 6", "off hand", "left-handed", "left + atk"};
        for (int k = 0; k < cases.length; k++) {
            int scale = cases[k][0], W = 480, H = 270;
            BalanceHud hud = new BalanceHud();
            hud.set(12416, true, 0);
            hud.set(12480, false, 100);
            BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            HudFrame f = HudFrame.of(W, H);
            if (cases[k][1] == 1) f.offhandShows = true;
            if (cases[k][1] >= 2) { f.offhandLeft = false; f.offhandShows = true; }
            if (cases[k][1] == 3) f.attackIndicatorHotbar = true;
            scene(c, f);
            hud.render(c, f, 1500);
            int cx0 = (f.hotbarX - 72) * scale, cy0 = (H - 50) * scale;
            BufferedImage crop = img.getSubimage(cx0, cy0, 132 * scale, 50 * scale);
            ImageIO.write(crop, "png", out.resolve("s" + k + ".png").toFile());
            Files.writeString(out.resolve("s" + k + ".txt"), names[k]);
        }
    }
}
