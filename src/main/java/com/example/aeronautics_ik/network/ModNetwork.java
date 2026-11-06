package com.example.aeronautics_ik.network;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers all custom network payloads on the mod event bus.
 *
 * Registers every payload: S2C visuals (legs, arcs, beams, velocity) and the config GUI round trips.
 */
public final class ModNetwork {

    private ModNetwork() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(ModNetwork::onRegisterPayloads);
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        // "1" is the protocol version; bump when packet formats change.
        PayloadRegistrar registrar = event.registrar("8");   // 8: turrets

        // Walking ships: feet and debug picture, every tick
        registrar.playToClient(
                LegSyncPacket.TYPE,
                LegSyncPacket.CODEC,
                LegSyncPacket::handle);

        // Leg controller screens (Brain Controller, Humanoid Brain Controller)
        registrar.playToClient(
                OpenLegConfigPacket.TYPE,
                OpenLegConfigPacket.CODEC,
                OpenLegConfigPacket::handle);

        registrar.playToServer(
                LegConfigUpdatePacket.TYPE,
                LegConfigUpdatePacket.CODEC,
                LegConfigUpdatePacket::handle);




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

        // Coil Weapon — who is firing at whom (bolts are drawn client-side)
        registrar.playToClient(
                CoilBeamPacket.TYPE,
                CoilBeamPacket.CODEC,
                CoilBeamPacket::handle);

        // Turrets — head position and weapon state; settings screen
        registrar.playToClient(
                TurretStatePacket.TYPE,
                TurretStatePacket.CODEC,
                TurretStatePacket::handle);

        registrar.playToClient(
                OpenTurretConfigPacket.TYPE,
                OpenTurretConfigPacket.CODEC,
                OpenTurretConfigPacket::handle);

        registrar.playToServer(
                TurretConfigUpdatePacket.TYPE,
                TurretConfigUpdatePacket.CODEC,
                TurretConfigUpdatePacket::handle);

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
