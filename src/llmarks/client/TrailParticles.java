package llmarks.client;

import llfixes.Trails;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

// Snowfall and Ash trail flakes, his approved spec (Dec 31), modelled on vanilla cherry leaves: one random sprite of the
// eight picked at spawn (sizes are baked into the art, so one quad size), no frame animation; the spin comes from the
// quad's roll, a random start angle and a random speed either way (Ash about twice as fast as Snow). The server gives
// the starting velocity (backwards from the player); the motion after that is here.
public final class TrailParticles {
    private TrailParticles() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(TrailParticles::onProviders);
    }

    static void onProviders(RegisterParticleProvidersEvent e) {
        e.registerSpriteSet(Trails.SNOWFALL.get(), sprites -> (type, level, x, y, z, dx, dy, dz) -> new Flake(level, x, y, z, dx, dy, dz, sprites, false));
        e.registerSpriteSet(Trails.ASH.get(), sprites -> (type, level, x, y, z, dx, dy, dz) -> new Flake(level, x, y, z, dx, dy, dz, sprites, true));
    }

    static final class Flake extends TextureSheetParticle {
        final boolean ash;
        final float spin, phase;
        boolean landed;

        Flake(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites, boolean ash) {
            super(level, x, y, z);
            this.ash = ash;
            this.xd = dx;
            this.yd = dy;
            this.zd = dz;
            pickSprite(sprites);
            quadSize = 0.125f * (0.9f + random.nextFloat() * 0.2f);   // about a quarter block across, a little jitter
            roll = oRoll = random.nextFloat() * Mth.TWO_PI;
            float s = (ash ? 0.16f : 0.08f) * (0.6f + random.nextFloat() * 0.8f);   // radians a tick
            spin = random.nextBoolean() ? s : -s;
            phase = random.nextFloat() * Mth.TWO_PI;
            lifetime = ash ? 24 + random.nextInt(13) : 30 + random.nextInt(11);   // ash 1.2-1.8 s, snow 1.5-2 s
            hasPhysics = true;
            gravity = 0;
            friction = 1;
        }

        @Override
        public void tick() {
            xo = x;
            yo = y;
            zo = z;
            oRoll = roll;
            if (age++ >= lifetime) { remove(); return; }
            if (landed) return;   // snow stops at the ground
            roll += spin;
            float sway = Mth.sin(age * 0.35f + phase);
            if (ash) {
                // kicked up from the feet: rises, slows in the air, drifts back and wobbles a little
                xd = xd * 0.97 + (random.nextFloat() - 0.5f) * 0.004;
                zd = zd * 0.97 + (random.nextFloat() - 0.5f) * 0.004;
                yd = yd * 0.97 - 0.0015;
            } else {
                // falls slowly from chest height with a gentle side-to-side sway
                xd = xd * 0.96 + sway * 0.0025;
                zd = zd * 0.96 + Mth.cos(age * 0.35f + phase) * 0.0025;
                yd = Math.max(yd - 0.002, -0.045);
            }
            move(xd, yd, zd);
            if (onGround) {
                if (ash) { xd *= 0.7; zd *= 0.7; }
                else { landed = true; xd = yd = zd = 0; }
            }
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
        }
    }
}
