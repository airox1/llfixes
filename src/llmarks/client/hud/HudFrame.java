package llmarks.client.hud;

// Where the vanilla HUD is this frame, in GUI pixels. Filled from Gui/Minecraft in the game, by hand in the preview tool.
public final class HudFrame {
    public int screenW, screenH;
    public int hotbarX, hotbarY;   // hotbar top left (182x22, centred at the bottom)
    public int leftHeight = 39;    // NeoForge Gui.leftHeight / rightHeight after the vanilla rows
    public int rightHeight = 39;
    // Off-hand side, from the player's main arm: offhandLeft = the off-hand slot is left of the hotbar (right-handed).
    public boolean offhandShows;
    public boolean offhandLeft = true;
    public boolean attackIndicatorHotbar;

    public static HudFrame of(int screenW, int screenH) {
        HudFrame f = new HudFrame();
        f.screenW = screenW;
        f.screenH = screenH;
        f.hotbarX = screenW / 2 - 91;
        f.hotbarY = screenH - 22;
        return f;
    }

    // Right end of the balance row. Spec: 4 px left of the hotbar, 33 when the off-hand slot shows on that side.
    // Left-handed players (off hand on the right) get the hotbar attack indicator on the left instead, at hotbar_x - 22,
    // so the balance keeps clear of it all the time (it doesn't jump during fights).
    public int balanceRight() {
        if (offhandLeft) return offhandShows ? hotbarX - 33 : hotbarX - 4;
        return attackIndicatorHotbar ? hotbarX - 26 : hotbarX - 4;
    }
}
