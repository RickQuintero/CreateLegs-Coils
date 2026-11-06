package com.example.aeronautics_ik.registry;

import com.example.aeronautics_ik.AeronauticsIK;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Data-driven damage types (defined in data/aeronautics_ik/damage_type/).
 * coil_discharge is also in minecraft:no_knockback, so a Coil Weapon never pushes its target out of range.
 */
public final class ModDamageTypes {

    public static final ResourceKey<DamageType> COIL_DISCHARGE = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "coil_discharge"));

    public static final ResourceKey<DamageType> LASER_BEAM = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "laser_beam"));
    public static final ResourceKey<DamageType> PLASMA_BOLT = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "plasma_bolt"));

    public static DamageSource coilDischarge(Entity attacker) {
        return new DamageSource(attacker.level().registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(COIL_DISCHARGE), attacker);
    }

    /** A turret's discharge: no attacker, so mobs don't turn on the turret's owner. */
    public static DamageSource coilDischarge(Level level) {
        return new DamageSource(holder(level, COIL_DISCHARGE));
    }

    public static DamageSource laserBeam(Level level) {
        return new DamageSource(holder(level, LASER_BEAM));
    }

    public static DamageSource plasmaBolt(Level level, Entity bolt) {
        return new DamageSource(holder(level, PLASMA_BOLT), bolt);
    }

    private static Holder<DamageType> holder(Level level, ResourceKey<DamageType> key) {
        return level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key);
    }

    private ModDamageTypes() {}
}
