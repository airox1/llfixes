package llfixes;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

// The Outfitter's own trail particles (his approved art): llfixes:snowfall and llfixes:ash (Dec 31), then bubbles, glyphs,
// wildflower and wildflower_stand (Jan 2). The server sends them
// behind a player who wears the trail; the client draws them (llmarks.client.TrailParticles).
public final class Trails {
    static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, "llfixes");
    public static final Supplier<SimpleParticleType> SNOWFALL = PARTICLES.register("snowfall", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> ASH = PARTICLES.register("ash", () -> new SimpleParticleType(false));
    // part 2 (his spec, Jan 2): Bubbles, Glyphs and Wildflowers (flat ones on the ground, and standing ones)
    public static final Supplier<SimpleParticleType> BUBBLES = PARTICLES.register("bubbles", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> GLYPHS = PARTICLES.register("glyphs", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> WILDFLOWER = PARTICLES.register("wildflower", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> WILDFLOWER_STAND = PARTICLES.register("wildflower_stand", () -> new SimpleParticleType(false));

    private Trails() {}

    public static void init(IEventBus modBus) {
        PARTICLES.register(modBus);
    }
}
