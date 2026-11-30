package llfixes;

import llmapfix.MapMigration;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;

// Live and Let Fixes. The mixins load on their own, this just runs the map copy on clients.
@Mod("llfixes")
public final class LLFixes {
    public LLFixes() {
        try {
            Class.forName("net.minecraft.client.Minecraft", false, LLFixes.class.getClassLoader());
        } catch (Throwable t) {
            return; // server side, no maps to copy
        }
        try {
            MapMigration.run(FMLPaths.GAMEDIR.get(), msg -> System.out.println("[llfixes/map] " + msg));
        } catch (Throwable t) {
            System.out.println("[llfixes/map] skipped: " + t);
        }
    }
}
