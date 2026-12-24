package llmarks.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import llmarks.net.MarksNet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

// The only thing KubeJS touches. Server side.
//   MarksBridge.setHandler(fn)     fn(ServerPlayer, String json) gets every client message; each /reload replaces it.
//   MarksBridge.send(player, json) sends any server-to-client message.
//   MarksBridge.clientInfo(player) what the client said in its hello, or null.
// The server decides everything; the client only draws. This class checks nothing about money.
public final class MarksBridge {
    private static final Logger LOG = LogUtils.getLogger();
    private static volatile BiConsumer<ServerPlayer, String> handler;
    private static volatile long handlerSetAt;
    private static volatile int handlerSets;
    private static final Map<UUID, ClientInfo> CLIENTS = new ConcurrentHashMap<>();
    // A coarse flood guard in front of KubeJS (which has its own, stricter limit): more than this many a second are dropped here.
    private static final int FLOOD_PER_SEC = 40;
    private static final Map<UUID, long[]> FLOOD = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_LOG = new ConcurrentHashMap<>();

    private MarksBridge() {}

    public static void setHandler(BiConsumer<ServerPlayer, String> fn) {
        handler = fn;
        handlerSetAt = System.currentTimeMillis();
        handlerSets++;
        LOG.info("[llfixes/marks] handler {} (set {} times since start)", fn == null ? "cleared" : "set", handlerSets);
    }

    public static void clearHandler() {
        setHandler(null);
    }

    public static boolean hasHandler() {
        return handler != null;
    }

    public static int proto() {
        return MarksNet.PROTO;
    }

    public static String version() {
        return MarksNet.modVersion;
    }

    // "llfixes 1.1.0, proto 1, network 1, handler set 3 times"
    public static String describe() {
        return "llfixes " + MarksNet.modVersion + ", proto " + MarksNet.PROTO + ", network " + MarksNet.NETWORK_VERSION
                + ", handler " + (handler == null ? "not set" : "set") + " (" + handlerSets + " sets)";
    }

    // Returns false (and sends nothing) for a missing player or a message over the size limit.
    public static boolean send(ServerPlayer player, String json) {
        if (player == null || json == null) return false;
        if (json.length() > MarksNet.MAX_S2C_CHARS) {
            LOG.error("[llfixes/marks] not sent to {}: {} characters is over the {} limit", name(player), json.length(), MarksNet.MAX_S2C_CHARS);
            return false;
        }
        try {
            PacketDistributor.sendToPlayer(player, new MarksNet.S2C(json));
            return true;
        } catch (Throwable t) {
            LOG.error("[llfixes/marks] send to {} failed", name(player), t);
            return false;
        }
    }

    public static ClientInfo clientInfo(ServerPlayer player) {
        return player == null ? null : CLIENTS.get(player.getUUID());
    }

    // The same as clientInfo, as a JSON string ("null" before the hello), for scripts that prefer JSON.
    public static String clientInfoJson(ServerPlayer player) {
        ClientInfo ci = clientInfo(player);
        if (ci == null) return "null";
        JsonObject o = new JsonObject();
        o.addProperty("proto", ci.proto());
        o.addProperty("modVersion", ci.modVersion());
        JsonArray s = new JsonArray();
        ci.screens().forEach(s::add);
        o.add("screens", s);
        JsonArray m = new JsonArray();
        ci.models().forEach(m::add);
        o.add("models", m);
        o.addProperty("at", ci.at());
        return o.toString();
    }

    public static int clientCount() {
        return CLIENTS.size();
    }

    public static void onLogout(UUID id) {
        CLIENTS.remove(id);
        FLOOD.remove(id);
        LAST_LOG.remove(id);
    }

    // Every client message comes through here, on the server thread.
    public static void onC2S(ServerPlayer player, String json) {
        MinecraftServer server = player.getServer();
        if (server != null && !server.isSameThread()) {
            server.execute(() -> onC2S(player, json));
            return;
        }
        UUID id = player.getUUID();
        if (json == null || json.length() > MarksNet.MAX_C2S_JSON) {
            logOnce(id, "dropped a message from " + name(player) + ": " + (json == null ? "empty" : json.length() + " characters, over the " + MarksNet.MAX_C2S_JSON + " limit"));
            return;
        }
        if (flooded(id)) {
            logOnce(id, "dropped messages from " + name(player) + ": more than " + FLOOD_PER_SEC + " a second");
            return;
        }
        JsonObject msg;
        try {
            JsonElement e = JsonParser.parseString(json);
            if (!e.isJsonObject()) throw new IllegalArgumentException("not a JSON object");
            msg = e.getAsJsonObject();
        } catch (Throwable t) {
            logOnce(id, "dropped bad JSON from " + name(player) + ": " + t.getMessage());
            return;
        }
        String k = str(msg, "k");
        if ("hello".equals(k)) {
            CLIENTS.put(id, parseHello(msg));
        }
        BiConsumer<ServerPlayer, String> h = handler;
        if (h == null) {
            if ("hello".equals(k)) send(player, "{\"k\":\"hello_ack\",\"proto\":" + MarksNet.PROTO + ",\"offline\":true}");
            else if ("act".equals(k)) send(player, closeJson(str(msg, "screen"), "Marks are offline."));
            return;
        }
        try {
            h.accept(player, json);
        } catch (Throwable t) {
            LOG.error("[llfixes/marks] the Marks handler failed on a message from {}", name(player), t);
            if ("act".equals(k)) send(player, closeJson(str(msg, "screen"), "Something went wrong. Staff have been told."));
        }
    }

    private static ClientInfo parseHello(JsonObject msg) {
        int proto = 0;
        String ver = "?";
        List<String> screens = new ArrayList<>();
        List<Integer> models = new ArrayList<>();
        try {
            if (msg.has("proto")) proto = msg.get("proto").getAsInt();
            String v = str(msg, "modVersion");
            if (v != null) ver = v.length() > 40 ? v.substring(0, 40) : v;
            if (msg.has("screens") && msg.get("screens").isJsonArray()) {
                JsonArray a = msg.getAsJsonArray("screens");
                for (int i = 0; i < a.size() && i < 32; i++) {
                    String s = a.get(i).getAsString();
                    if (s.length() <= 32) screens.add(s);
                }
            }
            if (msg.has("models") && msg.get("models").isJsonArray()) {
                JsonArray a = msg.getAsJsonArray("models");
                for (int i = 0; i < a.size() && i < 32; i++) models.add(a.get(i).getAsInt());
            }
        } catch (Throwable ignored) {
            // a hello with odd fields still counts as a hello
        }
        return new ClientInfo(proto, ver, List.copyOf(screens), List.copyOf(models), System.currentTimeMillis());
    }

    private static String closeJson(String screen, String text) {
        JsonObject o = new JsonObject();
        o.addProperty("k", "close");
        o.addProperty("proto", MarksNet.PROTO);
        if (screen != null) o.addProperty("screen", screen);
        JsonObject n = new JsonObject();
        n.addProperty("kind", "err");
        n.addProperty("text", text);
        o.add("notice", n);
        return o.toString();
    }

    private static boolean flooded(UUID id) {
        long now = System.currentTimeMillis();
        long[] w = FLOOD.computeIfAbsent(id, x -> new long[]{now, 0});
        if (now - w[0] >= 1000) {
            w[0] = now;
            w[1] = 0;
        }
        return ++w[1] > FLOOD_PER_SEC;
    }

    private static void logOnce(UUID id, String text) {
        long now = System.currentTimeMillis();
        Long last = LAST_LOG.get(id);
        if (last != null && now - last < 60000) return;
        LAST_LOG.put(id, now);
        LOG.warn("[llfixes/marks] {}", text);
    }

    private static String str(JsonObject o, String key) {
        try {
            return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String name(ServerPlayer p) {
        try {
            return p.getGameProfile().getName();
        } catch (Throwable t) {
            return "?";
        }
    }
}
