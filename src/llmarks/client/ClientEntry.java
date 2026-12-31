package llmarks.client;

import llmarks.client.hud.MarksHud;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

// Client side start-up. Only loaded on a client.
public final class ClientEntry {
    private ClientEntry() {}

    public static void init(IEventBus modBus, net.neoforged.fml.ModContainer container) {
        MarksHud.init(modBus);
        // Mods > Live and Let Fixes > Config: NeoForge's own config screen for the llfixes options.
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                net.neoforged.neoforge.client.gui.ConfigurationScreen::new);
        ScreenRegistry.register(HelloScreen.ID, HelloScreen.MODEL_VERSION, HelloScreen::new);
        // The Marks Exchange and the Bank (his word Dec 24: on in the test build, no Java flag needed).
        ScreenRegistry.register(TradeScreen.ID, TradeScreen.MODEL_VERSION, TradeScreen::new);
        ScreenRegistry.register(BankScreen.ID, BankScreen.MODEL_VERSION, BankScreen::new);
        ScreenRegistry.register(StallScreen.ID, StallScreen.MODEL_VERSION, StallScreen::new);
        ScreenRegistry.register(EngraverScreen.ID, EngraverScreen.MODEL_VERSION, EngraverScreen::new);   // Dec 28: rename service
        ScreenRegistry.register(OutfitterScreen.ID, OutfitterScreen.MODEL_VERSION, OutfitterScreen::new);   // Dec 29: cosmetics wardrobe
        // Item tooltips (Dec 28): our skins for notes and build-only blocks, Shift for value on the rest.
        NeoForge.EVENT_BUS.addListener(ItemTips::onTooltip);
        NeoForge.EVENT_BUS.addListener(ItemTips::onRender);
        NeoForge.EVENT_BUS.addListener(llmarks.client.hud.InventoryBalance::onRender);
        NeoForge.EVENT_BUS.addListener(TitleTags::onNameTag);
        NeoForge.EVENT_BUS.addListener(JoinLines::onChat);
        NeoForge.EVENT_BUS.addListener(JoinLines::onTick);
        TitleDummy.register(); // TEST ONLY: /lltest dummy, remove before release
        NeoForge.EVENT_BUS.addListener(ClientEntry::onLoggingIn);
        NeoForge.EVENT_BUS.addListener(ClientEntry::onLoggingOut);
    }

    private static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        MarksClient.reset();
        MarksHud.reset();
        ItemTips.reset();
        TitleTags.reset();
        JoinLines.reset();
        TitleDummy.reset();
        MarksClient.sendHello();
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ItemTips.reset();
        TitleTags.reset();
        JoinLines.reset();
        TitleDummy.reset();
        MarksClient.reset();
        MarksHud.reset();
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
