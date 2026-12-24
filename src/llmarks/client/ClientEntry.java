package llmarks.client;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

// Client side start-up. Only loaded on a client.
public final class ClientEntry {
    private ClientEntry() {}

    public static void init() {
        ScreenRegistry.register(HelloScreen.ID, HelloScreen.MODEL_VERSION, HelloScreen::new);
        NeoForge.EVENT_BUS.addListener(ClientEntry::onLoggingIn);
        NeoForge.EVENT_BUS.addListener(ClientEntry::onLoggingOut);
    }

    private static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        MarksClient.reset();
        MarksClient.sendHello();
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        MarksClient.reset();
    }

    // Called by the payload handler. Always runs the router on the client's main thread.
    public static void onS2C(String json) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            mc.execute(() -> MarksClient.handle(json));
            return;
        }
        MarksClient.handle(json);
    }
}
