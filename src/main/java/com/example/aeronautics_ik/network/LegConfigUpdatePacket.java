package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.leg.LegConfig;
import com.example.aeronautics_ik.leg.LegController;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** C2S: Save in a leg controller's screen. {@link LegConfig} clamps every value as it's decoded. */
public record LegConfigUpdatePacket(BlockPos pos, LegConfig config) implements CustomPacketPayload {

    /** Players further than this from the controller can't change it. */
    private static final double MAX_DISTANCE_SQR = 64 * 64;

    public static final Type<LegConfigUpdatePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "leg_config_update"));

    public static final StreamCodec<ByteBuf, LegConfigUpdatePacket> CODEC = new StreamCodec<>() {
        @Override public LegConfigUpdatePacket decode(ByteBuf buf) {
            return new LegConfigUpdatePacket(BlockPos.STREAM_CODEC.decode(buf), LegConfig.STREAM_CODEC.decode(buf));
        }
        @Override public void encode(ByteBuf buf, LegConfigUpdatePacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            LegConfig.STREAM_CODEC.encode(buf, p.config());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(LegConfigUpdatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player().level() instanceof ServerLevel level) || !level.isLoaded(pkt.pos())) return;
            if (level.getBlockEntity(pkt.pos()) instanceof LegController controller) controller.configure(pkt.config());
        });
    }
}
