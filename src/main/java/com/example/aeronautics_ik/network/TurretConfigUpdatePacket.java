package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.TurretBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** C2S — a turret's settings, from its screen. */
public record TurretConfigUpdatePacket(BlockPos pos, int categories, float restYaw, float restPitch, boolean explosive)
        implements CustomPacketPayload {

    public static final Type<TurretConfigUpdatePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "turret_config_update"));

    public static final StreamCodec<ByteBuf, TurretConfigUpdatePacket> CODEC = new StreamCodec<>() {
        @Override public TurretConfigUpdatePacket decode(ByteBuf buf) {
            return new TurretConfigUpdatePacket(BlockPos.STREAM_CODEC.decode(buf), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readBoolean());
        }
        @Override public void encode(ByteBuf buf, TurretConfigUpdatePacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeByte(p.categories());
            buf.writeFloat(p.restYaw());
            buf.writeFloat(p.restPitch());
            buf.writeBoolean(p.explosive());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TurretConfigUpdatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.serverLevel().getBlockEntity(pkt.pos()) instanceof TurretBlockEntity be)) return;
            be.applyConfig(pkt.categories(), pkt.restYaw(), pkt.restPitch(), pkt.explosive());
        });
    }
}
