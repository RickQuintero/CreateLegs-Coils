package com.example.aeronautics_ik.registry;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.block.AdvancedGyroscopeBlock;
import com.example.aeronautics_ik.block.BrainControllerBlock;
import com.example.aeronautics_ik.block.ElectroLiftCoilBlock;
import com.example.aeronautics_ik.block.GaitClockBlock;
import com.example.aeronautics_ik.block.HeavyElectroLiftBlock;
import com.example.aeronautics_ik.block.HumanoidBrainControllerBlock;
import com.example.aeronautics_ik.block.SuperconductorBlock;
import com.example.aeronautics_ik.block.TurretBlock;
import com.example.aeronautics_ik.block.VelocityInterfaceBlock;
import com.example.aeronautics_ik.turret.TurretType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {

    public static final DeferredRegister.Blocks BLOCKS =
            DeferredRegister.createBlocks(AeronauticsIK.MOD_ID);

    public static final DeferredBlock<BrainControllerBlock> BRAIN_CONTROLLER =
            BLOCKS.register("brain_controller", () ->
                    new BrainControllerBlock(BlockBehaviour.Properties.of()
                            .strength(3.0f)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    public static final DeferredBlock<HumanoidBrainControllerBlock> HUMANOID_BRAIN_CONTROLLER =
            BLOCKS.register("humanoid_brain_controller", () ->
                    new HumanoidBrainControllerBlock(BlockBehaviour.Properties.of()
                            .strength(3.0f)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    public static final DeferredBlock<SuperconductorBlock> SUPERCONDUCTOR =
            BLOCKS.register("superconductor", () ->
                    new SuperconductorBlock(BlockBehaviour.Properties.of()
                            .strength(2.5f)
                            .requiresCorrectToolForDrops()
                            .lightLevel(s -> 8)));   // a full, opaque cube: faces against neighbours are culled

    public static final DeferredBlock<GaitClockBlock> GAIT_CLOCK =
            BLOCKS.register("gait_clock", () ->
                    new GaitClockBlock(BlockBehaviour.Properties.of()
                            .strength(2.5f)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    public static final DeferredBlock<HeavyElectroLiftBlock> HEAVY_ELECTRO_LIFT =
            BLOCKS.register("heavy_electro_lift", () ->
                    new HeavyElectroLiftBlock(BlockBehaviour.Properties.of()
                            .strength(3.5f)
                            .requiresCorrectToolForDrops()
                            .lightLevel(s -> s.getValue(HeavyElectroLiftBlock.ACTIVE) ? 15 : 0)
                            .noOcclusion()));

    public static final DeferredBlock<ElectroLiftCoilBlock> ELECTRO_LIFT_COIL =
            BLOCKS.register("electro_lift_coil", () ->
                    new ElectroLiftCoilBlock(BlockBehaviour.Properties.of()
                            .strength(3.0f)
                            .requiresCorrectToolForDrops()
                            .lightLevel(s -> s.getValue(ElectroLiftCoilBlock.POWERED) ? 15 : 0)
                            .noOcclusion()));

    public static final DeferredBlock<AdvancedGyroscopeBlock> ADVANCED_GYROSCOPE =
            BLOCKS.register("advanced_gyroscope", () ->
                    new AdvancedGyroscopeBlock(BlockBehaviour.Properties.of()
                            .strength(3.5f)
                            .requiresCorrectToolForDrops()
                            .lightLevel(s -> s.getValue(AdvancedGyroscopeBlock.POWERED) ? 10 : 4)
                            .noOcclusion()));

    public static final DeferredBlock<VelocityInterfaceBlock> VELOCITY_INTERFACE =
            BLOCKS.register("velocity_interface", () ->
                    new VelocityInterfaceBlock(BlockBehaviour.Properties.of()
                            .strength(2.0f)
                            .requiresCorrectToolForDrops()
                            .lightLevel(s -> 4)   // dim CRT glow
                            .noOcclusion()));

    public static final DeferredBlock<TurretBlock> PLASMA_TURRET = turret("plasma_turret", TurretType.PLASMA);
    public static final DeferredBlock<TurretBlock> LASER_TURRET = turret("laser_turret", TurretType.LASER);
    public static final DeferredBlock<TurretBlock> COIL_TURRET = turret("coil_turret", TurretType.COIL);

    private static DeferredBlock<TurretBlock> turret(String name, TurretType type) {
        return BLOCKS.register(name, () -> new TurretBlock(type, BlockBehaviour.Properties.of()
                .strength(3.5f)
                .requiresCorrectToolForDrops()
                .lightLevel(s -> s.getValue(TurretBlock.POWERED) ? 7 : 0)
                .noOcclusion()));
    }

    private ModBlocks() {}
}
