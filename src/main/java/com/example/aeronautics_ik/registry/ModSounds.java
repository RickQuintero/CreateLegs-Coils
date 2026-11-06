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

    // ── Laser Turret (see client/TurretAudio) ─────────────────────────────────

    /** Surge as the beam comes on; the loop comes in under it. */
    public static final DeferredHolder<SoundEvent, SoundEvent> LASER_START = register("block.laser_turret.start");
    /** The beam itself, seamless, for as long as it runs. */
    public static final DeferredHolder<SoundEvent, SoundEvent> LASER_LOOP = register("block.laser_turret.loop");
    /** Power-down when firing stops. */
    public static final DeferredHolder<SoundEvent, SoundEvent> LASER_STOP = register("block.laser_turret.stop");
    /** The moment the beam lands on something. */
    public static final DeferredHolder<SoundEvent, SoundEvent> LASER_IMPACT = register("block.laser_turret.impact");
    /** Burning at the point the beam lands, seamless. */
    public static final DeferredHolder<SoundEvent, SoundEvent> LASER_BURN = register("block.laser_turret.burn");

    // ── Plasma Turret ─────────────────────────────────────────────────────────

    /** One bolt leaving the barrel. */
    public static final DeferredHolder<SoundEvent, SoundEvent> PLASMA_FIRE = register("block.plasma_turret.fire");
    /** The reactor under the shots while the cannon runs, seamless. */
    public static final DeferredHolder<SoundEvent, SoundEvent> PLASMA_LOOP = register("block.plasma_turret.loop");
    /** Rises as the cannon opens up. */
    public static final DeferredHolder<SoundEvent, SoundEvent> PLASMA_CHARGE = register("block.plasma_turret.charge");
    /** A bolt landing. */
    public static final DeferredHolder<SoundEvent, SoundEvent> PLASMA_IMPACT = register("block.plasma_turret.impact");
    /** A bolt passing the listener. */
    public static final DeferredHolder<SoundEvent, SoundEvent> PLASMA_FLYBY = register("block.plasma_turret.flyby");

    // ─────────────────────────────────────────────────────────────────────────

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name, () ->
                SoundEvent.createVariableRangeEvent(
                        ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, name)));
    }

    private ModSounds() {}
}
