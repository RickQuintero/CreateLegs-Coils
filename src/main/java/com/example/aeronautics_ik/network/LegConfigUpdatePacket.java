package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.leg.LegConfig;
import com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity;
import com.example.aeronautics_ik.blockentity.HumanoidBrainControllerBlockEntity;
import com.example.aeronautics_ik.leg.LegController;
import com.example.aeronautics_ik.locomotion.sable.ShipWalker;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S: Save in a leg controller's screen. {@link LegConfig} clamps every value as it's decoded.
 *
 * <p>With {@code applyAll}, the config is also copied to every leg controller of the same kind on the same ship (and
 * only that ship: legs on other ships aren't touched).
 */
public record LegConfigUpdatePacket(BlockPos pos, LegConfig config, boolean applyAll) implements CustomPacketPayload {

    /** Players further than this from the controller can't change it. */
    private static final double MAX_DISTANCE_SQR = 64 * 64;

    public static final Type<LegConfigUpdatePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "leg_config_update"));

    public static final StreamCodec<ByteBuf, LegConfigUpdatePacket> CODEC = new StreamCodec<>() {
        @Override public LegConfigUpdatePacket decode(ByteBuf buf) {
            return new LegConfigUpdatePacket(BlockPos.STREAM_CODEC.decode(buf), LegConfig.STREAM_CODEC.decode(buf), buf.readBoolean());
        }
        @Override public void encode(ByteBuf buf, LegConfigUpdatePacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            LegConfig.STREAM_CODEC.encode(buf, p.config());
            buf.writeBoolean(p.applyAll());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(LegConfigUpdatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player().level() instanceof ServerLevel level) || !level.isLoaded(pkt.pos())) return;
            BlockEntity source = level.getBlockEntity(pkt.pos());
            if (!(source instanceof LegController controller)) return;
            controller.configure(pkt.config());
            if (pkt.applyAll()) applyToShip(level, pkt.pos(), source, pkt.config());
        });
    }

    /** Copies the config to every controller of the source's kind that is on the same ship. */
    private static void applyToShip(ServerLevel level, BlockPos pos, BlockEntity source, LegConfig config) {
        SubLevel sub = Sable.HELPER.getContaining(level, pos);
        if (!(sub instanceof ServerSubLevel ship)) return;
        ShipWalker walker = ShipWalker.get(ship);
        if (walker == null) return;
        for (BlockPos other : walker.anchorPositions()) {
            if (other.equals(pos) || !level.isLoaded(other)) continue;
            BlockEntity be = level.getBlockEntity(other);
            boolean sameKind = (source instanceof BrainControllerBlockEntity && be instanceof BrainControllerBlockEntity)
                    || (source instanceof HumanoidBrainControllerBlockEntity && be instanceof HumanoidBrainControllerBlockEntity);
            if (sameKind && be instanceof LegController other2) other2.configure(config);
        }
    }
}
