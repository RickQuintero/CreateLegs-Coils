package com.example.aeronautics_ik.registry;

import com.example.aeronautics_ik.AeronauticsIK;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModParticles {

    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(BuiltInRegistries.PARTICLE_TYPE, AeronauticsIK.MOD_ID);

    /**
     * Electric-arc spark: short-lived, fast, electric-blue → white.
     * Used by Superconductor (ambient levitation field) and
     * ElectroLiftCoil (directional thrust exhaust).
     *
     * overrideLimiter = false → respects the client's particle-density setting.
     */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> ELECTRIC_ARC =
            PARTICLE_TYPES.register("electric_arc", () -> new SimpleParticleType(false));

    private ModParticles() {}
}
