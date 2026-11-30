package llquestfix.mixin;

import earth.terrarium.heracles.client.HeraclesClient;
import net.neoforged.bus.api.IEventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Heracles 2.0.x doesn't call HeraclesClient.init() on NeoForge, so the first quest sync from
// a server fails and kicks you (Heracles issue #292). We just call it ourselves on client start.
@Mixin(targets = "earth.terrarium.heracles.forge.HeraclesNeoForgeClient", remap = false)
public abstract class HeraclesClientInitMixin {
    @Inject(method = "init", at = @At("HEAD"), remap = false)
    private static void llquestfix$init(IEventBus bus, CallbackInfo ci) {
        HeraclesClient.init();
    }
}
