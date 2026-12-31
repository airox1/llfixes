package llmarks.client.hud;

import net.minecraft.Util;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.neoforged.neoforge.client.event.ScreenEvent;

// His pick (Dec 31, test.13 feedback): the Marks balance in the inventory, drawn like the HUD balance (its coin, white
// number, reels and +/- pop) with no box, just above the inventory window's top right corner, so it covers nothing.
// Reads the HUD's balance; draws nothing until the server has sent one, or when the balance HUD is switched off.
public final class InventoryBalance {
    private static final ScreenBalance BAL = new ScreenBalance();

    private InventoryBalance() {}

    public static void onRender(ScreenEvent.Render.Post e) {
        if (!(e.getScreen() instanceof InventoryScreen s)) return;
        if (BalanceHud.hidden || !MarksHud.BALANCE.known()) return;
        long now = Util.getMillis();
        BAL.set(MarksHud.BALANCE.balance(), now);
        McCanvas c = ToastEngine.canvas(e.getGuiGraphics());
        int right = s.getGuiLeft() + s.getXSize() - 3;
        int rowTop = s.getGuiTop() - 12;
        c.layer(300);
        float left = BAL.draw(c, null, right, rowTop, BalanceHud.WHITE, 0x3F3F3F, now);
        // the HUD's coin: half size, whole screen pixels per texel (1:1 at GUI 2-3, 2:1 at 4-5...)
        int scale = c.guiScale();
        int perTexel = Math.max(1, scale / 2);
        float size = 17f * perTexel / scale;
        float cx = left - 2 - size, cy = rowTop + 3.5f - size / 2f;
        int f = BAL.shimmerFrame(now);
        if (f >= 0) c.sprite("marks_coin_shimmer", cx, cy, 0, f * 17, 17, 17, 17, 272, size / 17f, 1f, BalanceHud.WHITE);
        else c.sprite("marks_coin_static", cx, cy, 0, 0, 17, 17, 17, 17, size / 17f, 1f, BalanceHud.WHITE);
        c.endLayer();
    }
}
