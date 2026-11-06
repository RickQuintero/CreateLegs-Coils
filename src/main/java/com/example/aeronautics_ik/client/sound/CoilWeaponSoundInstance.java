package com.example.aeronautics_ik.client.sound;

import com.example.aeronautics_ik.client.CoilBeamEffects;
import com.example.aeronautics_ik.registry.ModSounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The Electro Lift Coil's hum, looping on a player while they fire a Coil Weapon. Follows the shooter,
 * swells in quickly when firing starts and fades out when it stops.
 */
public class CoilWeaponSoundInstance extends AbstractTickableSoundInstance {

    private static final float FULL_VOLUME = 0.55f;
    private final Supplier<Vec3> position;
    private final BooleanSupplier running;
    private int age;
    private boolean fading;

    public CoilWeaponSoundInstance(LivingEntity shooter) {
        this(() -> new Vec3(shooter.getX(), shooter.getEyeY(), shooter.getZ()),
                () -> !shooter.isRemoved() && CoilBeamEffects.isFiring(shooter.getId()));
    }

    /** A hum at a point that may move: a Coil Turret's muzzle. It fades out once {@code running} says stop. */
    public CoilWeaponSoundInstance(Supplier<Vec3> position, BooleanSupplier running) {
        super(ModSounds.COIL_HUM.get(), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.position = position;
        this.running = running;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.05f;
        this.pitch = 1.15f;
        Vec3 p = position.get();
        this.x = p.x;
        this.y = p.y;
        this.z = p.z;
    }

    public void fadeOut() {
        fading = true;
    }

    @Override
    public void tick() {
        if (!fading && !running.getAsBoolean()) fading = true;
        Vec3 p = position.get();
        x = p.x;
        y = p.y;
        z = p.z;
        age++;
        if (fading) {
            volume *= 0.6f;
            if (volume < 0.01f) stop();
        } else {
            volume += (FULL_VOLUME - volume) * 0.35f;
            pitch = 1.1f + (float) Math.sin(age * 0.6) * 0.04f;   // a slight electrical warble
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
