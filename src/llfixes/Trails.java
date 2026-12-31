package llfixes;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

// The Outfitter's own trail particles (his approved art, Dec 31): llfixes:snowfall and llfixes:ash. The server sends them
// behind a player who wears the trail; the client draws them (llmarks.client.TrailParticles).
public final class Trails {
    static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, "llfixes");
    public static final Supplier<SimpleParticleType> SNOWFALL = PARTICLES.register("snowfall", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> ASH = PARTICLES.register("ash", () -> new SimpleParticleType(false));

    private Trails() {}

    public static void init(IEventBus modBus) {
        PARTICLES.register(modBus);
    }
}
