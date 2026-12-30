package llmarks.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import llmarks.MarksConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Team;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Player titles above name tags, and player name tags that never show through walls (his spec Dec 29).
// - A Marks title is a line of plain MC text (no shadow) in its colour above the name, on ONE shared vanilla plate (25% black)
//   behind both lines. An earned title is its own nameplate texture (partly see-through art) drawn as a quad in place of the
//   title line, above the name's own vanilla plate: alpha blended, no shadow, no depth write.
// - Hidden when the player sneaks; the server leaves a title out in wars, in the arena and after /marks title off. The client
//   option "Show other players' titles" hides them all here. Chat and TAB titles are plain text the server sends.
// - Walls: a player's name tag (titled or not) shows only when the line from the camera to their head isn't blocked by a wall.
//   Light cover (leaves, logs, glass, plants, fences: anything that isn't a full opaque block, plus up to 3 logs) still lets it
//   show, dimmed through the cover the way vanilla draws a name tag behind blocks. Any other full block (stone, dirt, planks:
//   terrain, caves, house walls) hides it. Checked every 4 ticks per player.
// Format: screens-link/titles-v1-format.txt.
public final class TitleTags {
    private TitleTags() {}

    record Title(String kind, String id, String text, int rgb) {}

    static final Map<UUID, Title> TITLES = new HashMap<>();

    // Earned nameplates (the approved art, cut from the design renders by tools/engraver/extract_nameplates.py): texture
    // size, the gap above the name plate (Bounty Hunter 1 px, Slayer 2 px) and the plate's own height (the Bounty Hunter's
    // blood drip hangs 2 px below its strap, beside the name).
    // x0 = the plate's left edge from the name's centre, y0 its top from the name's top (the name tag's own plate starts at -1).
    // Final export (design Dec 30): centred above the name tag; Bounty Hunter 1 px above the name plate, Slayer's torn ends
    // 2 px above it. 1 texture px = 1 name-tag px.
    record Plate(int w, int h, int x0, int y0) {}

    static final Map<String, Plate> PLATES = Map.of(
            "bounty_hunter", new Plate(96, 21, -48, -23),
            "slayer", new Plate(67, 21, -34, -24));

    // set while llfixes draws the player in a screen (the Outfitter mirror): no name tags there
    public static boolean inScreen;

    public static void reset() {
        TITLES.clear();
        OCC.clear();
    }

    // {k:'titles', full:true|false, players:{uuid: {kind:'marks'|'earned', id, text, rgb:[r,g,b]} | null}}
    public static void onTitles(JsonObject env) {
        if (env.has("full") && env.get("full").getAsBoolean()) TITLES.clear();
        if (!env.has("players") || !env.get("players").isJsonObject()) return;
        for (Map.Entry<String, JsonElement> e : env.getAsJsonObject("players").entrySet()) {
            UUID u;
            try { u = UUID.fromString(e.getKey()); } catch (Exception x) { continue; }
            if (!e.getValue().isJsonObject()) { TITLES.remove(u); continue; }
            JsonObject o = e.getValue().getAsJsonObject();
            int rgb = 0xFFFFFF;
            if (o.has("rgb") && o.get("rgb").isJsonArray()) {
                JsonArray a = o.getAsJsonArray("rgb");
                rgb = (a.get(0).getAsInt() & 255) << 16 | (a.get(1).getAsInt() & 255) << 8 | (a.get(2).getAsInt() & 255);
            }
            TITLES.put(u, new Title(str(o, "kind", "marks"), str(o, "id", ""), str(o, "text", ""), rgb));
        }
        if (TitleDummy.dummy != null) TitleDummy.apply();   // TEST ONLY: keep the test dummy's title
    }

    static String str(JsonObject o, String k, String d) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : d;
    }

    // ---- walls ----

    static final Map<Integer, long[]> OCC = new HashMap<>();   // entity id -> {game time checked, 1 = hidden}

    static boolean behindWall(AbstractClientPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        Level level = p.level();
        long t = level.getGameTime();
        long[] c = OCC.get(p.getId());
        if (c != null && t - c[0] < 4 && t >= c[0]) return c[1] == 1;
        Vec3 from = mc.gameRenderer.getMainCamera().getPosition();
        // visible if the head or the top of the name tag can be seen
        boolean hidden = blocked(level, from, p.getEyePosition()) && blocked(level, from, p.getEyePosition().add(0, 0.6, 0));
        if (OCC.size() > 256) OCC.clear();
        OCC.put(p.getId(), new long[]{t, hidden ? 1 : 0});
        return hidden;
    }

    static boolean blocked(Level level, Vec3 from, Vec3 to) {
        int[] logs = {0};
        Boolean r = BlockGetter.traverseBlocks(from, to, level, (lv, pos) -> {
            BlockState st = lv.getBlockState(pos);
            if (st.isAir() || !st.isSolidRender(lv, pos) || st.is(BlockTags.LEAVES)) return null;   // light cover
            if (st.is(BlockTags.LOGS)) return ++logs[0] > 3 ? Boolean.TRUE : null;                  // a trunk, not a log wall
            return Boolean.TRUE;                                                                     // a wall, terrain
        }, lv -> Boolean.FALSE);
        return r != null && r;
    }

    // ---- name tags ----

    public static void onNameTag(RenderNameTagEvent e) {
        if (!(e.getEntity() instanceof AbstractClientPlayer p)) return;
        if (e.canRender().isFalse()) return;
        Minecraft mc = Minecraft.getInstance();
        if (inScreen) return;
        if (p == mc.getCameraEntity()) {
            // you: vanilla never shows your own name tag; in third person (F5) your title and name show, as others see them
            if (mc.options.getCameraType().isFirstPerson()) return;   // the "others' titles" option is about other players
            if (!MarksConfig.ownTitleF5()) return;                     // "My Title (F5)" off: your screen only
            Title own = TITLES.get(p.getUUID());
            if (own == null || p.isDiscrete() || p.isInvisible() || !Minecraft.renderNames()) return;
            e.setCanRender(TriState.FALSE);
            draw(p, e.getContent(), own, e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), e.getPartialTick());
            return;
        }
        if (behindWall(p)) { e.setCanRender(TriState.FALSE); return; }
        Title title = TITLES.get(p.getUUID());
        if (title == null || title.text().isEmpty() && !"earned".equals(title.kind())) return;
        if (p.isDiscrete() || !MarksConfig.otherTitles()) return;   // sneaking: the vanilla name tag only
        if (e.canRender().isDefault() && !wouldShow(p)) return;
        e.setCanRender(TriState.FALSE);
        draw(p, e.getContent(), title, e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), e.getPartialTick());
    }

    // LivingEntityRenderer.shouldShowName for a player (distance, invisibility, team name tag rules, F1, riding).
    static boolean wouldShow(AbstractClientPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null) return false;
        double d = mc.getEntityRenderDispatcher().distanceToSqr(p);
        if (d >= 64.0 * 64.0) return false;
        boolean seen = !p.isInvisibleTo(me);
        Team team = p.getTeam(), mine = me.getTeam();
        if (team != null) {
            switch (team.getNameTagVisibility()) {
                case ALWAYS: return seen;
                case NEVER: return false;
                case HIDE_FOR_OTHER_TEAMS: return mine == null ? seen : team.isAlliedTo(mine) && (team.canSeeFriendlyInvisibles() || seen);
                case HIDE_FOR_OWN_TEAM: return mine == null ? seen : !team.isAlliedTo(mine) && seen;
                default: return true;
            }
        }
        return Minecraft.renderNames() && p != mc.getCameraEntity() && seen && !p.isVehicle();
    }

    // The name tag as vanilla draws it (dim see-through pass, then the normal pass), with the title above it.
    static void draw(AbstractClientPlayer p, Component name, Title title, PoseStack ps, MultiBufferSource buf, int light, float pt) {
        Minecraft mc = Minecraft.getInstance();
        double d = mc.getEntityRenderDispatcher().distanceToSqr(p);
        if (!net.neoforged.neoforge.client.ClientHooks.isNameplateInRenderDistance(p, d)) return;
        Vec3 at = p.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, p.getViewYRot(pt));
        if (at == null) return;
        Font font = mc.font;
        ps.pushPose();
        ps.translate(at.x, at.y + 0.5, at.z);
        ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        ps.scale(0.025F, -0.025F, 0.025F);
        Matrix4f m = ps.last().pose();
        int bg = (int) (mc.options.getBackgroundOpacity(0.25F) * 255.0F) << 24;
        float nx = (float) (-font.width(name) / 2);
        if ("earned".equals(title.kind())) {
            // the name keeps its own vanilla plate; the earned nameplate sits above it
            font.drawInBatch(name, nx, 0, 0x20FFFFFF, false, m, buf, Font.DisplayMode.SEE_THROUGH, bg, light);
            font.drawInBatch(name, nx, 0, -1, false, m, buf, Font.DisplayMode.NORMAL, 0, light);
            Plate pl = PLATES.get(title.id());
            if (pl != null) {
                ResourceLocation tex = ResourceLocation.fromNamespaceAndPath("llfixes", "textures/gui/marks/titles/" + title.id() + ".png");
                float x0 = pl.x0(), x1 = x0 + pl.w(), y0 = pl.y0(), y1 = y0 + pl.h();
                quad(buf.getBuffer(RenderType.textSeeThrough(tex)), m, x0, y0, x1, y1, 0x40FFFFFF, light);   // dim through cover
                quad(buf.getBuffer(TitleRenderTypes.plate(tex)), m, x0, y0, x1, y1, 0xFFFFFFFF, light);       // normal, no depth write
            }
        } else {
            Component t = Component.literal(title.text()).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(title.rgb())));
            float tx = (float) (-font.width(t) / 2);
            // one shared plate behind both lines (vanilla's plate per line is x-1 .. x+width+1, y-1 .. y+9)
            float x0 = Math.min(nx, tx) - 1, x1 = Math.max(nx + font.width(name), tx + font.width(t)) + 1;
            rect(buf.getBuffer(RenderType.textBackgroundSeeThrough()), m, x0, -11, x1, 9, bg, light);
            font.drawInBatch(t, tx, -10, 0x20000000 | title.rgb(), false, m, buf, Font.DisplayMode.SEE_THROUGH, 0, light);
            font.drawInBatch(name, nx, 0, 0x20FFFFFF, false, m, buf, Font.DisplayMode.SEE_THROUGH, 0, light);
            font.drawInBatch(t, tx, -10, 0xFF000000 | title.rgb(), false, m, buf, Font.DisplayMode.NORMAL, 0, light);
            font.drawInBatch(name, nx, 0, -1, false, m, buf, Font.DisplayMode.NORMAL, 0, light);
        }
        ps.popPose();
    }

    static void rect(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, int argb, int light) {
        float z = 0.01F;
        vc.addVertex(m, x0, y0, z).setColor(argb).setLight(light);
        vc.addVertex(m, x0, y1, z).setColor(argb).setLight(light);
        vc.addVertex(m, x1, y1, z).setColor(argb).setLight(light);
        vc.addVertex(m, x1, y0, z).setColor(argb).setLight(light);
    }

    static void quad(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, int argb, int light) {
        vc.addVertex(m, x0, y0, 0).setColor(argb).setUv(0, 0).setLight(light);
        vc.addVertex(m, x0, y1, 0).setColor(argb).setUv(0, 1).setLight(light);
        vc.addVertex(m, x1, y1, 0).setColor(argb).setUv(1, 1).setLight(light);
        vc.addVertex(m, x1, y0, 0).setColor(argb).setUv(1, 0).setLight(light);
    }
}
