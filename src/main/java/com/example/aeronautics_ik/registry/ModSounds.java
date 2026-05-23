package com.example.aeronautics_ik.registry;

import com.example.aeronautics_ik.AeronauticsIK;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {

    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, AeronauticsIK.MOD_ID);

    // ── ElectroLiftCoil ───────────────────────────────────────────────────────

    /** Continuous EM propulsion hum; pitch/volume scale with redstone power. */
    public static final DeferredHolder<SoundEvent, SoundEvent> COIL_HUM =
            register("block.electro_lift_coil.hum");

    /** Short electrical spark/crackle; triggered in sync with arc visuals. */
    public static final DeferredHolder<SoundEvent, SoundEvent> COIL_SPARK =
            register("block.electro_lift_coil.spark");

    /** Dramatic plasma discharge burst; rare, only at high redstone power. */
    public static final DeferredHolder<SoundEvent, SoundEvent> COIL_DISCHARGE =
            register("block.electro_lift_coil.discharge");

    // ── Superconductor ────────────────────────────────────────────────────────

    /** Stable deep hover hum; constant, always-active ambient loop. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SUPER_HUM =
            register("block.superconductor.hum");

    /** Soft superconductive electrical buzz; random one-shot accent. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SUPER_BUZZ =
            register("block.superconductor.buzz");

    // ─────────────────────────────────────────────────────────────────────────

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name, () ->
                SoundEvent.createVariableRangeEvent(
                        ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, name)));
    }

    private ModSounds() {}
}
