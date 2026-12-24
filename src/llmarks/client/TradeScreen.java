package llmarks.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import llmarks.client.hud.MarksHud;
import llmarks.client.ui.Layout;
import llmarks.client.ui.TradeView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

// The Marks Exchange screen in the game: a MarksScreen that hands drawing and input to TradeView.
public final class TradeScreen extends MarksScreen {
    public static final String ID = "trader";
    public static final int MODEL_VERSION = 3;

    private static Layout layout;
    private final TradeView view;

    public TradeScreen() {
        super(ID, Component.literal("Marks Exchange"));
        view = new TradeView(layout(), this::act);
    }

    static Layout layout() {
        if (layout == null) layout = load("trade");
        return layout;
    }

    static Layout load(String folder) {
        return new Layout(folder, json("textures/gui/marks/" + folder + "/layout.json"), json("textures/gui/marks/" + folder + "/sizes.json"));
    }

    private static JsonObject json(String path) {
        try (Reader r = new InputStreamReader(Minecraft.getInstance().getResourceManager()
                .open(ResourceLocation.fromNamespaceAndPath("llfixes", path)), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(r).getAsJsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    @Override
    protected int modelVersion() {
        return MODEL_VERSION;
    }

    @Override
    protected void onModel() {
        view.setModel(model());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick); // vanilla background blur + widgets
        if (renderTooNew(g)) return;
        view.render(UiCanvas.of(g), width, height, mouseX, mouseY, net.minecraft.Util.getMillis());
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        return view.mouseClicked(mx, my, button) || super.mouseClicked(mx, my, button);
    }
}
