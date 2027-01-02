package llmarks.client;

import llfixes.Trails;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import org.joml.Quaternionf;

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
        e.registerSpriteSet(Trails.BUBBLES.get(), sprites -> (type, level, x, y, z, dx, dy, dz) -> new Bubble(level, x, y, z, dx, dz, sprites));
        e.registerSpriteSet(Trails.GLYPHS.get(), sprites -> (type, level, x, y, z, dx, dy, dz) -> new Glyph(level, x, y, z, dx, dz, sprites));
        e.registerSpriteSet(Trails.WILDFLOWER.get(), sprites -> (type, level, x, y, z, dx, dy, dz) -> new Flower(level, x, y, z, sprites, false));
        e.registerSpriteSet(Trails.WILDFLOWER_STAND.get(), sprites -> (type, level, x, y, z, dx, dy, dz) -> new Flower(level, x, y, z, sprites, true));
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
            quadSize = 0.15f * (0.9f + random.nextFloat() * 0.2f);   // his test.17 note: a bit bigger (was 0.125, a quarter block)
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
                // his test.16 note: puffed out from the feet behind you (not falling from above), then drifting down
                // slowly with a gentle side-to-side sway and settling on the ground
                xd = xd * 0.95 + sway * 0.0025;
                zd = zd * 0.95 + Mth.cos(age * 0.35f + phase) * 0.0025;
                yd = Math.max(yd * 0.95 - 0.0025, -0.03);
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

    // ---- part 2, his spec (Jan 2). Each particle's json lists its sprites in a fixed order, so sprites.get(i, n - 1)
    // is sprite i of n. 1 tick = 50 ms. ----

    // the side-to-side direction for a wobble: across the drift, or any way if there is no drift
    static float[] across(double dx, double dz, float r) {
        double l = Math.sqrt(dx * dx + dz * dz);
        if (l < 1e-4) return new float[]{Mth.cos(r), Mth.sin(r)};
        return new float[]{(float) (-dz / l), (float) (dx / l)};
    }

    // Bubbles: bubble_0-3 (0 and 1 twice as likely as 2 and 3), rise from about 0.03-0.05 a tick slowing x0.985, drift
    // back a little (the server's push), wobble side to side at 0.45 rad a tick; after 20-30 ticks pop_0, pop_1, pop_2
    // for 2 ticks each, then gone. No fade. Translucent: the bubble body has partial alpha.
    static final class Bubble extends TextureSheetParticle {
        static final int[] PICK = {0, 0, 1, 1, 2, 3};
        static final float WOBBLE = 0.035f;   // blocks either side
        final SpriteSet sprites;
        final float phase, ax, az;
        final int live;

        Bubble(ClientLevel level, double x, double y, double z, double dx, double dz, SpriteSet sprites) {
            super(level, x, y, z);
            this.sprites = sprites;
            xd = dx;
            zd = dz;
            yd = 0.03 + random.nextFloat() * 0.02;
            setSprite(sprites.get(PICK[random.nextInt(PICK.length)], 6));
            quadSize = 0.15f;   // a bit bigger than a quarter block, like Snowfall and Ash (his test.17 note); sizes are in the art
            phase = random.nextFloat() * Mth.TWO_PI;
            float[] a = across(dx, dz, random.nextFloat() * Mth.TWO_PI);
            ax = a[0];
            az = a[1];
            live = 20 + random.nextInt(11);
            lifetime = live + 6;
            hasPhysics = true;
            gravity = 0;
            friction = 1;
        }

        @Override
        public void tick() {
            xo = x;
            yo = y;
            zo = z;
            if (age++ >= lifetime) { remove(); return; }
            if (age > live) {   // popping: stays where it is
                setSprite(sprites.get(4 + Math.min(2, (age - live - 1) / 2), 6));
                return;
            }
            yd *= 0.985;
            xd *= 0.96;
            zd *= 0.96;
            float w = WOBBLE * (Mth.sin(age * 0.45f + phase) - Mth.sin((age - 1) * 0.45f + phase));
            move(xd + ax * w, yd, zd + az * w);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }

    // Glyphs: one random letter for its whole life (glyph_<l>_0 steady, _1 the glitch frame), full-bright, rising slowly
    // and drifting back with drag x0.94; each tick about a 1 in 8 chance to glitch for 1-2 ticks; 26-34 ticks, fading to
    // 0 over the second half, with a small brightness pulse.
    static final class Glyph extends TextureSheetParticle {
        final SpriteSet sprites;
        final int letter;
        final float phase;
        int glitch;

        Glyph(ClientLevel level, double x, double y, double z, double dx, double dz, SpriteSet sprites) {
            super(level, x, y, z);
            this.sprites = sprites;
            xd = dx;
            zd = dz;
            yd = 0.03 + random.nextFloat() * 0.015;   // from the feet (his test.16 note), rising slowly to about waist height
            letter = random.nextInt(26);
            setSprite(sprites.get(letter * 2, 51));
            quadSize = 0.125f;
            phase = random.nextFloat() * Mth.TWO_PI;
            lifetime = 26 + random.nextInt(9);
            hasPhysics = false;
            gravity = 0;
            friction = 1;
        }

        @Override
        public void tick() {
            xo = x;
            yo = y;
            zo = z;
            if (age++ >= lifetime) { remove(); return; }
            if (glitch > 0) glitch--;
            else if (random.nextInt(8) == 0) glitch = 1 + random.nextInt(2);
            setSprite(sprites.get(letter * 2 + (glitch > 0 ? 1 : 0), 51));
            xd *= 0.94;
            yd *= 0.94;
            zd *= 0.94;
            move(xd, yd, zd);
            float half = lifetime / 2f;
            alpha = age <= half ? 1f : Math.max(0f, 1f - (age - half) / half);
            float b = 0.9f + 0.1f * Mth.sin(age * 0.6f + phase);
            setColor(b, b, b);
        }

        @Override
        protected int getLightColor(float partialTick) {
            return 0xF000F0;   // full bright (15, 15)
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }

    // Wildflowers: the server sends each one at the top of a solid block with air above, near the feet. Flat ones
    // (wildflower_0-5, _0 buds for 3 ticks then _1 open) lie face up 0.01 above the block at half a block across (1
    // sprite px = 1/16 block), turned 0/90/180/270. Standing ones (wildflower_stand_0-3) face the camera, same size, with
    // the bottom edge on the block top, and don't move. Both live 34-38 ticks and fade to 0 over the last 10, lit by the
    // block above the ground block.
    static final class Flower extends TextureSheetParticle {
        final SpriteSet sprites;
        final boolean standing;
        final int variant;
        final float turn;

        Flower(ClientLevel level, double x, double y, double z, SpriteSet sprites, boolean standing) {
            super(level, x, y + (standing ? 0.25 : 0.01), z);
            this.sprites = sprites;
            this.standing = standing;
            xd = yd = zd = 0;
            quadSize = 0.25f;   // half a block across
            variant = random.nextInt(standing ? 4 : 6);
            turn = random.nextInt(4) * Mth.HALF_PI;
            setSprite(standing ? sprites.get(variant, 3) : sprites.get(variant * 2, 11));
            lifetime = 34 + random.nextInt(5);
            hasPhysics = false;
            gravity = 0;
            friction = 1;
        }

        @Override
        public void tick() {
            xo = x;
            yo = y;
            zo = z;
            if (age++ >= lifetime) { remove(); return; }
            if (!standing) setSprite(sprites.get(variant * 2 + (age >= 3 ? 1 : 0), 11));
            int left = lifetime - age;
            alpha = left >= 10 ? 1f : Math.max(0f, left / 10f);
        }

        @Override
        public SingleQuadParticle.FacingCameraMode getFacingCameraMode() {
            return SingleQuadParticle.FacingCameraMode.LOOKAT_Y;
        }

        @Override
        public void render(VertexConsumer buffer, Camera camera, float partialTick) {
            if (standing) { super.render(buffer, camera, partialTick); return; }
            // flat on the ground: the quad's face (local +Z) turned to face up, then spun about the vertical
            Quaternionf q = new Quaternionf().rotationY(turn).rotateX(-Mth.HALF_PI);
            renderRotatedQuad(buffer, camera, q, partialTick);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }
}
