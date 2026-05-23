package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.AdvancedGyroscopeBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record GyroConfigUpdatePacket(BlockPos pos, int gyroMode, float baseStrength)
        implements CustomPacketPayload {

    public static final Type<GyroConfigUpdatePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "gyro_config_update"));

    public static final StreamCodec<ByteBuf, GyroConfigUpdatePacket> CODEC = new StreamCodec<>() {
        @Override public GyroConfigUpdatePacket decode(ByteBuf buf) {
            return new GyroConfigUpdatePacket(
                    BlockPos.STREAM_CODEC.decode(buf), buf.readInt(), buf.readFloat());
        }
        @Override public void encode(ByteBuf buf, GyroConfigUpdatePacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeInt(p.gyroMode()); buf.writeFloat(p.baseStrength());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(GyroConfigUpdatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player().level() instanceof ServerLevel sl)) return;
            if (sl.getBlockEntity(pkt.pos()) instanceof AdvancedGyroscopeBlockEntity be)
                be.setConfig(pkt.gyroMode(), pkt.baseStrength());
        });
    }
}
