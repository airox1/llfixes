package llmarks.client;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

// The link test screen (plan step U0). Shows the raw model it got and has a few buttons that ask the server for replies.
// Opened only by the server: /marks admin uihello.
public final class HelloScreen extends MarksScreen {
    public static final String ID = "hello";
    public static final int MODEL_VERSION = 1;
    private static final int SHOW_CHARS = 6000;

    private List<FormattedCharSequence> lines = new ArrayList<>();
    private int scroll = 0;
    private String sizeLine = "";

    public HelloScreen() {
        super(ID, Component.literal("Marks link test"));
    }

    @Override
    protected int modelVersion() {
        return MODEL_VERSION;
    }

    @Override
    protected void onModel() {
        JsonObject m = model();
        String raw = m.toString();
        sizeLine = "Model: " + raw.length() + " characters";
        if (m.has("pad") && m.has("padLen")) {
            int got = m.get("pad").getAsString().length(), want = m.get("padLen").getAsInt();
            sizeLine += ", big test " + got + " of " + want + (got == want ? ": arrived whole" : ": CUT SHORT");
        }
        String shown = raw.length() > SHOW_CHARS ? raw.substring(0, SHOW_CHARS) + " ... (" + (raw.length() - SHOW_CHARS) + " more)" : raw;
        lines = font == null ? new ArrayList<>() : font.split(FormattedText.of(shown), Math.max(100, width - 40));
        scroll = 0;
    }

    @Override
    protected void init() {
        if (lines.isEmpty() && font != null) onModel();
        int y = height - 28, w = 80, gap = 5, x = width / 2 - (w * 5 + gap * 4) / 2;
        addRenderableWidget(Button.builder(Component.literal("Ping"), b -> act("ping", null)).bounds(x, y, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Ping x2 fast"), b -> {
            act("ping", null);
            act("ping", null);
        }).bounds(x + (w + gap), y, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Resend last"), b -> resendLast()).bounds(x + 2 * (w + gap), y, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Big model"), b -> act("big", null)).bounds(x + 3 * (w + gap), y, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(x + 4 * (w + gap), y, w, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (renderTooNew(g)) return;
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFFFF);
        g.drawString(font, "seq " + seq() + ", sent " + sent + ", received " + received + ". " + sizeLine, 20, 22, 0xFFAAAAAA);
        JsonObject n = notice();
        if (n != null && n.has("text")) {
            String kind = n.has("kind") ? n.get("kind").getAsString() : "info";
            int col = switch (kind) {
                case "ok" -> 0xFF55FF55;
                case "warn" -> 0xFFFFAA00;
                case "err" -> 0xFFFF5555;
                default -> 0xFFCCCCCC;
            };
            g.drawString(font, "Notice (" + kind + "): " + n.get("text").getAsString(), 20, 34, col);
        }
        int top = 48, bottom = height - 34, lh = font.lineHeight + 1, rows = Math.max(1, (bottom - top) / lh);
        for (int i = 0; i < rows && scroll + i < lines.size(); i++) g.drawString(font, lines.get(scroll + i), 20, top + i * lh, 0xFFE0E0E0);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int rows = Math.max(1, (height - 34 - 48) / (font.lineHeight + 1));
        scroll = Math.max(0, Math.min(Math.max(0, lines.size() - rows), scroll - (int) Math.signum(scrollY) * 3));
        return true;
    }
}
