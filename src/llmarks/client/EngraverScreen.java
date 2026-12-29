package llmarks.client;

import llmarks.client.ui.EngraverView;
import llmarks.client.ui.Layout;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

// The Engraver (rename service) in the game: a MarksScreen that hands drawing and input to EngraverView.
public final class EngraverScreen extends MarksScreen {
    public static final String ID = "engraver";
    public static final int MODEL_VERSION = 1;

    private static Layout layout;
    private final EngraverView view;

    public EngraverScreen() {
        super(ID, Component.literal("Engraver"));
        view = new EngraverView(layout(), this::act);
    }

    static Layout layout() {
        if (layout == null) layout = TradeScreen.load("engraver");
        return layout;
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
        super.render(g, mouseX, mouseY, partialTick);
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
        return view.mouseDragged(mx, my) || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean charTyped(char ch, int modifiers) {
        return view.charTyped(ch) || super.charTyped(ch, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        mods();
        if (key == 256 && view.closeCarried()) return true;
        if (view.keyPressed(key)) return true;
        // while typing a name, the inventory key types a letter instead of closing the screen
        if (view.typing() && key != 256) return true;
        return super.keyPressed(key, scan, modifiers);
    }
}
