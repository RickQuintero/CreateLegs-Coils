package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.AdvancedGyroscopeScreen;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record OpenGyroConfigPacket(BlockPos pos, int gyroMode, float baseStrength)
        implements CustomPacketPayload {

    public static final Type<OpenGyroConfigPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "open_gyro_config"));

    public static final StreamCodec<ByteBuf, OpenGyroConfigPacket> CODEC = new StreamCodec<>() {
        @Override public OpenGyroConfigPacket decode(ByteBuf buf) {
            return new OpenGyroConfigPacket(
                    BlockPos.STREAM_CODEC.decode(buf), buf.readInt(), buf.readFloat());
        }
        @Override public void encode(ByteBuf buf, OpenGyroConfigPacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeInt(p.gyroMode()); buf.writeFloat(p.baseStrength());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(OpenGyroConfigPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() ->
                Minecraft.getInstance().setScreen(
                        new AdvancedGyroscopeScreen(pkt.pos(), pkt.gyroMode(), pkt.baseStrength())));
    }
}
