package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.network.ElectricArcStatePacket;
import com.example.aeronautics_ik.network.OpenElectroCoilConfigPacket;
import com.example.aeronautics_ik.network.OpenGyroConfigPacket;
import com.example.aeronautics_ik.network.VelocityDataPacket;
import net.minecraft.client.Minecraft;

/**
 * Client-side bodies of the S2C packet handlers.
 *
 * The packet classes are loaded on the dedicated server too (ModNetwork registers
 * them there), so they must never mention client-only types such as Minecraft,
 * Screen or ClientLevel: the bytecode verifier loads those while checking the
 * packet class and the server crashes. Packets call into this class instead; it
 * is only loaded when one of these methods actually runs, which is client-only.
 */
public final class ClientPacketHandlers {

    private ClientPacketHandlers() {}

    public static void coilBeam(com.example.aeronautics_ik.network.CoilBeamPacket pkt) {
        CoilBeamEffects.receive(pkt);
    }

    public static void openElectroCoilConfig(OpenElectroCoilConfigPacket pkt) {
        Minecraft.getInstance().setScreen(
                new ElectroLiftCoilConfigScreen(pkt.pos(), pkt.basePush()));
    }

    public static void openLegConfig(com.example.aeronautics_ik.network.OpenLegConfigPacket pkt) {
        Minecraft.getInstance().setScreen(pkt.humanoid()
                ? new HumanoidBrainControllerScreen(pkt.pos(), pkt.config(), pkt.currentLength())
                : new BrainControllerScreen(pkt.pos(), pkt.config(), pkt.currentLength()));
    }

    public static void openGyroConfig(OpenGyroConfigPacket pkt) {
        Minecraft.getInstance().setScreen(
                new AdvancedGyroscopeScreen(pkt.pos(), pkt.gyroMode(), pkt.baseStrength()));
    }

    public static void openTurretConfig(com.example.aeronautics_ik.network.OpenTurretConfigPacket pkt) {
        if (Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getBlockEntity(pkt.pos()) instanceof com.example.aeronautics_ik.blockentity.TurretBlockEntity be) {
            Minecraft.getInstance().setScreen(new TurretConfigScreen(pkt, be.type()));
        }
    }

    public static void turretState(com.example.aeronautics_ik.network.TurretStatePacket pkt) {
        if (Minecraft.getInstance().level != null) TurretEffects.receive(pkt);
    }

    public static void plasmaBoltTick(com.example.aeronautics_ik.entity.PlasmaBoltEntity bolt) {
        TurretAudio.boltTick(bolt);
    }

    public static void plasmaBoltImpact(com.example.aeronautics_ik.entity.PlasmaBoltEntity bolt) {
        TurretAudio.boltImpact(bolt);
    }

    public static void electricArcState(ElectricArcStatePacket pkt) {
        if (Minecraft.getInstance().level != null)
            ElectricArcRenderer.receive(pkt);
    }

    public static void velocityData(VelocityDataPacket pkt) {
        if (Minecraft.getInstance().level != null)
            VelocityInterfaceRenderer.receive(pkt);
    }
}
