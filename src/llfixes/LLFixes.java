package llfixes;

import llmapfix.MapMigration;
import llmarks.bridge.MarksBridge;
import llmarks.net.MarksNet;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

// Live and Let Fixes. The mixins load on their own. This sets up the Marks screens link on both sides,
// and on clients runs the map copy and the Marks screen router.
@Mod("llfixes")
public final class LLFixes {
    public LLFixes(IEventBus modBus, ModContainer container) {
        try {
            MarksNet.modVersion = container.getModInfo().getVersion().toString();
        } catch (Throwable ignored) {
            // keep "unknown"
        }
        modBus.addListener(MarksNet::register);
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT, llmarks.MarksConfig.SPEC);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> MarksBridge.onLogout(e.getEntity().getUUID()));
        llbuild.BuildOnly.init(modBus);
        Trails.init(modBus);
        if (!FMLEnvironment.dist.isClient()) return;
        llmarks.client.TrailParticles.init(modBus);
        llbuild.client.BuildOnlyClient.init(modBus); // server side: no maps to copy, no screens
        llmarks.client.ClientEntry.init(modBus, container);
        try {
            MapMigration.run(FMLPaths.GAMEDIR.get(), msg -> System.out.println("[llfixes/map] " + msg));
        } catch (Throwable t) {
            System.out.println("[llfixes/map] skipped: " + t);
        }
    }
}
