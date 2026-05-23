package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S — probe mover tool tells the server to move the brain's foot probe
 * to a specific world-space position (or to disable the override).
 */
public record SetProbeOverridePacket(
        BlockPos brainPos,
        double x, double y, double z,
        boolean active
) implements CustomPacketPayload {

    public static final Type<SetProbeOverridePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "set_probe_override"));

    public static final StreamCodec<ByteBuf, SetProbeOverridePacket> CODEC = new StreamCodec<>() {
        @Override public SetProbeOverridePacket decode(ByteBuf buf) {
            return new SetProbeOverridePacket(
                    BlockPos.STREAM_CODEC.decode(buf),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readBoolean());
        }
        @Override public void encode(ByteBuf buf, SetProbeOverridePacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.brainPos());
            buf.writeDouble(p.x()); buf.writeDouble(p.y()); buf.writeDouble(p.z());
            buf.writeBoolean(p.active());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(SetProbeOverridePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.serverLevel().getBlockEntity(pkt.brainPos())
                    instanceof BrainControllerBlockEntity be)) return;
            be.setProbeOverride(pkt.active()
                    ? new Vec3(pkt.x(), pkt.y(), pkt.z()) : null);
        });
    }
}
