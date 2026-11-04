package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity;
import com.example.aeronautics_ik.network.BrainVisualPacket;
import com.example.aeronautics_ik.network.ElectricArcStatePacket;
import com.example.aeronautics_ik.network.LinkUpdatePacket;
import com.example.aeronautics_ik.network.OpenBrainConfigPacket;
import com.example.aeronautics_ik.network.OpenElectroCoilConfigPacket;
import com.example.aeronautics_ik.network.OpenGaitClockConfigPacket;
import com.example.aeronautics_ik.network.OpenGyroConfigPacket;
import com.example.aeronautics_ik.network.VelocityDataPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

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

    public static void linkUpdate(LinkUpdatePacket packet) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;

        if (!(level.getBlockEntity(packet.brainPos())
                instanceof BrainControllerBlockEntity brainBE)) return;

        // Rebuild the brain's flat link list from the packet.
        brainBE.getLegChains().clear();
        if (!packet.linkedAxes().isEmpty()) {
            BrainControllerBlockEntity.LegChainConfig chain =
                    new BrainControllerBlockEntity.LegChainConfig();
            chain.bearingPositions.addAll(packet.linkedAxes());
            brainBE.getLegChains().add(chain);
        }
    }

    public static void openBrainConfig(OpenBrainConfigPacket pkt) {
        Minecraft.getInstance().setScreen(
                new BrainConfigScreen(
                        pkt.pos(), pkt.stepRange(), pkt.stepHeight(),
                        pkt.footX(), pkt.footY(), pkt.footZ(),
                        pkt.globalSpeed(), pkt.visualize(),
                        pkt.motorFlip(), pkt.redstoneStep()));
    }

    public static void openGaitClockConfig(OpenGaitClockConfigPacket pkt) {
        Minecraft.getInstance().setScreen(
                new GaitClockConfigScreen(
                        pkt.pos(), pkt.phaseCount(),
                        pkt.phaseTicks(), pkt.phaseEnabled()));
    }

    public static void openElectroCoilConfig(OpenElectroCoilConfigPacket pkt) {
        Minecraft.getInstance().setScreen(
                new ElectroLiftCoilConfigScreen(pkt.pos(), pkt.basePush()));
    }

    public static void openGyroConfig(OpenGyroConfigPacket pkt) {
        Minecraft.getInstance().setScreen(
                new AdvancedGyroscopeScreen(pkt.pos(), pkt.gyroMode(), pkt.baseStrength()));
    }

    public static void brainVisual(BrainVisualPacket pkt) {
        if (Minecraft.getInstance().level != null)
            ProbeVisualizationRenderer.receive(pkt);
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
