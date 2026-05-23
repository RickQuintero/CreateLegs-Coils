package com.example.aeronautics_ik.network;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers all custom network payloads on the mod event bus.
 *
 * Both payloads are S2C only:
 *   AxisRotationSyncPacket — one per active P_Axis, sent each tick by the brain.
 *   LinkUpdatePacket       — sent whenever the brain's link list changes.
 */
public final class ModNetwork {

    private ModNetwork() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(ModNetwork::onRegisterPayloads);
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        // "1" is the protocol version; bump when packet formats change.
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToClient(
                AxisRotationSyncPacket.TYPE,
                AxisRotationSyncPacket.CODEC,
                AxisRotationSyncPacket::handle);

        registrar.playToClient(
                LinkUpdatePacket.TYPE,
                LinkUpdatePacket.CODEC,
                LinkUpdatePacket::handle);

        // Config GUI packets
        registrar.playToClient(
                OpenBrainConfigPacket.TYPE,
                OpenBrainConfigPacket.CODEC,
                OpenBrainConfigPacket::handle);

        registrar.playToServer(
                BrainConfigUpdatePacket.TYPE,
                BrainConfigUpdatePacket.CODEC,
                BrainConfigUpdatePacket::handle);

        // Probe Mover packets
        registrar.playToServer(
                SetProbeOverridePacket.TYPE,
                SetProbeOverridePacket.CODEC,
                SetProbeOverridePacket::handle);

        registrar.playToClient(
                BrainVisualPacket.TYPE,
                BrainVisualPacket.CODEC,
                BrainVisualPacket::handle);

        // GaitClock config GUI packets
        registrar.playToClient(
                OpenGaitClockConfigPacket.TYPE,
                OpenGaitClockConfigPacket.CODEC,
                OpenGaitClockConfigPacket::handle);

        registrar.playToServer(
                GaitClockConfigUpdatePacket.TYPE,
                GaitClockConfigUpdatePacket.CODEC,
                GaitClockConfigUpdatePacket::handle);

        // ElectroLiftCoil config GUI packets
        registrar.playToClient(
                OpenElectroCoilConfigPacket.TYPE,
                OpenElectroCoilConfigPacket.CODEC,
                OpenElectroCoilConfigPacket::handle);

        registrar.playToServer(
                ElectroCoilConfigUpdatePacket.TYPE,
                ElectroCoilConfigUpdatePacket.CODEC,
                ElectroCoilConfigUpdatePacket::handle);

        // Electric arc visual state — Superconductor + ElectroLiftCoil
        registrar.playToClient(
                ElectricArcStatePacket.TYPE,
                ElectricArcStatePacket.CODEC,
                ElectricArcStatePacket::handle);

        // Velocity Interface — live sub-level velocity display
        registrar.playToClient(
                VelocityDataPacket.TYPE,
                VelocityDataPacket.CODEC,
                VelocityDataPacket::handle);

        // Gyroscope inertial damping config GUI
        registrar.playToClient(
                OpenGyroConfigPacket.TYPE,
                OpenGyroConfigPacket.CODEC,
                OpenGyroConfigPacket::handle);

        registrar.playToServer(
                GyroConfigUpdatePacket.TYPE,
                GyroConfigUpdatePacket.CODEC,
                GyroConfigUpdatePacket::handle);
    }
}
