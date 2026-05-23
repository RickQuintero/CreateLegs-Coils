package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.BrainConfigScreen;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record OpenBrainConfigPacket(
        BlockPos pos,
        double stepRange, double stepHeight,
        double footX, double footY, double footZ,
        int globalSpeed,
        boolean visualize,
        boolean motorFlip,
        boolean redstoneStep
) implements CustomPacketPayload {

    public static final Type<OpenBrainConfigPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "open_brain_config"));

    public static final StreamCodec<ByteBuf, OpenBrainConfigPacket> CODEC = new StreamCodec<>() {
        @Override
        public OpenBrainConfigPacket decode(ByteBuf buf) {
            return new OpenBrainConfigPacket(
                    BlockPos.STREAM_CODEC.decode(buf),
                    buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readInt(), buf.readBoolean(),
                    buf.readBoolean(), buf.readBoolean());
        }
        @Override
        public void encode(ByteBuf buf, OpenBrainConfigPacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeDouble(p.stepRange());  buf.writeDouble(p.stepHeight());
            buf.writeDouble(p.footX());      buf.writeDouble(p.footY());
            buf.writeDouble(p.footZ());      buf.writeInt(p.globalSpeed());
            buf.writeBoolean(p.visualize());
            buf.writeBoolean(p.motorFlip()); buf.writeBoolean(p.redstoneStep());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(OpenBrainConfigPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() ->
                Minecraft.getInstance().setScreen(
                        new BrainConfigScreen(
                                pkt.pos(), pkt.stepRange(), pkt.stepHeight(),
                                pkt.footX(), pkt.footY(), pkt.footZ(),
                                pkt.globalSpeed(), pkt.visualize(),
                                pkt.motorFlip(), pkt.redstoneStep())));
    }
}
