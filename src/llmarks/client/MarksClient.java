package llmarks.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import llmarks.net.MarksNet;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;

// The client router: opens, updates and closes Marks screens from what the server sends. It never opens one by itself.
public final class MarksClient {
    private static final Logger LOG = LogUtils.getLogger();

    // From hello_ack and hud: the balance for the HUD (drawn in a later step), and whether Marks are on.
    public static long balance = -1;
    public static boolean offline = false;
    public static boolean helloAcked = false;
    // catalog messages, kept for the session: key "<screen>/<list>" -> {hash, data}
    public static final Map<String, JsonObject> CATALOGS = new HashMap<>();

    private MarksClient() {}

    public static void reset() {
        balance = -1;
        offline = false;
        helloAcked = false;
        CATALOGS.clear();
    }

    public static void sendHello() {
        JsonObject o = new JsonObject();
        o.addProperty("k", "hello");
        o.addProperty("proto", MarksNet.PROTO);
        o.addProperty("modVersion", MarksNet.modVersion);
        JsonArray s = new JsonArray();
        ScreenRegistry.ids().forEach(s::add);
        o.add("screens", s);
        JsonArray m = new JsonArray();
        ScreenRegistry.versions().forEach(m::add);
        o.add("models", m);
        send(o);
    }

    // Sends one message to the server. Over the size limit it is not sent at all.
    public static boolean send(JsonObject msg) {
        String json = msg.toString();
        if (json.length() > MarksNet.MAX_C2S_JSON) {
            LOG.warn("[llfixes/marks] not sent: {} characters is over the {} limit", json.length(), MarksNet.MAX_C2S_JSON);
            return false;
        }
        try {
            PacketDistributor.sendToServer(new MarksNet.C2S(json));
            return true;
        } catch (Throwable t) {
            LOG.warn("[llfixes/marks] could not send to the server: {}", t.toString());
            return false;
        }
    }

    public static void handle(String json) {
        JsonObject env;
        try {
            JsonElement e = JsonParser.parseString(json);
            if (!e.isJsonObject()) throw new IllegalArgumentException("not a JSON object");
            env = e.getAsJsonObject();
        } catch (Throwable t) {
            LOG.warn("[llfixes/marks] bad message from the server: {}", t.toString());
            return;
        }
        String k = str(env, "k");
        if (k == null) return;
        try {
            switch (k) {
                case "open" -> open(env);
                case "model" -> model(env);
                case "close" -> close(env);
                case "hello_ack" -> {
                    helloAcked = true;
                    offline = env.has("offline") && env.get("offline").getAsBoolean();
                    if (env.has("balance") && !env.get("balance").isJsonNull()) balance = env.get("balance").getAsLong();
                    llmarks.client.hud.MarksHud.onHello(env);
                }
                case "hud" -> {
                    llmarks.client.hud.MarksHud.onHud(env);
                    if (llmarks.client.hud.MarksHud.BALANCE.known()) balance = llmarks.client.hud.MarksHud.BALANCE.balance();
                }
                case "toast" -> llmarks.client.hud.MarksToasts.onToast(env);
                case "titles" -> TitleTags.onTitles(env);
                case "join" -> JoinLines.onJoinSignal(env);
                case "catalog" -> {
                    String key = str(env, "screen") + "/" + str(env, "list");
                    CATALOGS.put(key, env);
                    MarksScreen cur = current();
                    if (cur != null && cur.screenId().equals(str(env, "screen"))) cur.onCatalog(env);
                }
                default -> LOG.debug("[llfixes/marks] unknown message kind {}", k);
            }
        } catch (Throwable t) {
            LOG.error("[llfixes/marks] could not handle a '{}' message", k, t);
        }
    }

    private static void open(JsonObject env) {
        String id = str(env, "screen");
        Minecraft mc = Minecraft.getInstance();
        MarksScreen cur = current();
        if (cur != null && cur.screenId().equals(id)) {
            cur.accept(env);
            return;
        }
        MarksScreen s = ScreenRegistry.create(id);
        if (s == null) {
            if (mc.player != null) mc.player.displayClientMessage(Component.literal("This screen needs a newer Live and Let modpack."), false);
            return;
        }
        s.accept(env);
        mc.setScreen(s);
    }

    private static void model(JsonObject env) {
        MarksScreen cur = current();
        if (cur != null && cur.screenId().equals(str(env, "screen"))) cur.accept(env);
    }

    private static void close(JsonObject env) {
        MarksScreen cur = current();
        String id = str(env, "screen");
        if (cur != null && (id == null || cur.screenId().equals(id))) {
            cur.closedByServer();
            Minecraft.getInstance().setScreen(null);
        }
        say(env);
    }

    // A notice on a close or toast goes to chat for now; the HUD toast panel comes with its art.
    private static void say(JsonObject env) {
        if (!env.has("notice") || !env.get("notice").isJsonObject()) return;
        String text = str(env.getAsJsonObject("notice"), "text");
        Minecraft mc = Minecraft.getInstance();
        if (text != null && !text.isEmpty() && mc.player != null) mc.player.displayClientMessage(Component.literal(text), false);
    }

    private static MarksScreen current() {
        return Minecraft.getInstance().screen instanceof MarksScreen m ? m : null;
    }

    static String str(JsonObject o, String key) {
        try {
            return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : null;
        } catch (Throwable t) {
            return null;
        }
    }
}
