package llmarks.client;

import com.google.gson.JsonObject;
import llmarks.client.ui.StallView;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;


// A market stall screen in the game (buyer, owner, new stall, Add a trade): a MarksScreen that hands drawing and input
// to StallView. It uses the Trade screen's art (layout and textures in marks/trade).
public final class StallScreen extends MarksScreen {
    public static final String ID = "stall";
    public static final int MODEL_VERSION = 1;

    private final StallView view;

    public StallScreen() {
        super(ID, Component.literal("Market stall"));
        view = new StallView(TradeScreen.layout(), this::act, McItemInfo.INSTANCE);
    }

    @Override
    protected int modelVersion() {
        return MODEL_VERSION;
    }

    @Override
    protected void onModel() {
        view.setModel(model());
        view.setNotice(noticeAge() < 1000 ? notice() : null, lastSound());
    }

    private void mods() {
        view.shift = hasShiftDown();
        view.ctrl = hasControlDown();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick); // vanilla background blur + widgets
        if (renderTooNew(g)) return;
        view.render(UiCanvas.of(g), width, height, mouseX, mouseY, net.minecraft.Util.getMillis());
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        mods();
        return view.mouseClicked(mx, my, button) || super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        mods();
        return view.mouseReleased(mx, my, button) || super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        mods();
        return view.mouseDragged(mx, my) || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        mods();
        return view.mouseScrolled(mx, my, sy) || super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean charTyped(char ch, int modifiers) {
        return view.charTyped(ch) || super.charTyped(ch, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        mods();
        if (view.keyPressed(key, hasControlDown())) return true;
        // while typing in search, the inventory key types a letter instead of closing the screen
        if (view.typing() && key != 256) return true;
        return super.keyPressed(key, scan, modifiers);
    }
}
