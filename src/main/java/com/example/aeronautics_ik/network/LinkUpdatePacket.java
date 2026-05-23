package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C packet sent whenever the link list of a P_BrainController changes
 * (axis added, axis removed, or assembly toggled).
 *
 * The client uses this to keep its copy of the brain's link list in sync
 * for tooltip/rendering purposes (e.g., showing highlighted linked blocks).
 */
public record LinkUpdatePacket(BlockPos brainPos, List<BlockPos> linkedAxes)
        implements CustomPacketPayload {

    public static final Type<LinkUpdatePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "link_update"));

    // Custom StreamCodec — avoids Java generics ambiguity with ByteBufCodecs.collection().
    // Size prefix is written as a plain 32-bit int (max 2 billion entries — well within reason).
    public static final StreamCodec<ByteBuf, LinkUpdatePacket> CODEC = new StreamCodec<>() {

        @Override
        public LinkUpdatePacket decode(ByteBuf buf) {
            // Decode brain position (Sable uses long-packed BlockPos encoding via MC codec)
            BlockPos brain = BlockPos.STREAM_CODEC.decode(buf);
            int size = buf.readInt();
            List<BlockPos> axes = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                axes.add(BlockPos.STREAM_CODEC.decode(buf));
            }
            return new LinkUpdatePacket(brain, axes);
        }

        @Override
        public void encode(ByteBuf buf, LinkUpdatePacket value) {
            BlockPos.STREAM_CODEC.encode(buf, value.brainPos());
            buf.writeInt(value.linkedAxes().size());
            for (BlockPos p : value.linkedAxes()) {
                BlockPos.STREAM_CODEC.encode(buf, p);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    // ── Client-side handler ───────────────────────────────────────────────────

    public static void handle(LinkUpdatePacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            Level level = Minecraft.getInstance().level;
            if (level == null) return;

            if (!(level.getBlockEntity(packet.brainPos())
                    instanceof BrainControllerBlockEntity brainBE)) return;

            // Rebuild the brain's flat link list from the packet.
            brainBE.getLegChains().clear();
            if (!packet.linkedAxes().isEmpty()) {
                BrainControllerBlockEntity.LegChainConfig chain =
                        new BrainControllerBlockEntity.LegChainConfig();
                chain.bearingPositions.addAll(packet.linkedAxes());
                brainBE.getLegChains().add(chain);
            }
        });
    }
}
