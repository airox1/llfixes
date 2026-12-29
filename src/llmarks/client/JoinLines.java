package llmarks.client;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

// Custom join messages (Outfitter, Dec 29): the server broadcasts the player's bought join line and sends llfixes clients
// {k:'join', uuid, name}. The vanilla "{name} joined the game" line arrives first (vanilla sends it before mods hear of the
// login), so llfixes holds every vanilla join line for up to 1.5 s: if the join signal for that name comes in, the vanilla
// line is dropped; otherwise it shows as normal, just a moment late.
public final class JoinLines {
    private JoinLines() {}

    record Held(Component line, String name, long at) {}

    static final List<Held> HELD = new ArrayList<>();
    static final Map<String, Long> CUSTOM = new HashMap<>();   // name -> when its join signal came

    static final long HOLD_MS = 1500;

    public static void onChat(ClientChatReceivedEvent.System e) {
        if (e.isOverlay()) return;
        if (!(e.getMessage().getContents() instanceof TranslatableContents tc)) return;
        String key = tc.getKey();
        if (!"multiplayer.player.joined".equals(key) && !"multiplayer.player.joined.renamed".equals(key)) return;
        Object[] args = tc.getArgs();
        String name = args.length > 0 ? (args[0] instanceof Component c ? c.getString() : String.valueOf(args[0])) : "";
        long now = System.currentTimeMillis();
        Long sig = CUSTOM.get(name);
        e.setCanceled(true);
        if (sig != null && now - sig < 10_000) return;     // the signal came first: drop the vanilla line
        HELD.add(new Held(e.getMessage(), name, now));
    }

    public static void onJoinSignal(JsonObject env) {
        String name = env.has("name") ? env.get("name").getAsString() : "";
        CUSTOM.put(name, System.currentTimeMillis());
        HELD.removeIf(h -> h.name().equals(name));
    }

    public static void onTick(ClientTickEvent.Post e) {
        if (HELD.isEmpty()) return;
        long now = System.currentTimeMillis();
        Iterator<Held> it = HELD.iterator();
        while (it.hasNext()) {
            Held h = it.next();
            if (now - h.at() < HOLD_MS) continue;
            it.remove();
            Minecraft mc = Minecraft.getInstance();
            if (mc.gui != null) mc.gui.getChat().addMessage(h.line());
        }
    }

    public static void reset() {
        HELD.clear();
        CUSTOM.clear();
    }
}
