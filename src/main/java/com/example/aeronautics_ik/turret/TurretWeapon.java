package com.example.aeronautics_ik.turret;

import com.example.aeronautics_ik.blockentity.TurretBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** What a turret does when it fires. The turret aims; the weapon only ever acts along the barrel. */
public interface TurretWeapon {

    /**
     * @param muzzle the end of the barrel, in the world
     * @param aim    the barrel's direction, in the world
     * @param target what the turret is tracking; null means it's firing along its forward direction
     * @param firing ticks since this firing run began
     */
    record Shot(ServerLevel level, TurretBlockEntity turret, Vec3 muzzle, Vec3 aim, @Nullable LivingEntity target, int firing) {}

    /** Called every tick the turret is powered and on aim. */
    void fire(Shot shot);

    /** Speed of this weapon's shots, for leading targets; 0 if they arrive instantly. */
    default double shotSpeed() {
        return 0;
    }
}
