package com.example.aeronautics_ik.registry;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.item.ProbeMoverItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {

    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(AeronauticsIK.MOD_ID);

    public static final DeferredItem<BlockItem> BRAIN_CONTROLLER =
            ITEMS.register("brain_controller", () ->
                    new BlockItem(ModBlocks.BRAIN_CONTROLLER.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> HUMANOID_BRAIN_CONTROLLER =
            ITEMS.register("humanoid_brain_controller", () ->
                    new BlockItem(ModBlocks.HUMANOID_BRAIN_CONTROLLER.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> SUPERCONDUCTOR =
            ITEMS.register("superconductor", () ->
                    new BlockItem(ModBlocks.SUPERCONDUCTOR.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> GAIT_CLOCK =
            ITEMS.register("gait_clock", () ->
                    new BlockItem(ModBlocks.GAIT_CLOCK.get(), new Item.Properties()));

    public static final DeferredItem<ProbeMoverItem> PROBE_MOVER =
            ITEMS.register("probe_mover", () ->
                    new ProbeMoverItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<BlockItem> HEAVY_ELECTRO_LIFT =
            ITEMS.register("heavy_electro_lift", () ->
                    new BlockItem(ModBlocks.HEAVY_ELECTRO_LIFT.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> ELECTRO_LIFT_COIL =
            ITEMS.register("electro_lift_coil", () ->
                    new BlockItem(ModBlocks.ELECTRO_LIFT_COIL.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> ADVANCED_GYROSCOPE =
            ITEMS.register("advanced_gyroscope", () ->
                    new BlockItem(ModBlocks.ADVANCED_GYROSCOPE.get(), new Item.Properties()));

    /** End-game short-range electrical weapon: the Electro Lift Coil's discharge, hand-held. */
    public static final DeferredItem<com.example.aeronautics_ik.item.CoilWeaponItem> COIL_WEAPON =
            ITEMS.register("coil_weapon", () ->
                    new com.example.aeronautics_ik.item.CoilWeaponItem(new Item.Properties()
                            .stacksTo(1).fireResistant().rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final DeferredItem<BlockItem> VELOCITY_INTERFACE =
            ITEMS.register("velocity_interface", () ->
                    new BlockItem(ModBlocks.VELOCITY_INTERFACE.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> PLASMA_TURRET =
            ITEMS.register("plasma_turret", () ->
                    new BlockItem(ModBlocks.PLASMA_TURRET.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> LASER_TURRET =
            ITEMS.register("laser_turret", () ->
                    new BlockItem(ModBlocks.LASER_TURRET.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> COIL_TURRET =
            ITEMS.register("coil_turret", () ->
                    new BlockItem(ModBlocks.COIL_TURRET.get(), new Item.Properties()));

    private ModItems() {}
}
