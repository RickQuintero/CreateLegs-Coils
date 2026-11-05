package com.example.aeronautics_ik.registry;

import com.example.aeronautics_ik.AeronauticsIK;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;

/**
 * Data-driven damage types (defined in data/aeronautics_ik/damage_type/).
 * coil_discharge is also in minecraft:no_knockback, so a Coil Weapon never pushes its target out of range.
 */
public final class ModDamageTypes {

    public static final ResourceKey<DamageType> COIL_DISCHARGE = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "coil_discharge"));

    public static DamageSource coilDischarge(Entity attacker) {
        return new DamageSource(attacker.level().registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(COIL_DISCHARGE), attacker);
    }

    private ModDamageTypes() {}
}
