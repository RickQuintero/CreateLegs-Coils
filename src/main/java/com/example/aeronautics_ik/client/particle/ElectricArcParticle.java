package com.example.aeronautics_ik.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Electric-arc spark particle.
 *
 * Behaviour
 * ─────────
 * • Shoots out from the source point in the given velocity direction.
 * • Fast friction (0.85) makes it decelerate quickly over ~10 ticks.
 * • Negative gravity (−0.15) gives a slight upward drift — the
 *   "electromagnetic repulsion of gravity" feel.
 * • Lifetime 10–22 ticks; alpha fades with a power curve for a sharp pop.
 * • Color sweeps from bright white/cyan at birth → deep electric blue at death.
 * • Small quad size that shrinks over time (0.07–0.14 → near zero).
 *
 * Render
 * ──────
 * Uses PARTICLE_SHEET_TRANSLUCENT for proper alpha-blending.
 * Texture: assets/aeronautics_ik/textures/particle/electric_arc.png
 */
@OnlyIn(Dist.CLIENT)
public class ElectricArcParticle extends TextureSheetParticle {

    private ElectricArcParticle(ClientLevel level,
                                 double x, double y, double z,
                                 double vx, double vy, double vz,
                                 SpriteSet sprites) {
        super(level, x, y, z, vx, vy, vz);
        ThreadLocalRandom rand = ThreadLocalRandom.current();

        // Lifetime
        this.lifetime = 10 + rand.nextInt(13);      // 10–22 ticks

        // Physics feel — anti-gravity + fast stop
        this.gravity   = -0.15f;  // floats slightly upward after stopping
        this.friction  = 0.85f;   // rapid deceleration
        this.hasPhysics = true;   // collides with world geometry (sparks stick to surfaces)

        // Velocity: apply the given direction + tiny randomisation for turbulence
        this.xd = vx + (rand.nextDouble() - 0.5) * 0.12;
        this.yd = vy + (rand.nextDouble() - 0.5) * 0.12;
        this.zd = vz + (rand.nextDouble() - 0.5) * 0.12;

        // Size: small bright spark, starts large, shrinks in tick()
        this.quadSize = 0.07f + rand.nextFloat() * 0.07f;  // 0.07–0.14

        // Colour: bright white-cyan at birth
        this.rCol = 0.65f + rand.nextFloat() * 0.35f;  // 0.65–1.0
        this.gCol = 0.88f + rand.nextFloat() * 0.12f;  // 0.88–1.0
        this.bCol = 1.0f;
        this.alpha = 1.0f;

        this.pickSprite(sprites);
    }

    @Override
    public void tick() {
        super.tick();   // handles: xo/yo/zo save, age++, gravity, friction, move, removal
        if (this.removed) return;

        float t = (float) this.age / (float) this.lifetime;

        // Colour: sweep white → electric blue as the arc cools
        this.rCol = Math.max(0.04f, 0.9f  - t * 0.86f);   // 0.9 → 0.04 (deep blue)
        this.gCol = Math.max(0.25f, 0.95f - t * 0.62f);   // 0.95 → 0.25 (keeps some cyan)
        this.bCol = 1.0f;

        // Alpha: sharp pop (bright start, quick fade at the end)
        this.alpha = (float) Math.pow(Math.max(0.0, 1.0 - t * 1.25), 1.6);

        // Shrink as it ages
        this.quadSize *= 0.94f;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    // ── Factory ──────────────────────────────────────────────────────────────

    @OnlyIn(Dist.CLIENT)
    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new ElectricArcParticle(level, x, y, z, vx, vy, vz, sprites);
        }
    }
}
