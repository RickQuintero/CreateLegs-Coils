package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.GaitClockConfigScreen;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record OpenGaitClockConfigPacket(
        BlockPos pos,
        int      phaseCount,
        int[]    phaseTicks,   // always length 6
        boolean[] phaseEnabled // always length 6
) implements CustomPacketPayload {

    public static final Type<OpenGaitClockConfigPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "open_gait_clock_config"));

    public static final StreamCodec<ByteBuf, OpenGaitClockConfigPacket> CODEC = new StreamCodec<>() {
        @Override
        public OpenGaitClockConfigPacket decode(ByteBuf buf) {
            BlockPos  pos     = BlockPos.STREAM_CODEC.decode(buf);
            int       count   = buf.readInt();
            int[]     ticks   = new int[6];
            boolean[] enabled = new boolean[6];
            for (int i = 0; i < 6; i++) ticks[i]   = buf.readInt();
            for (int i = 0; i < 6; i++) enabled[i] = buf.readBoolean();
            return new OpenGaitClockConfigPacket(pos, count, ticks, enabled);
        }

        @Override
        public void encode(ByteBuf buf, OpenGaitClockConfigPacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeInt(p.phaseCount());
            for (int t : p.phaseTicks())   buf.writeInt(t);
            for (boolean e : p.phaseEnabled()) buf.writeBoolean(e);
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(OpenGaitClockConfigPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() ->
                Minecraft.getInstance().setScreen(
                        new GaitClockConfigScreen(
                                pkt.pos(), pkt.phaseCount(),
                                pkt.phaseTicks(), pkt.phaseEnabled())));
    }
}
