package com.example.aeronautics_ik.registry;

import com.example.aeronautics_ik.AeronauticsIK;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, AeronauticsIK.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> LEGS_AND_COILS =
            CREATIVE_TABS.register("legs_and_coils", () ->
                    CreativeModeTab.builder()
                            .title(Component.translatable("itemGroup.aeronautics_ik.legs_and_coils"))
                            .icon(() -> new ItemStack(ModItems.SUPERCONDUCTOR.get()))
                            .displayItems((params, output) -> {
                                output.accept(ModItems.SUPERCONDUCTOR.get());
                                output.accept(ModItems.ELECTRO_LIFT_COIL.get());
                                output.accept(ModItems.HEAVY_ELECTRO_LIFT.get());
                                output.accept(ModItems.BRAIN_CONTROLLER.get());
                                output.accept(ModItems.HUMANOID_BRAIN_CONTROLLER.get());
                                output.accept(ModItems.GAIT_CLOCK.get());
                                output.accept(ModItems.ADVANCED_GYROSCOPE.get());
                                output.accept(ModItems.PROBE_MOVER.get());
                                output.accept(ModItems.VELOCITY_INTERFACE.get());
                                output.accept(ModItems.COIL_WEAPON.get());
                                output.accept(ModItems.PLASMA_TURRET.get());
                                output.accept(ModItems.LASER_TURRET.get());
                                output.accept(ModItems.COIL_TURRET.get());
                            })
                            .build());

    private ModCreativeTabs() {}
}
