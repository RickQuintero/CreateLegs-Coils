package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C packet sent every server tick for each active P_Axis joint.
 *
 * Carries the ORIGINAL world-space BlockPos of the P_Axis (used as a
 * logical identifier even after the block has been assembled into a
 * Sable sub-level plot) and the current computed joint angle in radians.
 *
 * Client handler updates {@link PAxisBlockEntity#currentAngle} so that
 * renderers and tooltip code can display accurate rotation data without
 * needing to query the physics engine directly.
 */
public record AxisRotationSyncPacket(BlockPos pos, float angle)
        implements CustomPacketPayload {

    public static final Type<AxisRotationSyncPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "axis_rotation_sync"));

    public static final StreamCodec<ByteBuf, AxisRotationSyncPacket> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC,         AxisRotationSyncPacket::pos,
                    ByteBufCodecs.FLOAT,           AxisRotationSyncPacket::angle,
                    AxisRotationSyncPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    // ── Client-side handler ───────────────────────────────────────────────────

    public static void handle(AxisRotationSyncPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            // Store in the client-side cache keyed by bearing block position.
            ClientRotationCache.put(packet.pos(), packet.angle());
        });
    }
}
