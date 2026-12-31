package llmarks.client.hud;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.Util;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

// The Marks HUD layer: draws the pieces from what the server sends ("hud" messages on the Marks link).
// Client only. It never decides a balance; the test command below only changes what this client draws.
public final class MarksHud {
    public static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath("llfixes", "marks_hud");
    public static final BalanceHud BALANCE = new BalanceHud();
    public static final StatusLeftHud STATUS_LEFT = new StatusLeftHud();
    public static final BountyHud BOUNTY = new BountyHud();
    private static final McCanvas CANVAS = new McCanvas();

    private MarksHud() {}

    // A canvas for the Marks screens (same drawing rules as the HUD).
    public static HudCanvas canvas(GuiGraphics g) {
        return ToastEngine.canvas(g);
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(MarksHud::onRegisterLayers);
        NeoForge.EVENT_BUS.addListener(MarksHud::onClientCommands);
    }

    // After the vanilla health, armor, food and air rows (so leftHeight/rightHeight are final) and under the held
    // item's name and the action bar, so those stay readable. In the F1-hidden group like the rest of the HUD.
    private static void onRegisterLayers(RegisterGuiLayersEvent event) {
        event.registerBelow(VanillaGuiLayers.SELECTED_ITEM_NAME, LAYER, MarksHud::render);
    }

    public static void reset() {
        BALANCE.reset();
        STATUS_LEFT.reset();
        BOUNTY.reset();
    }

    // hello_ack: the starting balance, set quietly, plus any status the server already sends with it.
    public static void onHello(JsonObject env) {
        long now = Util.getMillis();
        Long bal = num(env, "balance");
        if (bal != null) BALANCE.set(bal, true, now);
        status(env, now);
    }

    // "hud": bal (absolute balance; "balance" is read too), quiet (no flash), afk, streak {day, prevDay, earnedNow}.
    // Fields that are missing leave that piece as it was.
    public static void onHud(JsonObject env) {
        long now = Util.getMillis();
        Long bal = num(env, "bal");
        if (bal == null) bal = num(env, "balance");
        // "from": count up from there (his test.13 note: the welcome line that explains Marks shows the balance going up)
        Long from = num(env, "from");
        if (bal != null && from != null && !from.equals(bal)) { BALANCE.set(from, true, now); BALANCE.set(bal, false, now); }
        else if (bal != null) BALANCE.set(bal, bool(env, "quiet"), now);
        status(env, now);
    }

    private static void status(JsonObject env, long now) {
        if (env.has("afk") && env.get("afk").isJsonPrimitive()) STATUS_LEFT.setAfk(bool(env, "afk"), now);
        if (env.has("streak") && env.get("streak").isJsonObject()) {
            JsonObject s = env.getAsJsonObject("streak");
            Long day = num(s, "day"), prev = num(s, "prevDay");
            if (day != null) STATUS_LEFT.setStreak(day.intValue(), prev == null ? -1 : prev.intValue(), bool(s, "earnedNow"), now);
        }
        // bounty: {pot, ended} or null when there is none
        if (env.has("bounty")) {
            if (env.get("bounty").isJsonObject()) {
                JsonObject b = env.getAsJsonObject("bounty");
                String ended = b.has("ended") && b.get("ended").isJsonPrimitive() ? b.get("ended").getAsString() : null;
                BOUNTY.set(num(b, "pot"), ended, now);
            } else if (env.get("bounty").isJsonNull()) {
                BOUNTY.set(null, null, now);
            }
        }
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.gameMode == null || mc.gameMode.getPlayerMode() == GameType.SPECTATOR) return;
        HudFrame f = HudFrame.of(g.guiWidth(), g.guiHeight());
        f.leftHeight = mc.gui.leftHeight;
        f.rightHeight = mc.gui.rightHeight;
        f.offhandShows = !player.getOffhandItem().isEmpty();
        f.offhandLeft = player.getMainArm().getOpposite() == HumanoidArm.LEFT;
        f.attackIndicatorHotbar = mc.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR;
        f.hasStatusRows = mc.gameMode.canHurtPlayer();
        f.playerAlive = player.isAlive() && !(mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen);
        CANVAS.g = g;
        CANVAS.font = mc.font;
        CANVAS.scale = Math.max(1, (int) Math.round(mc.getWindow().getGuiScale()));
        llmarks.MarksConfig.BalanceMode mode = llmarks.MarksConfig.balance();
        BalanceHud.alwaysShow = mode == llmarks.MarksConfig.BalanceMode.ALWAYS;
        BalanceHud.hidden = mode == llmarks.MarksConfig.BalanceMode.OFF;
        long now = Util.getMillis();
        try {
            STATUS_LEFT.render(CANVAS, f, now);
            BOUNTY.render(CANVAS, f, now);
            BALANCE.render(CANVAS, f, now);
        } finally {
            CANVAS.g = null;
        }
    }

    // Test commands, client only (off unless -Dllfixes.testCommands=true): /llmarks hud gain <n> | loss <n> | set <n> | show | afk on|off | streak <day> [prevDay]
    // | bounty set <pot> | bounty end <expired|died|claimed|cancelled> | bounty watched | bounty searched. Only changes what this client draws.
    // Not in normal play (his call): only registered when the game starts with -Dllfixes.testCommands=true.
    static final boolean TEST_COMMANDS = Boolean.getBoolean("llfixes.testCommands");

    private static void onClientCommands(RegisterClientCommandsEvent event) {
        if (!TEST_COMMANDS) return;
        event.getDispatcher().register(Commands.literal("llmarks").then(Commands.literal("toast")
                .then(Commands.literal("quest").executes(c -> toast("marks_in", "minecraft:book", "Quest reward", "+250 M")))
                .then(Commands.literal("boss").executes(c -> toast("marks_in", "minecraft:nether_star", "Weekly boss payout", "+1,200 M")))
                .then(Commands.literal("claimed").executes(c -> toast("marks_in", "minecraft:iron_sword", "Bounty claimed", "+750 M")))
                .then(Commands.literal("sale").executes(c -> toast("marks_in", "minecraft:iron_ingot", "Stall sale", "Iron Ingot for 64 M")))
                .then(Commands.literal("paused").executes(c -> toast("warning", "minecraft:barrier", "Stall paused", "Not enough for rent.")))
                .then(Commands.literal("stock").executes(c -> toast("info", "minecraft:clock", "Weekly stock", "New stock is in.")))
                .then(Commands.literal("coin").executes(c -> toast("marks_in", "coin", "Welcome", "+100 M to start")))
                .then(Commands.literal("bounty").executes(c -> toast("bounty", "target", "Bounty on your head!", "750 M, set by Steve")))
                .then(Commands.literal("streak").then(Commands.argument("day", IntegerArgumentType.integer(1, 9999)).executes(c -> {
                    ToastData d = new ToastData();
                    d.kind = "streak";
                    d.day = IntegerArgumentType.getInteger(c, "day");
                    d.weekPos = Math.min(7, d.day);
                    d.reward = 40;
                    MarksToasts.show(d);
                    return 1;
                }))))
                .then(Commands.literal("hud")
                .then(Commands.literal("gain").then(Commands.argument("n", LongArgumentType.longArg(1))
                        .executes(c -> test(c.getSource(), LongArgumentType.getLong(c, "n")))))
                .then(Commands.literal("loss").then(Commands.argument("n", LongArgumentType.longArg(1))
                        .executes(c -> test(c.getSource(), -LongArgumentType.getLong(c, "n")))))
                .then(Commands.literal("set").then(Commands.argument("n", LongArgumentType.longArg(0))
                        .executes(c -> {
                            long now = Util.getMillis();
                            BALANCE.set(LongArgumentType.getLong(c, "n"), true, now);
                            BALANCE.poke(now);
                            return 1;
                        })))
                .then(Commands.literal("afk").then(Commands.literal("on").executes(c -> {
                            STATUS_LEFT.setAfk(true, Util.getMillis());
                            return 1;
                        })).then(Commands.literal("off").executes(c -> {
                            STATUS_LEFT.setAfk(false, Util.getMillis());
                            return 1;
                        })))
                .then(Commands.literal("streak").then(Commands.argument("day", IntegerArgumentType.integer(0, 9999))
                        .executes(c -> {
                            int d = IntegerArgumentType.getInteger(c, "day");
                            STATUS_LEFT.setStreak(d, d, true, Util.getMillis());
                            return 1;
                        })
                        .then(Commands.argument("prevDay", IntegerArgumentType.integer(0, 9999)).executes(c -> {
                            STATUS_LEFT.setStreak(IntegerArgumentType.getInteger(c, "day"), IntegerArgumentType.getInteger(c, "prevDay"), true, Util.getMillis());
                            return 1;
                        }))))
                .then(Commands.literal("bounty")
                        .then(Commands.literal("set").then(Commands.argument("pot", LongArgumentType.longArg(1)).executes(c -> {
                            BOUNTY.set(LongArgumentType.getLong(c, "pot"), null, Util.getMillis());
                            return 1;
                        })))
                        .then(Commands.literal("end").then(Commands.argument("reason", StringArgumentType.word()).executes(c -> {
                            BOUNTY.set(null, StringArgumentType.getString(c, "reason"), Util.getMillis());
                            return 1;
                        })))
                        .then(Commands.literal("watched").executes(c -> {
                            BOUNTY.forceCall(true, Util.getMillis());
                            return 1;
                        }))
                        .then(Commands.literal("searched").executes(c -> {
                            BOUNTY.forceCall(false, Util.getMillis());
                            return 1;
                        })))
                .then(Commands.literal("show").executes(c -> {
                    if (!BALANCE.known()) BALANCE.set(12416, true, Util.getMillis());
                    BALANCE.poke(Util.getMillis());
                    return 1;
                }))));
    }

    private static int toast(String kind, String icon, String title, String text) {
        ToastData d = new ToastData();
        d.kind = kind;
        d.icon = icon;
        d.title = title;
        d.text = text;
        MarksToasts.show(d);
        return 1;
    }

    private static int test(CommandSourceStack src, long delta) {
        long now = Util.getMillis();
        if (!BALANCE.known()) BALANCE.set(12416, true, now);
        long next = Math.max(0, BALANCE.balance() + delta);
        BALANCE.set(next, false, now);
        return 1;
    }

    private static Long num(JsonObject o, String key) {
        try {
            return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsLong() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean bool(JsonObject o, String key) {
        try {
            return o.has(key) && o.get(key).isJsonPrimitive() && o.get(key).getAsBoolean();
        } catch (Throwable t) {
            return false;
        }
    }
}
