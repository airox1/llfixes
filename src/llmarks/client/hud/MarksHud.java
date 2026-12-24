package llmarks.client.hud;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.LongArgumentType;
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
    private static final McCanvas CANVAS = new McCanvas();

    private MarksHud() {}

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
    }

    // hello_ack: the starting balance, set quietly.
    public static void onHello(long balance) {
        BALANCE.set(balance, true, Util.getMillis());
    }

    // "hud": bal (absolute balance; "balance" is read too), quiet (no flash).
    public static void onHud(JsonObject env) {
        Long bal = num(env, "bal");
        if (bal == null) bal = num(env, "balance");
        if (bal != null) BALANCE.set(bal, bool(env, "quiet"), Util.getMillis());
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
        CANVAS.g = g;
        CANVAS.font = mc.font;
        CANVAS.scale = Math.max(1, (int) Math.round(mc.getWindow().getGuiScale()));
        long now = Util.getMillis();
        try {
            BALANCE.render(CANVAS, f, now);
        } finally {
            CANVAS.g = null;
        }
    }

    // Test command, client only: /llmarks hud gain <n> | loss <n> | set <n> | show. Only changes what this client draws.
    private static void onClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("llmarks").then(Commands.literal("hud")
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
                .then(Commands.literal("show").executes(c -> {
                    if (!BALANCE.known()) BALANCE.set(12416, true, Util.getMillis());
                    BALANCE.poke(Util.getMillis());
                    return 1;
                }))));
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
