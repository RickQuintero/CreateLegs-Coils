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

public record BrainConfigUpdatePacket(
        BlockPos pos,
        double stepRange, double stepHeight,
        double footX, double footY, double footZ,
        int globalSpeed,
        boolean visualize,
        boolean motorFlip,
        boolean redstoneStep
) implements CustomPacketPayload {

    public static final Type<BrainConfigUpdatePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "brain_config_update"));

    public static final StreamCodec<ByteBuf, BrainConfigUpdatePacket> CODEC = new StreamCodec<>() {
        @Override
        public BrainConfigUpdatePacket decode(ByteBuf buf) {
            return new BrainConfigUpdatePacket(
                    BlockPos.STREAM_CODEC.decode(buf),
                    buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readInt(), buf.readBoolean(),
                    buf.readBoolean(), buf.readBoolean());
        }
        @Override
        public void encode(ByteBuf buf, BrainConfigUpdatePacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeDouble(p.stepRange());  buf.writeDouble(p.stepHeight());
            buf.writeDouble(p.footX());      buf.writeDouble(p.footY());
            buf.writeDouble(p.footZ());      buf.writeInt(p.globalSpeed());
            buf.writeBoolean(p.visualize());
            buf.writeBoolean(p.motorFlip()); buf.writeBoolean(p.redstoneStep());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(BrainConfigUpdatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.serverLevel().getBlockEntity(pkt.pos())
                    instanceof BrainControllerBlockEntity be)) return;
            be.applyConfigUpdate(
                    pkt.stepRange(), pkt.stepHeight(),
                    new Vec3(pkt.footX(), pkt.footY(), pkt.footZ()),
                    pkt.globalSpeed());
            be.setVisualize(pkt.visualize());
            be.getLegChains().forEach(c -> c.motorFlip = pkt.motorFlip());
            be.setStepMode(pkt.redstoneStep()
                    ? BrainControllerBlockEntity.StepMode.REDSTONE_STEP
                    : BrainControllerBlockEntity.StepMode.AUTO);
            be.setChanged();
        });
    }
}
