package llmarks.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import llmarks.net.MarksNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.concurrent.ThreadLocalRandom;

// Base for every Marks screen. Holds the latest model and its seq, sends actions with seq and a fresh aid,
// keeps the latest notice, and tells the server when the player closes it.
// Subclasses draw from model() and call act(...). They never work out a price, a total or a balance.
public abstract class MarksScreen extends Screen {
    private static final String AID_PREFIX = Integer.toHexString(0x10000 + ThreadLocalRandom.current().nextInt(0xF0000)).substring(1);
    private static int aidCounter = 0;

    private final String screenId;
    private JsonObject model = new JsonObject();
    private JsonObject notice = null;
    private long noticeAt = 0;
    private String sound = null;
    private long seq = -1;
    private boolean byServer = false;
    private JsonObject lastAct = null;
    private boolean tooNew = false;
    protected int sent = 0;
    protected int received = 0;

    protected MarksScreen(String screenId, Component title) {
        super(title);
        this.screenId = screenId;
    }

    public final String screenId() {
        return screenId;
    }

    protected final JsonObject model() {
        return model;
    }

    protected final long seq() {
        return seq;
    }

    protected final JsonObject notice() {
        return notice;
    }

    protected final long noticeAge() {
        return System.currentTimeMillis() - noticeAt;
    }

    protected final String lastSound() {
        return sound;
    }

    protected final boolean tooNew() {
        return tooNew;
    }

    // The newest model version this screen draws.
    protected abstract int modelVersion();

    // Called after a new model arrives (before the widgets are rebuilt).
    protected void onModel() {}

    // Called when a catalog for this screen arrives.
    protected void onCatalog(JsonObject env) {}

    final void accept(JsonObject env) {
        received++;
        if (env.has("seq") && env.get("seq").isJsonPrimitive()) seq = env.get("seq").getAsLong();
        JsonElement m = env.get("model");
        if (m != null && m.isJsonObject()) {
            model = m.getAsJsonObject();
            int v = model.has("v") && model.get("v").isJsonPrimitive() ? model.get("v").getAsInt() : 0;
            tooNew = v > modelVersion();
        }
        JsonElement n = env.get("notice");
        if (n != null && n.isJsonObject()) {
            notice = n.getAsJsonObject();
            noticeAt = System.currentTimeMillis();
        }
        sound = MarksClient.str(env, "sound");
        onModel();
        if (minecraft != null) rebuildWidgets();
    }

    // Sends one action. fields holds only ids, an amount, a tab and the like: never a price, total or balance.
    protected final boolean act(String action, JsonObject fields) {
        JsonObject o = fields == null ? new JsonObject() : fields.deepCopy();
        o.addProperty("k", "act");
        o.addProperty("proto", MarksNet.PROTO);
        o.addProperty("screen", screenId);
        o.addProperty("seq", seq);
        o.addProperty("aid", nextAid());
        o.addProperty("action", action);
        boolean ok = MarksClient.send(o);
        if (ok) {
            sent++;
            lastAct = o;
        }
        return ok;
    }

    // Sends the last action again exactly as it was, same aid included. Only for the link test: the server must drop it.
    protected final boolean resendLast() {
        if (lastAct == null) return false;
        boolean ok = MarksClient.send(lastAct);
        if (ok) sent++;
        return ok;
    }

    private static synchronized String nextAid() {
        aidCounter = (aidCounter + 1) & 0xFFFFF;
        return AID_PREFIX + "-" + Integer.toHexString(aidCounter);
    }

    final void closedByServer() {
        byServer = true;
    }

    @Override
    public void removed() {
        if (!byServer) {
            JsonObject o = new JsonObject();
            o.addProperty("k", "closed");
            o.addProperty("proto", MarksNet.PROTO);
            o.addProperty("screen", screenId);
            o.addProperty("seq", seq);
            MarksClient.send(o);
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // Shown in place of the screen when the server sends a newer model than this client draws.
    protected final boolean renderTooNew(GuiGraphics g) {
        if (!tooNew) return false;
        g.drawCenteredString(font, Component.literal("Update the Live and Let modpack to use this screen."), width / 2, height / 2 - 4, 0xFFFF5555);
        return true;
    }
}
