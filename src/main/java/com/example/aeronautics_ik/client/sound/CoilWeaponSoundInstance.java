package com.example.aeronautics_ik.client.sound;

import com.example.aeronautics_ik.client.CoilBeamEffects;
import com.example.aeronautics_ik.registry.ModSounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * The Electro Lift Coil's hum, looping on a player while they fire a Coil Weapon. Follows the shooter,
 * swells in quickly when firing starts and fades out when it stops.
 */
public class CoilWeaponSoundInstance extends AbstractTickableSoundInstance {

    private static final float FULL_VOLUME = 0.55f;
    private final LivingEntity shooter;
    private boolean fading;

    public CoilWeaponSoundInstance(LivingEntity shooter) {
        super(ModSounds.COIL_HUM.get(), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.shooter = shooter;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.05f;
        this.pitch = 1.15f;
        this.x = shooter.getX();
        this.y = shooter.getY();
        this.z = shooter.getZ();
    }

    public void fadeOut() {
        fading = true;
    }

    @Override
    public void tick() {
        if (shooter.isRemoved() || (!fading && !CoilBeamEffects.isFiring(shooter.getId()))) fading = true;
        x = shooter.getX();
        y = shooter.getEyeY();
        z = shooter.getZ();
        if (fading) {
            volume *= 0.6f;
            if (volume < 0.01f) stop();
        } else {
            volume += (FULL_VOLUME - volume) * 0.35f;
            pitch = 1.1f + (float) Math.sin(shooter.tickCount * 0.6) * 0.04f;   // a slight electrical warble
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
