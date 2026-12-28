package llmarks.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import llbuild.BuildOnlyItem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Item tooltips (his spec Dec 28): Bank Notes in the Bank's vault skin (navy + gold), Void Notes in the same skin with an
// ash-grey rim, build-only blocks in the Trader's wood skin, and on every other item a Shift-for-value line under the
// vanilla tooltip. 2 px padding inside every frame. The skins are stand-ins until the final export (same file names).
// Values come from the server once per login, the first time a tooltip shows (never at login itself): format in
// screens-link/tooltip-values-v1-format.txt.
public final class ItemTips {
    private ItemTips() {}

    enum Kind { NONE, NOTE, VOID, BUILD }

    static final int GOLD = 0xFFD66E, GREY = 0xAAAAAA, DIM = 0x808696, RED = 0xFF5555, BRICK = 0xEC926C, DARK = 0x787878, WHITE = 0xFFFFFF;

    static Kind kind(ItemStack st) {
        if (st == null || st.isEmpty()) return Kind.NONE;
        if (st.getItem() instanceof BuildOnlyItem) return Kind.BUILD;
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return Kind.NONE;
        CompoundTag t = cd.getUnsafe();
        if (t.contains("ll_note")) return Kind.NOTE;
        if (t.contains("ll_void")) return Kind.VOID;
        return Kind.NONE;
    }

    static MutableComponent col(String s, int rgb) {
        return Component.literal(s).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb)).withItalic(false));
    }

    // "ABCD1234EFGH" -> "ABCD-1234-EFGH"
    static String serial(String s) {
        if (s == null) return "";
        if (s.length() != 12) return s;
        return s.substring(0, 4) + "-" + s.substring(4, 8) + "-" + s.substring(8);
    }

    // The lines of our own tooltips.
    static List<Component> lines(ItemStack st, Kind k) {
        List<Component> out = new ArrayList<>();
        switch (k) {
            case NOTE -> {
                CompoundTag n = st.get(DataComponents.CUSTOM_DATA).getUnsafe().getCompound("ll_note");
                long amt = n.contains("amt") ? n.getLong("amt") : 0;
                out.add(col("Bank Note - " + llmarks.client.hud.Anim.commas(amt) + " M", GOLD));
                out.add(col("Serial " + serial(n.getString("id")), GREY));
                out.add(col("Right-click the Banker or use /deposit", DIM));
            }
            case VOID -> {
                out.add(col("Void Note", RED));
                out.add(col("Already used or not genuine. Worth nothing.", GREY));
            }
            case BUILD -> {
                Block b = BuildOnlyItem.blockOf(st);
                Component name = b == null ? Component.literal("Unknown block") : new ItemStack(b).getHoverName();
                out.add(col(name.getString(), WHITE).append(col(" (Build-only)", BRICK)));
                out.add(col("Builder's stock: for building only.", GREY));
                out.add(col("Can't be crafted with, used, or broken", GREY));
                out.add(col("by machines.", GREY));
            }
            default -> {}
        }
        return out;
    }

    // ---- vanilla tooltips: the lines (ours replace theirs; every other item gets the value line) ----

    public static void onTooltip(ItemTooltipEvent e) {
        ItemStack st = e.getItemStack();
        Kind k = kind(st);
        if (k != Kind.NONE) {
            e.getToolTip().clear();
            e.getToolTip().addAll(lines(st, k));   // same text for anything that reads the list (narration, other mods)
            return;
        }
        if (e.getEntity() == null) return;          // a tooltip outside the world (title screen, search tab building)
        String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
        long[] v = value(id);
        if (v == null) return;
        if (!Screen.hasShiftDown()) {
            e.getToolTip().add(col("Hold Shift for value", DARK));
            return;
        }
        // cheap items come as 1 M per N (vper / pper above 1): "Value: 1 M per 3"
        MutableComponent line = col("Value: ", GREY).append(col(llmarks.client.hud.Anim.commas(v[0]) + " M", GOLD));
        if (v[2] > 1) line.append(col(" per " + llmarks.client.hud.Anim.commas(v[2]), GREY));
        if (v[1] > 0) {
            line.append(col(" \u00b7 Trader pays ", GREY)).append(col(llmarks.client.hud.Anim.commas(v[1]) + " M", GOLD));
            if (v[3] > 1) line.append(col(" per " + llmarks.client.hud.Anim.commas(v[3]), GREY));
        }
        else line.append(col(" \u00b7 the Trader doesn't buy this", GREY));
        e.getToolTip().add(line);
    }

    // ---- the value table: asked for once per login, the first time any tooltip shows ----

    static long askedAt = -1;
    static String parsedHash = null;
    static final Map<String, long[]> VALUES = new HashMap<>();

    public static void reset() {
        askedAt = -1;
        parsedHash = null;
        VALUES.clear();
    }

    static long[] value(String id) {
        JsonObject cat = MarksClient.CATALOGS.get("tooltip/values");
        if (cat == null) {
            long now = System.currentTimeMillis();
            if (MarksClient.helloAcked && (askedAt < 0 || now - askedAt > 15000)) {   // asks again only if no answer came
                askedAt = now;
                JsonObject o = new JsonObject();
                o.addProperty("k", "want");
                o.addProperty("list", "values");
                MarksClient.send(o);
            }
            return null;
        }
        String hash = cat.has("hash") ? cat.get("hash").getAsString() : "";
        if (!hash.equals(parsedHash)) {
            VALUES.clear();
            int iv = 1, ip = 2, ivp = -1, ipp = -1;
            JsonArray cols = cat.has("cols") && cat.get("cols").isJsonArray() ? cat.getAsJsonArray("cols") : new JsonArray();
            for (int i = 0; i < cols.size(); i++) {
                if ("value".equals(cols.get(i).getAsString())) iv = i;
                if ("pays".equals(cols.get(i).getAsString())) ip = i;
                if ("vper".equals(cols.get(i).getAsString())) ivp = i;
                if ("pper".equals(cols.get(i).getAsString())) ipp = i;
            }
            if (cat.has("rows")) for (JsonElement r : cat.getAsJsonArray("rows")) {
                JsonArray a = r.getAsJsonArray();
                try {
                    VALUES.put(a.get(0).getAsString(), new long[]{a.size() > iv ? a.get(iv).getAsLong() : 0, a.size() > ip ? a.get(ip).getAsLong() : 0,
                            ivp >= 0 && a.size() > ivp ? Math.max(1, a.get(ivp).getAsLong()) : 1, ipp >= 0 && a.size() > ipp ? Math.max(1, a.get(ipp).getAsLong()) : 1});
                } catch (Exception ignored) {}
            }
            parsedHash = hash;
        }
        long[] v = VALUES.get(id);
        return v == null || v[0] <= 0 ? null : v;
    }

    // ---- our skins: drawn in place of the vanilla box for notes and build-only blocks ----

    static final ResourceLocation VAULT = ResourceLocation.fromNamespaceAndPath("llfixes", "textures/gui/marks/bank/tooltip_9slice.png");
    static final ResourceLocation ASH = ResourceLocation.fromNamespaceAndPath("llfixes", "textures/gui/marks/bank/tooltip_void_9slice.png");
    static final ResourceLocation WOOD = ResourceLocation.fromNamespaceAndPath("llfixes", "textures/gui/marks/trade/tooltip.png");

    public static void onRender(RenderTooltipEvent.Pre e) {
        Kind k = kind(e.getItemStack());
        if (k == Kind.NONE) return;
        e.setCanceled(true);
        GuiGraphics g = e.getGraphics();
        Font font = e.getFont();
        List<Component> ls = lines(e.getItemStack(), k);
        int tw = 0;
        for (Component c : ls) tw = Math.max(tw, font.width(c));
        // frame 2 px (outline + rim), then 2 px padding: text at +4 on every side; lines 10 px apart
        int w = tw + 1 + 8, h = 10 * ls.size() - 2 + 8;
        int x = e.getX() + 12, y = e.getY() - 12;                         // where vanilla puts its tooltip
        if (x + w > e.getScreenWidth() - 4) x = Math.max(4, e.getX() - 12 - w);
        if (y + h > e.getScreenHeight() - 4) y = e.getScreenHeight() - 4 - h;
        if (y < 4) y = 4;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        if (k == Kind.BUILD) nine(g, WOOD, 16, 16, 3, x, y, w, h);
        else nine(g, k == Kind.VOID ? ASH : VAULT, 7, 7, 3, x, y, w, h);
        for (int i = 0; i < ls.size(); i++) g.drawString(font, ls.get(i), x + 4, y + 4 + 10 * i, 0xFFFFFFFF, true);
        g.pose().popPose();
    }

    // Nine-slice with the edges and centre repeated in whole pieces (never stretched, so pixels stay square).
    static void nine(GuiGraphics g, ResourceLocation t, int tw, int th, int b, int x, int y, int w, int h) {
        int cw = tw - 2 * b, ch = th - 2 * b, iw = Math.max(0, w - 2 * b), ih = Math.max(0, h - 2 * b);
        g.blit(t, x, y, 0, 0, b, b, tw, th);
        g.blit(t, x + w - b, y, tw - b, 0, b, b, tw, th);
        g.blit(t, x, y + h - b, 0, th - b, b, b, tw, th);
        g.blit(t, x + w - b, y + h - b, tw - b, th - b, b, b, tw, th);
        for (int dx = 0; dx < iw; dx += cw) {
            int pw = Math.min(cw, iw - dx);
            g.blit(t, x + b + dx, y, b, 0, pw, b, tw, th);
            g.blit(t, x + b + dx, y + h - b, b, th - b, pw, b, tw, th);
            for (int dy = 0; dy < ih; dy += ch) {
                int ph = Math.min(ch, ih - dy);
                g.blit(t, x + b + dx, y + b + dy, b, b, pw, ph, tw, th);
            }
        }
        for (int dy = 0; dy < ih; dy += ch) {
            int ph = Math.min(ch, ih - dy);
            g.blit(t, x, y + b + dy, 0, b, b, ph, tw, th);
            g.blit(t, x + w - b, y + b + dy, tw - b, b, b, ph, tw, th);
        }
    }

    // For the TAB list nothing is needed here: the server sets "[AFK] name" in grey with vanilla text (his spec).
}
