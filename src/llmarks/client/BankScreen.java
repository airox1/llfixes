package llmarks.client;

import com.google.gson.JsonObject;
import llmarks.client.ui.BankView;
import llmarks.client.ui.Layout;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

// The Bank of Live and Let in the game: a MarksScreen that hands drawing and input to BankView.
public final class BankScreen extends MarksScreen {
    public static final String ID = "bank";
    public static final int MODEL_VERSION = 2;

    private static Layout layout;
    private final BankView view;
    private boolean gotModel;

    public BankScreen() {
        super(ID, Component.literal("Bank of Live and Let"));
        view = new BankView(layout(), this::act);
    }

    static Layout layout() {
        if (layout == null) layout = TradeScreen.load("bank");
        return layout;
    }

    @Override
    protected int modelVersion() {
        return MODEL_VERSION;
    }

    @Override
    protected void onModel() {
        gotModel = true;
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
        // 360x292 fits up to GUI scale 3 at 1080p; at GUI 4 and up the mod notes say to draw it at scale 3
        int scale = (int) Math.round(minecraft.getWindow().getGuiScale());
        if (scale > 3) {
            float k = 3f / scale;
            g.pose().pushPose();
            g.pose().scale(k, k, 1f);
            view.render(UiCanvas.of(g, 3), Math.round(width / k), Math.round(height / k), Math.round(mouseX / k), Math.round(mouseY / k), net.minecraft.Util.getMillis());
            g.pose().popPose();
        } else {
            view.render(UiCanvas.of(g), width, height, mouseX, mouseY, net.minecraft.Util.getMillis());
        }
    }

    private double k() {
        int scale = (int) Math.round(minecraft.getWindow().getGuiScale());
        return scale > 3 ? scale / 3.0 : 1.0;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        mods();
        return view.mouseClicked(mx * k(), my * k(), button) || super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        mods();
        return view.mouseReleased(mx * k(), my * k(), button) || super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        mods();
        return view.mouseDragged(mx * k(), my * k()) || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        mods();
        return view.mouseScrolled(mx * k(), my * k(), sy) || super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean charTyped(char ch, int modifiers) {
        return view.charTyped(ch) || super.charTyped(ch, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        mods();
        if (view.keyPressed(key)) return true;
        if (view.typing() && key != 256) return true;
        return super.keyPressed(key, scan, modifiers);
    }
}
