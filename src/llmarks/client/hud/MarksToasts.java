package llmarks.client.hud;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;

// "toast" messages from the server -> Marks toasts. Fields: kind (marks_in | warning | info | bounty | streak),
// icon (coin | target | flame | <item id> | item_from_sale), item + count (the sold item), title, text, mergeKey,
// holdMs, and for the streak toast day, weekPos, reward. A toast with the mergeKey of one still showing or waiting
// updates that one instead of stacking another.
public final class MarksToasts {
    private MarksToasts() {}

    public static void onToast(JsonObject env) {
        ToastData d = new ToastData();
        d.kind = str(env, "kind", "info");
        d.icon = str(env, "icon", defaultIcon(d.kind));
        d.item = str(env, "item", null);
        d.count = (int) num(env, "count", 1);
        d.title = str(env, "title", "");
        d.text = str(env, "text", "");
        d.mergeKey = str(env, "mergeKey", null);
        d.holdMs = Math.max(1000, Math.min(30000, num(env, "holdMs", 5000)));
        d.day = (int) num(env, "day", 0);
        d.weekPos = (int) Math.max(0, Math.min(7, num(env, "weekPos", 0)));
        d.reward = num(env, "reward", 0);
        show(d);
    }

    public static void show(ToastData d) {
        if (llmarks.MarksConfig.toasts() == llmarks.MarksConfig.ToastMode.CHAT_ONLY) {
            chat(d);
            return;
        }
        var toasts = Minecraft.getInstance().getToasts();
        if (d.mergeKey != null) {
            MarksToast old = toasts.getToast(MarksToast.class, d.mergeKey);
            if (old != null) {
                old.merged(d);
                return;
            }
        }
        toasts.addToast(new MarksToast(d));
    }

    // Option "Marks toasts: chat only": the same message as one chat line, in the title's colour.
    static void chat(ToastData d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        String title = d.title;
        if (title.isEmpty()) title = "streak".equals(d.kind) ? "Login streak" : "bounty".equals(d.kind) ? "Bounty on your head!" : "Marks";
        String text = d.text;
        if (text.isEmpty() && "streak".equals(d.kind)) text = "Day " + d.day + (d.reward > 0 ? ", +" + Anim.num(d.reward) + " M" : "");
        net.minecraft.ChatFormatting col = switch (d.kind) {
            case "warning", "bounty" -> net.minecraft.ChatFormatting.RED;
            case "marks_in" -> net.minecraft.ChatFormatting.YELLOW;
            case "streak" -> net.minecraft.ChatFormatting.GOLD;
            default -> net.minecraft.ChatFormatting.GRAY;
        };
        net.minecraft.network.chat.MutableComponent line = net.minecraft.network.chat.Component.literal(title).withStyle(col);
        if (!text.isEmpty()) line.append(net.minecraft.network.chat.Component.literal(": " + text).withStyle(net.minecraft.ChatFormatting.WHITE));
        mc.player.displayClientMessage(line, false);
    }

    static String defaultIcon(String kind) {
        return switch (kind) {
            case "bounty" -> "target";
            case "streak" -> "flame";
            default -> "coin";
        };
    }

    private static String str(JsonObject o, String k, String def) {
        try {
            return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : def;
        } catch (Throwable t) {
            return def;
        }
    }

    private static long num(JsonObject o, String k, long def) {
        try {
            return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : def;
        } catch (Throwable t) {
            return def;
        }
    }
}
