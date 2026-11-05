package com.example.aeronautics_ik.client.sound;

import com.example.aeronautics_ik.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Client-side looping sound for an active Superconductor.
 *
 * Reliability design:
 *  • Orphan detection: counts how many update() calls have occurred since the
 *    last tick().  If tick() stops being called (engine silently dropped the
 *    play request), updatesSinceLastTick keeps climbing.  BlockSoundManager
 *    checks isOrphaned() and re-plays if necessary.
 *  • MAX_STALE = 400 ticks (~20 s): temporary packet gaps during sub-level
 *    transitions or chunk boundary crossings cannot drop the hum.
 *  • VOL_IDLE is raised so the sound is always clearly audible at rest.
 */
public class SuperconductorSoundInstance extends AbstractTickableSoundInstance {

    private static final int MAX_STALE = 400; // ~20 s — very resilient to packet gaps

    // ── Pitch curve (velocity-driven) ─────────────────────────────────────────
    private static final float PITCH_IDLE  = 0.50f;
    private static final float PITCH_MAX   = 1.50f;
    private static final float HIGH_SPEED  = 15.00f; // blocks/3-tick interval ≈ 100 m/s

    // ── Volume (fixed — always audible regardless of speed) ───────────────────
    private static final float VOL_IDLE    = 0.20f;
    private static final float VOL_MOVING  = 0.28f;
    private static final float CRUISE_SPEED = 0.50f; // speed at which volume is full

    // ── Smoothing ─────────────────────────────────────────────────────────────
    private static final float VOL_LERP        = 0.04f;
    private static final float PITCH_LERP      = 0.65f;
    private static final float SPEED_LERP_UP   = 0.50f;
    private static final float SPEED_LERP_DOWN = 0.06f;

    /** Max distance (blocks) at which the hum is audible — used for manual falloff. */
    private static final float FALLOFF_RADIUS = 15f;

    // ── State ─────────────────────────────────────────────────────────────────
    private final BlockPos key;
    private int     staleTicks             = 0;
    private boolean isStopped              = false;
    private int     updatesSinceLastTick   = 0;

    private Vec3  lastPos     = null;
    private float smoothSpeed = 0.0f;
    private float targetPitch = PITCH_IDLE;
    private float targetVol   = VOL_IDLE;
    /** Lerped base volume before distance scaling is applied. */
    private float baseVolume  = 0.0f;
    private float loudness    = 1.0f;

    @Override public boolean isStopped() { return isStopped; }

    /** True when the sound engine has stopped calling tick() — sound was dropped. */
    public boolean isOrphaned() { return updatesSinceLastTick > 3; }

    public SuperconductorSoundInstance(BlockPos key, Vec3 pos) {
        super(ModSounds.SUPER_HUM.get(), SoundSource.BLOCKS,
              SoundInstance.createUnseededRandom());
        this.key         = key;
        this.looping     = true;
        this.delay       = 0;
        this.volume      = 0.0f;
        this.pitch       = PITCH_IDLE;
        this.x           = pos.x;
        this.y           = pos.y;
        this.z           = pos.z;
        this.lastPos     = pos;
        // Disable OpenAL's own distance attenuation — we compute linear falloff
        // manually in tick() so the curve is exactly 0→1 over FALLOFF_RADIUS blocks.
        this.attenuation = SoundInstance.Attenuation.NONE;
    }

    public BlockPos getKey() { return key; }

    /** Volume multiplier (one hum stands for a whole ship's Superconductors: louder with more of them). */
    public void setLoudness(float loudness) {
        this.loudness = loudness;
    }

    public void update(Vec3 pos) {
        update(pos, lastPos == null ? 0f : (float) pos.distanceTo(lastPos));
    }

    /**
     * @param pos   where the hum is now
     * @param moved how far the ship moved since the last update (sets the pitch); separate from {@code pos}, which can
     *              slide along the ship as the listener walks
     */
    public void update(Vec3 pos, float moved) {
        staleTicks = 0;
        updatesSinceLastTick++;  // if tick() is running this resets to 0 between calls

        this.x = pos.x;
        this.y = pos.y;
        this.z = pos.z;

        if (lastPos != null) {
            float lerp  = (moved > smoothSpeed) ? SPEED_LERP_UP : SPEED_LERP_DOWN;
            smoothSpeed += (moved - smoothSpeed) * lerp;
        }
        lastPos = pos;

        float tPitch = Math.min(smoothSpeed / HIGH_SPEED,   1.0f);
        float tVol   = Math.min(smoothSpeed / CRUISE_SPEED, 1.0f);

        targetPitch = PITCH_IDLE + tPitch * (PITCH_MAX  - PITCH_IDLE);
        targetVol   = VOL_IDLE   + tVol   * (VOL_MOVING - VOL_IDLE);
    }

    @Override
    public void tick() {
        updatesSinceLastTick = 0; // engine is alive and calling us

        if (++staleTicks > MAX_STALE) {
            this.isStopped = true;
            return;
        }
        // Lerp the base volume independently of distance
        baseVolume += (targetVol - baseVolume) * VOL_LERP;

        // Linear distance falloff: full volume at 0 m, silent at FALLOFF_RADIUS
        float falloff = 1.0f;
        net.minecraft.client.player.LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            double dist = Math.sqrt(
                    (player.getX() - x) * (player.getX() - x) +
                    (player.getY() - y) * (player.getY() - y) +
                    (player.getZ() - z) * (player.getZ() - z));
            falloff = Math.max(0f, 1f - (float) (dist / FALLOFF_RADIUS));
        }
        this.volume = baseVolume * falloff * loudness;

        this.pitch += (targetPitch - this.pitch) * PITCH_LERP;
    }

    @Override
    public boolean canStartSilent() { return true; }
}
