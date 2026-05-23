package com.example.aeronautics_ik.client.sound;

import com.example.aeronautics_ik.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Client-side looping sound for an active ElectroLiftCoil.
 *
 * Volume and pitch smoothly interpolate toward target values derived from the
 * current redstone power level (0–15).  The instance automatically stops if no
 * update packet arrives for MAX_STALE ticks (~2 s), or when power drops to 0
 * and the volume has faded to near-silence.
 */
public class CoilSoundInstance extends AbstractTickableSoundInstance {

    private static final int   MAX_STALE      = 40;
    private static final float VOL_LERP       = 0.07f;
    private static final float PITCH_LERP     = 0.05f;
    private static final float FALLOFF_RADIUS = 15f;

    private final BlockPos key;
    private float   targetVolume = 0.0f;
    private float   targetPitch  = 0.80f;
    private float   baseVolume   = 0.0f;
    private int     staleTicks   = 0;
    private boolean isStopped    = false;

    @Override public boolean isStopped() { return isStopped; }

    public CoilSoundInstance(BlockPos key, Vec3 pos) {
        super(ModSounds.COIL_HUM.get(), SoundSource.BLOCKS,
              SoundInstance.createUnseededRandom());
        this.key         = key;
        this.looping     = true;
        this.delay       = 0;
        this.volume      = 0.0f;
        this.pitch       = 0.80f;
        this.x           = pos.x;
        this.y           = pos.y;
        this.z           = pos.z;
        this.attenuation = SoundInstance.Attenuation.NONE;
    }

    public BlockPos getKey() { return key; }

    /** Called by BlockSoundManager every ~3 game ticks when a packet arrives. */
    public void update(Vec3 pos, int power) {
        staleTicks = 0;
        this.x = pos.x;
        this.y = pos.y;
        this.z = pos.z;

        float t = power / 15.0f;
        // Volume: barely audible at low power, moderate at max — stays in background
        targetVolume = (power > 0) ? (0.04f + t * 0.16f) : 0.0f;
        // Pitch: low throb at minimum power, higher electromagnetic whine at max
        targetPitch  = 0.72f + t * 0.40f;
    }

    @Override
    public void tick() {
        if (++staleTicks > MAX_STALE) {
            this.isStopped = true;
            return;
        }

        // Lerp base volume then apply linear distance falloff
        baseVolume += (targetVolume - baseVolume) * VOL_LERP;

        float falloff = 1.0f;
        net.minecraft.client.player.LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            double dist = Math.sqrt(
                    (player.getX() - x) * (player.getX() - x) +
                    (player.getY() - y) * (player.getY() - y) +
                    (player.getZ() - z) * (player.getZ() - z));
            falloff = Math.max(0f, 1f - (float) (dist / FALLOFF_RADIUS));
        }
        this.volume = baseVolume * falloff;
        this.pitch += (targetPitch - this.pitch) * PITCH_LERP;

        // Once power is removed and we've faded to near-silence, stop the instance
        if (targetVolume == 0.0f && this.volume < 0.005f) {
            this.isStopped = true;
        }
    }

    @Override
    public boolean canStartSilent() { return true; }
}
