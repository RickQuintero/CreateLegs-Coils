package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.ElectroLiftCoilBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ElectroCoilConfigUpdatePacket(
        BlockPos pos,
        float   basePush
) implements CustomPacketPayload {

    public static final Type<ElectroCoilConfigUpdatePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "electro_coil_config_update"));

    public static final StreamCodec<ByteBuf, ElectroCoilConfigUpdatePacket> CODEC = new StreamCodec<>() {
        @Override public ElectroCoilConfigUpdatePacket decode(ByteBuf buf) {
            return new ElectroCoilConfigUpdatePacket(BlockPos.STREAM_CODEC.decode(buf), buf.readFloat());
        }
        @Override public void encode(ByteBuf buf, ElectroCoilConfigUpdatePacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeFloat(p.basePush());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ElectroCoilConfigUpdatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.serverLevel().getBlockEntity(pkt.pos())
                    instanceof ElectroLiftCoilBlockEntity be)) return;
            be.applyConfig(pkt.basePush());
        });
    }
}
