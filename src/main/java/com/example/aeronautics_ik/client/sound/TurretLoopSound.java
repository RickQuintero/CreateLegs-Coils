package com.example.aeronautics_ik.client.sound;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * One continuous sound of a running turret: started once, then only moved and faded until it's released. The file loops
 * in OpenAL itself, so there's no gap to hear and no work per tick beyond setting a volume.
 *
 * Played at ship coordinates, Sable carries the sound along with the ship, Doppler included.
 */
public final class TurretLoopSound extends AbstractTickableSoundInstance {

    private final float riseStep, fallStep;
    private float targetVolume, targetPitch;
    private boolean released;

    public TurretLoopSound(SoundEvent sound, double x, double y, double z, float pitch, float riseStep, float fallStep) {
        super(sound, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.looping = true;
        this.delay = 0;
        this.volume = 0.001f;
        this.pitch = this.targetPitch = pitch;
        this.riseStep = riseStep;
        this.fallStep = fallStep;
        move(x, y, z);
    }

    public void move(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public void target(float volume, float pitch) {
        targetVolume = volume;
        targetPitch = pitch;
    }

    /** Fades out, sagging to {@code pitch} on the way, then ends. */
    public void release(float pitch) {
        released = true;
        targetVolume = 0;
        targetPitch = pitch;
    }

    @Override
    public void tick() {
        volume = TurretAudioMix.approach(volume, targetVolume, volume < targetVolume ? riseStep : fallStep);
        pitch = TurretAudioMix.approach(pitch, targetPitch, 0.02f);
        if (released && volume <= 0.005f) stop();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
