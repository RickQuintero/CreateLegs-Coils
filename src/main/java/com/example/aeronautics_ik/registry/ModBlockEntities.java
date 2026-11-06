package com.example.aeronautics_ik.registry;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.AdvancedGyroscopeBlockEntity;
import com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity;
import com.example.aeronautics_ik.blockentity.ElectroLiftCoilBlockEntity;
import com.example.aeronautics_ik.blockentity.GaitClockBlockEntity;
import com.example.aeronautics_ik.blockentity.HeavyElectroLiftBlockEntity;
import com.example.aeronautics_ik.blockentity.HumanoidBrainControllerBlockEntity;
import com.example.aeronautics_ik.blockentity.SuperconductorBlockEntity;
import com.example.aeronautics_ik.blockentity.TurretBlockEntity;
import com.example.aeronautics_ik.blockentity.VelocityInterfaceBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, AeronauticsIK.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BrainControllerBlockEntity>>
            BRAIN_CONTROLLER = BLOCK_ENTITIES.register("brain_controller", () ->
                    BlockEntityType.Builder
                            .of(BrainControllerBlockEntity::new, ModBlocks.BRAIN_CONTROLLER.get())
                            .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HumanoidBrainControllerBlockEntity>>
            HUMANOID_BRAIN_CONTROLLER = BLOCK_ENTITIES.register("humanoid_brain_controller", () ->
                    BlockEntityType.Builder
                            .of(HumanoidBrainControllerBlockEntity::new, ModBlocks.HUMANOID_BRAIN_CONTROLLER.get())
                            .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SuperconductorBlockEntity>>
            SUPERCONDUCTOR = BLOCK_ENTITIES.register("superconductor", () ->
                    BlockEntityType.Builder
                            .of(SuperconductorBlockEntity::new, ModBlocks.SUPERCONDUCTOR.get())
                            .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GaitClockBlockEntity>>
            GAIT_CLOCK = BLOCK_ENTITIES.register("gait_clock", () ->
                    BlockEntityType.Builder
                            .of(GaitClockBlockEntity::new, ModBlocks.GAIT_CLOCK.get())
                            .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HeavyElectroLiftBlockEntity>>
            HEAVY_ELECTRO_LIFT = BLOCK_ENTITIES.register("heavy_electro_lift", () ->
                    BlockEntityType.Builder
                            .of(HeavyElectroLiftBlockEntity::new, ModBlocks.HEAVY_ELECTRO_LIFT.get())
                            .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ElectroLiftCoilBlockEntity>>
            ELECTRO_LIFT_COIL = BLOCK_ENTITIES.register("electro_lift_coil", () ->
                    BlockEntityType.Builder
                            .of(ElectroLiftCoilBlockEntity::new, ModBlocks.ELECTRO_LIFT_COIL.get())
                            .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AdvancedGyroscopeBlockEntity>>
            ADVANCED_GYROSCOPE = BLOCK_ENTITIES.register("advanced_gyroscope", () ->
                    BlockEntityType.Builder
                            .of(AdvancedGyroscopeBlockEntity::new, ModBlocks.ADVANCED_GYROSCOPE.get())
                            .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<VelocityInterfaceBlockEntity>>
            VELOCITY_INTERFACE = BLOCK_ENTITIES.register("velocity_interface", () ->
                    BlockEntityType.Builder
                            .of(VelocityInterfaceBlockEntity::new, ModBlocks.VELOCITY_INTERFACE.get())
                            .build(null));

    /** All three turrets: the block says which one it is. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TurretBlockEntity>>
            TURRET = BLOCK_ENTITIES.register("turret", () ->
                    BlockEntityType.Builder
                            .of(TurretBlockEntity::new, ModBlocks.PLASMA_TURRET.get(), ModBlocks.LASER_TURRET.get(), ModBlocks.COIL_TURRET.get())
                            .build(null));

    private ModBlockEntities() {}
}
