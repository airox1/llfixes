package llmarks.client.hud;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

// HudCanvas on top of GuiGraphics. Every position is snapped to whole screen pixels, so pixel art and MC text never
// land between screen pixels while they move.
public final class McCanvas implements HudCanvas {
    private static final Map<String, ResourceLocation> TEX = new HashMap<>();
    // Texture pixels for the per-pixel effects, read once on first use (a few hundred bytes each).
    private static final Map<String, int[]> PIXELS = new HashMap<>();
    private static final int[] MISSING = new int[0];

    static void clearPixels() {
        PIXELS.clear();
    }

    GuiGraphics g;
    Font font;
    int scale = 1;

    static ResourceLocation tex(String name) {
        // "trade/background" -> textures/gui/marks/trade/background.png; plain names are HUD textures.
        return TEX.computeIfAbsent(name, n -> ResourceLocation.fromNamespaceAndPath("llfixes",
                "textures/gui/marks/" + (n.indexOf('/') >= 0 ? n : "hud/" + n) + ".png"));
    }

    // For a screen drawn at a smaller scale than the GUI's (the Bank at GUI 4+ draws at 3): snap to that scale.
    public McCanvas atScale(int s) {
        scale = Math.max(1, s);
        return this;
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
    public void text(String text, float x, float y, int argb, int shadowArgb) {
        if ((argb >>> 24) < 4) return;
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
        if ((shadowArgb >>> 24) >= 4) g.drawString(font, text, 1, 1, shadowArgb, false);
        g.drawString(font, text, 0, 0, argb, false);
        g.pose().popPose();
    }

    private static final Map<String, net.minecraft.world.item.Item> ITEMS = new HashMap<>();

    @Override
    public boolean item(String id, int count, float x, float y) {
        if (id == null) return false;
        net.minecraft.world.item.Item item = ITEMS.computeIfAbsent(id, i -> {
            ResourceLocation rl = ResourceLocation.tryParse(i);
            if (rl == null) return net.minecraft.world.item.Items.AIR;
            return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl);
        });
        if (item == null || item == net.minecraft.world.item.Items.AIR) return false;
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(item, Math.max(1, count));
        g.renderFakeItem(stack, 0, 0);
        if (count > 1) g.renderItemDecorations(font, stack, 0, 0, Anim.commas(count)); // 1,284 (his comma rule)
        g.pose().popPose();
        return true;
    }

    // Players who aren't online: their real skin, looked up once per game session through Minecraft's own profile and
    // skin system (off the render thread); the default skin shows until it arrives or if the lookup fails.
    private static final Map<java.util.UUID, net.minecraft.client.resources.PlayerSkin> SKINS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<java.util.UUID> ASKED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static net.minecraft.client.resources.PlayerSkin offlineSkin(Minecraft mc, java.util.UUID id, String name) {
        net.minecraft.client.resources.PlayerSkin have = SKINS.get(id);
        if (have != null) return have;
        if (ASKED.add(id)) {
            java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                com.mojang.authlib.yggdrasil.ProfileResult r = mc.getMinecraftSessionService().fetchProfile(id, false);
                return r == null ? null : r.profile();
            }, net.minecraft.Util.backgroundExecutor()).thenCompose(profile -> profile == null
                    ? java.util.concurrent.CompletableFuture.<net.minecraft.client.resources.PlayerSkin>completedFuture(null)
                    : mc.getSkinManager().getOrLoad(profile)).thenAccept(skin -> { if (skin != null) SKINS.put(id, skin); })
                    .exceptionally(t -> null);
        }
        return net.minecraft.client.resources.DefaultPlayerSkin.get(id);
    }

    @Override
    public void face(String uuid, String name, float x, float y, float shade) {
        net.minecraft.client.resources.PlayerSkin skin;
        java.util.UUID id;
        try { id = java.util.UUID.fromString(uuid); } catch (Exception e) { id = new java.util.UUID(0, 0); }
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.client.multiplayer.PlayerInfo pi = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(id);
        skin = pi != null ? pi.getSkin() : offlineSkin(mc, id, name);
        if (shade != 1f) RenderSystem.setShaderColor(shade, shade, shade, 1f);
        net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, skin, Math.round(snap(x)), Math.round(snap(y)), 8);
        if (shade != 1f) RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    @Override
    public boolean itemScaled(String id, float x, float y, float scale) {
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
        g.pose().scale(scale, scale, 1f);
        boolean ok = item(id, 1, 0, 0);
        g.pose().popPose();
        return ok;
    }

    private static final Map<String, net.minecraft.world.item.ItemStack> STACKS = new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, net.minecraft.world.item.ItemStack> e) {
            return size() > 256;
        }
    };

    @Override
    public boolean stack(String snbt, String id, int count, float x, float y, int size) {
        if (snbt == null || snbt.isEmpty()) return item(id, count, x, y, size);
        net.minecraft.world.item.ItemStack st = STACKS.get(snbt);
        if (st == null) {
            try {
                Minecraft mc = Minecraft.getInstance();
                st = mc.level == null ? net.minecraft.world.item.ItemStack.EMPTY
                        : net.minecraft.world.item.ItemStack.parseOptional(mc.level.registryAccess(), net.minecraft.nbt.TagParser.parseTag(snbt));
            } catch (Exception e) {
                st = net.minecraft.world.item.ItemStack.EMPTY;
            }
            STACKS.put(snbt, st);
        }
        if (st.isEmpty()) return item(id, count, x, y, size);
        net.minecraft.world.item.ItemStack draw = st.copyWithCount(Math.max(1, count));
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
        if (size > 1) g.pose().scale(size, size, 1f);
        g.renderFakeItem(draw, 0, 0);
        if (count > 1) g.renderItemDecorations(font, draw, 0, 0, Anim.commas(count));
        else g.renderItemDecorations(font, draw, 0, 0, "");
        g.pose().popPose();
        return true;
    }

    @Override
    public boolean item(String id, int count, float x, float y, int size) {
        if (size <= 1) return item(id, count, x, y);
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
        g.pose().scale(size, size, 1f);
        boolean ok = item(id, count, 0, 0);
        g.pose().popPose();
        return ok;
    }

    @Override
    public void vanillaSprite(String path, float x, float y, int w, int h) {
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
        g.blitSprite(ResourceLocation.withDefaultNamespace(path), 0, 0, w, h);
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
    public boolean invTooltip(int slot, int mx, int my) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || slot < 0 || slot >= 36) return false;
        net.minecraft.world.item.ItemStack st = mc.player.getInventory().getItem(slot);
        if (st.isEmpty()) return false;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.renderTooltip(font, st, mx, my);
        g.pose().popPose();
        return true;
    }

    @Override
    public void particle(String name, float x, float y, int rgb, float alpha) {
        particle(name, x, y, rgb, alpha, 1f);
    }

    @Override
    public void particle(String name, float x, float y, int rgb, float alpha, float scale) {
        if (alpha <= 0.004f) return;
        RenderSystem.enableBlend();
        g.setColor(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, Math.min(1f, alpha));
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
        if (scale != 1f) g.pose().scale(scale, scale, 1f);
        int ci = name.indexOf(':');
        g.blit(ci > 0 ? ResourceLocation.fromNamespaceAndPath(name.substring(0, ci), "textures/particle/" + name.substring(ci + 1) + ".png")
                : ResourceLocation.withDefaultNamespace("textures/particle/" + name + ".png"), 0, 0, 0, 0, 8, 8, 8, 8);
        g.pose().popPose();
        g.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    @Override
    public int[] pixels(String name) {
        int[] p = PIXELS.computeIfAbsent(name, n -> {
            try (InputStream in = Minecraft.getInstance().getResourceManager().open(tex(n));
                 NativeImage img = NativeImage.read(in)) {
                int w = img.getWidth(), h = img.getHeight();
                int[] out = new int[w * h];
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) {
                        int abgr = img.getPixelRGBA(x, y); // NativeImage keeps ABGR
                        out[y * w + x] = (abgr & 0xFF00FF00) | ((abgr & 0xFF) << 16) | ((abgr >> 16) & 0xFF);
                    }
                return out;
            } catch (Exception e) {
                return MISSING;
            }
        });
        return p == MISSING ? null : p;
    }

    @Override
    public void beginPixels(float x, float y) {
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
    }

    @Override
    public void pixel(int px, int py, int argb) {
        g.fill(px, py, px + 1, py + 1, argb);
    }

    @Override
    public void endPixels() {
        g.pose().popPose();
    }

    @Override
    public void clip(int x0, int y0, int x1, int y1) {
        // the scissor is in screen GUI units: map the box through the current pose (a screen drawn one scale step smaller)
        org.joml.Matrix4f m = g.pose().last().pose();
        org.joml.Vector3f a = m.transformPosition(new org.joml.Vector3f(x0, y0, 0)), b = m.transformPosition(new org.joml.Vector3f(x1, y1, 0));
        g.enableScissor(Math.round(a.x), Math.round(a.y), Math.round(b.x), Math.round(b.y));
    }

    @Override
    public void endClip() {
        g.disableScissor();
    }

    @Override
    public void fill(float x, float y, int w, int h, int argb) {
        g.pose().pushPose();
        g.pose().translate(snap(x), snap(y), 0);
        g.fill(0, 0, w, h, argb);
        g.pose().popPose();
    }

    @Override
    public void layer(int z) {
        g.pose().pushPose();
        g.pose().translate(0, 0, z);
    }

    @Override
    public void endLayer() {
        g.pose().popPose();
    }
}
