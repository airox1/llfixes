package llmarks.client;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// TEST ONLY (Dec 29): a client-side test dummy so titles can be checked with no second player. Nothing is sent to the server,
// and nobody else sees it. Take out before release: set ENABLED false (or delete this file and its one line in ClientEntry).
//   /lltest dummy [title]      spawn (or move) "Test Dummy" with your skin 3 blocks in front of you, facing you.
//                              title: a Marks title id (wayfarer, lost_again ...), bounty_hunter, slayer or none. Default wayfarer.
//   /lltest dummy title <t>    change its title
//   /lltest dummy sneak        crouch on/off (title hides while it sneaks)
//   /lltest dummy war          in war on/off (the server leaves titles out in wars and the arena; this does the same here)
//   /lltest dummy remove
//   /lltest chat               sample chat and TAB lines with the title glyphs and hover text, shown only to you
public final class TitleDummy {
    static final boolean ENABLED = true;

    private TitleDummy() {}

    static final Map<String, Object[]> MARKS = new LinkedHashMap<>();

    static {
        m("wanderer", "Wanderer", 176, 226, 255); m("legend", "Legend", 255, 170, 0); m("sweetpea", "Sweetpea", 255, 166, 210);
        m("moonbeam", "Moonbeam", 206, 196, 255); m("trailblazer", "Trailblazer", 255, 110, 40); m("wayfarer", "Wayfarer", 96, 226, 196);
        m("rust", "Rust", 205, 110, 64); m("hollow", "Hollow", 200, 206, 196); m("baker", "Baker", 246, 214, 160);
        m("beekeeper", "Beekeeper", 255, 222, 70); m("duelist", "Duelist", 222, 230, 246); m("bloodmoon", "Bloodmoon", 225, 46, 46);
        m("lost_again", "Lost Again", 160, 236, 128); m("chicken_whisperer", "Chicken Whisperer", 255, 168, 136);
    }

    static void m(String id, String text, int r, int g, int b) {
        MARKS.put(id, new Object[]{text, r << 16 | g << 8 | b});
    }

    static final UUID ID = UUID.fromString("11111111-7e57-4d00-8000-00000000d0d0");
    static final int ENTITY_ID = -0x7E57D0;
    static RemotePlayer dummy;
    static String title = "wayfarer";
    static boolean war;

    public static void register() {
        if (!ENABLED) return;
        NeoForge.EVENT_BUS.addListener(TitleDummy::onCommands);
    }

    static void onCommands(RegisterClientCommandsEvent e) {
        var titleArg = Commands.argument("title", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(allTitles(), b));
        e.getDispatcher().register(Commands.literal("lltest")
                .then(Commands.literal("dummy")
                        .executes(c -> spawn(c, null))
                        .then(Commands.literal("title").then(Commands.argument("title", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(allTitles(), b))
                                .executes(c -> setTitle(c, StringArgumentType.getString(c, "title")))))
                        .then(Commands.literal("sneak").executes(TitleDummy::sneak))
                        .then(Commands.literal("war").executes(TitleDummy::war))
                        .then(Commands.literal("remove").executes(c -> { remove(); say(c, "Test Dummy removed."); return 1; }))
                        .then(titleArg.executes(c -> spawn(c, StringArgumentType.getString(c, "title")))))
                .then(Commands.literal("chat").executes(TitleDummy::chat)));
    }

    static java.util.List<String> allTitles() {
        java.util.List<String> l = new java.util.ArrayList<>(MARKS.keySet());
        l.add("bounty_hunter"); l.add("slayer"); l.add("none");
        return l;
    }

    static int spawn(CommandContext<CommandSourceStack> c, String t) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        ClientLevel level = mc.level;
        if (me == null || level == null) return 0;
        if (t != null && !valid(t)) { say(c, "Unknown title: " + t); return 0; }
        if (t != null) title = t;
        if (dummy == null || dummy.isRemoved() || dummy.level() != level) {
            remove();
            dummy = new RemotePlayer(level, new GameProfile(ID, "Test Dummy")) {
                @Override
                public PlayerSkin getSkin() {
                    LocalPlayer p = Minecraft.getInstance().player;
                    return p != null ? p.getSkin() : super.getSkin();
                }
            };
            dummy.setId(ENTITY_ID);
        }
        Vec3 look = me.getLookAngle().multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
        Vec3 at = me.position().add(look.normalize().scale(3));
        float yaw = me.getYRot() + 180F;
        dummy.moveTo(at.x, me.getY(), at.z, yaw, 0F);
        dummy.setYHeadRot(yaw);
        dummy.yBodyRot = yaw;
        if (level.getEntity(ENTITY_ID) == null) level.addEntity(dummy);
        apply();
        say(c, "Test Dummy here with " + describe() + ". Walk round it, put a wall or a tree between you. /lltest dummy sneak | war | title <t> | remove");
        return 1;
    }

    static boolean valid(String t) {
        return MARKS.containsKey(t) || TitleTags.PLATES.containsKey(t) || "none".equals(t);
    }

    static int setTitle(CommandContext<CommandSourceStack> c, String t) {
        if (!valid(t)) { say(c, "Unknown title: " + t); return 0; }
        title = t;
        if (dummy == null) return spawn(c, t);
        apply();
        say(c, "Test Dummy now has " + describe() + ".");
        return 1;
    }

    static int sneak(CommandContext<CommandSourceStack> c) {
        if (dummy == null) { say(c, "No Test Dummy yet: /lltest dummy"); return 0; }
        boolean on = !dummy.isShiftKeyDown();
        dummy.setShiftKeyDown(on);
        say(c, on ? "Test Dummy is sneaking: only its plain name tag shows." : "Test Dummy stood up.");
        return 1;
    }

    static int war(CommandContext<CommandSourceStack> c) {
        if (dummy == null) { say(c, "No Test Dummy yet: /lltest dummy"); return 0; }
        war = !war;
        apply();
        say(c, war ? "Test Dummy is in a war: no title above its name." : "Test Dummy left the war: title is back.");
        return 1;
    }

    static void apply() {
        TitleTags.TITLES.remove(ID);
        if (war || "none".equals(title)) return;
        Object[] mk = MARKS.get(title);
        if (mk != null) TitleTags.TITLES.put(ID, new TitleTags.Title("marks", title, (String) mk[0], (Integer) mk[1]));
        else TitleTags.TITLES.put(ID, new TitleTags.Title("earned", title, "", 0xFFFFFF));
    }

    static String describe() {
        if ("none".equals(title)) return "no title";
        Object[] mk = MARKS.get(title);
        return (mk != null ? (String) mk[0] : "bounty_hunter".equals(title) ? "Bounty Hunter" : "Slayer") + (war ? " (in war)" : "");
    }

    static void remove() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getEntity(ENTITY_ID) != null) mc.level.removeEntity(ENTITY_ID, Entity.RemovalReason.DISCARDED);
        dummy = null;
        TitleTags.TITLES.remove(ID);
    }

    public static void reset() {
        dummy = null;
        war = false;
    }

    // ---- chat / TAB samples (what the server will send) ----

    static MutableComponent col(String s, int rgb) {
        return Component.literal(s).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb)));
    }

    static int rgb(int r, int g, int b) {
        return r << 16 | g << 8 | b;
    }

    static MutableComponent earned(char glyph, String name, int bracket, int text, String hover) {
        MutableComponent c = Component.empty().append(col(glyph + " ", 0xFFFFFF)).append(col("[", bracket)).append(col(name, text)).append(col("]", bracket));
        return c.withStyle(s -> s.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }

    static int chat(CommandContext<CommandSourceStack> c) {
        Minecraft mc = Minecraft.getInstance();
        String me = mc.player != null ? mc.player.getGameProfile().getName() : "itsairo";
        int grey = 0xAAAAAA;
        Component marks = Component.empty().append(col("[", grey)).append(col("Wayfarer", rgb(96, 226, 196))).append(col("] ", grey))
                .append(Component.literal("<" + me + "> anyone up for a raid?"));
        Component bh = Component.empty().append(earned('\ue7a0', "Bounty Hunter", rgb(164, 110, 66), rgb(236, 222, 190), "Earned: claimed 5 bounties"))
                .append(Component.literal(" <" + me + "> on my way"));
        Component sl = Component.empty().append(earned('\ue7a1', "Slayer", rgb(150, 36, 34), rgb(226, 64, 56), "Earned: beat the weekly boss"))
                .append(Component.literal(" <" + me + "> bring food"));
        Component tab = Component.literal("TAB: ").withStyle(s -> s.withColor(0xFFFF55))
                .append(col("[", grey)).append(col("Wayfarer", rgb(96, 226, 196))).append(col("] ", grey)).append(Component.literal(me))
                .append(Component.literal("   "))
                .append(earned('\ue7a0', "Bounty Hunter", rgb(164, 110, 66), rgb(236, 222, 190), "Earned: claimed 5 bounties"))
                .append(Component.literal(" " + me + "   ")).append(col("[AFK] " + me, grey));
        for (Component line : new Component[]{Component.literal("Sample title lines (only you see these; hover a title):").withStyle(s -> s.withColor(0xFFFF55)), marks, bh, sl, tab})
            mc.gui.getChat().addMessage(line);
        return 1;
    }

    static void say(CommandContext<CommandSourceStack> c, String s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal(s), false);
    }
}
