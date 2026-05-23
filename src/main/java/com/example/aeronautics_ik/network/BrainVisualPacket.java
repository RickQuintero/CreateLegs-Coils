package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.ProbeVisualizationRenderer;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C — sent each tick to any player holding the Probe Mover that has
 * a brain linked. Carries enough data for the client renderer to draw
 * the full procedural leg visualization overlay.
 */
public record BrainVisualPacket(
        BlockPos brainPos,
        Vec3     probePos,           // world-space probe origin
        Vec3     idealPos,           // raycast hit (ground contact candidate)
        Vec3     plantedPos,         // current fixed foot contact
        Vec3     ikTarget,           // what IK is actually targeting (arc or planted)
        boolean  stepping,
        List<Vec3> bearingWorldPositions,  // world-space pos of each linked bearing
        Vec3     kneeIK              // IK-predicted knee joint position in world space
) implements CustomPacketPayload {

    public static final Type<BrainVisualPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "brain_visual"));

    private static Vec3 readVec3(ByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
    private static void writeVec3(ByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x); buf.writeDouble(v.y); buf.writeDouble(v.z);
    }

    public static final StreamCodec<ByteBuf, BrainVisualPacket> CODEC = new StreamCodec<>() {
        @Override public BrainVisualPacket decode(ByteBuf buf) {
            BlockPos pos     = BlockPos.STREAM_CODEC.decode(buf);
            Vec3 probe       = readVec3(buf);
            Vec3 ideal       = readVec3(buf);
            Vec3 planted     = readVec3(buf);
            Vec3 ikTgt       = readVec3(buf);
            boolean stepping = buf.readBoolean();
            int n            = buf.readInt();
            List<Vec3> bearings = new ArrayList<>(n);
            for (int i = 0; i < n; i++) bearings.add(readVec3(buf));
            Vec3 kneeIK      = readVec3(buf);
            return new BrainVisualPacket(pos, probe, ideal, planted, ikTgt, stepping, bearings, kneeIK);
        }
        @Override public void encode(ByteBuf buf, BrainVisualPacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.brainPos());
            writeVec3(buf, p.probePos());  writeVec3(buf, p.idealPos());
            writeVec3(buf, p.plantedPos()); writeVec3(buf, p.ikTarget());
            buf.writeBoolean(p.stepping());
            buf.writeInt(p.bearingWorldPositions().size());
            for (Vec3 v : p.bearingWorldPositions()) writeVec3(buf, v);
            writeVec3(buf, p.kneeIK());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(BrainVisualPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (Minecraft.getInstance().level != null)
                ProbeVisualizationRenderer.receive(pkt);
        });
    }
}
