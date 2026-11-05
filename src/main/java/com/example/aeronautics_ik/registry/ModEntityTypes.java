package com.example.aeronautics_ik.registry;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.entity.LegProxyEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntityTypes {

    private ModEntityTypes() {}

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, AeronauticsIK.MOD_ID);

    /** Client-only stand-in that draws a ship-mounted leg, so it's in the shader pack's shadow pass. Never saved. */
    public static final DeferredHolder<EntityType<?>, EntityType<LegProxyEntity>> LEG_PROXY =
            ENTITY_TYPES.register("leg_proxy", () -> EntityType.Builder.<LegProxyEntity>of(LegProxyEntity::new, MobCategory.MISC)
                    .sized(0.1f, 0.1f)
                    .noSave()
                    .noSummon()
                    .fireImmune()
                    .clientTrackingRange(0)
                    .build("leg_proxy"));
}
