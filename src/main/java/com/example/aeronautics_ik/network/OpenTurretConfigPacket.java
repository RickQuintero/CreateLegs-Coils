package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.ClientPacketHandlers;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** S2C — opens a turret's settings screen. */
public record OpenTurretConfigPacket(BlockPos pos, int categories, float restYaw, float restPitch, boolean explosive)
        implements CustomPacketPayload {

    public static final Type<OpenTurretConfigPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "open_turret_config"));

    public static final StreamCodec<ByteBuf, OpenTurretConfigPacket> CODEC = new StreamCodec<>() {
        @Override public OpenTurretConfigPacket decode(ByteBuf buf) {
            return new OpenTurretConfigPacket(BlockPos.STREAM_CODEC.decode(buf), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readBoolean());
        }
        @Override public void encode(ByteBuf buf, OpenTurretConfigPacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeByte(p.categories());
            buf.writeFloat(p.restYaw());
            buf.writeFloat(p.restPitch());
            buf.writeBoolean(p.explosive());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(OpenTurretConfigPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandlers.openTurretConfig(pkt));
    }
}
