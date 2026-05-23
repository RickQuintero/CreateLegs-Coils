package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.ElectroLiftCoilConfigScreen;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record OpenElectroCoilConfigPacket(
        BlockPos pos,
        float   basePush
) implements CustomPacketPayload {

    public static final Type<OpenElectroCoilConfigPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "open_electro_coil_config"));

    public static final StreamCodec<ByteBuf, OpenElectroCoilConfigPacket> CODEC = new StreamCodec<>() {
        @Override public OpenElectroCoilConfigPacket decode(ByteBuf buf) {
            return new OpenElectroCoilConfigPacket(BlockPos.STREAM_CODEC.decode(buf), buf.readFloat());
        }
        @Override public void encode(ByteBuf buf, OpenElectroCoilConfigPacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeFloat(p.basePush());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(OpenElectroCoilConfigPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() ->
                Minecraft.getInstance().setScreen(
                        new ElectroLiftCoilConfigScreen(pkt.pos(), pkt.basePush())));
    }
}
