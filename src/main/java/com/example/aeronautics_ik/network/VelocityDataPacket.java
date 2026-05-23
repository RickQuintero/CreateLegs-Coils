package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.VelocityInterfaceRenderer;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C — sent every 3 game ticks from an assembled VelocityInterfaceBlockEntity.
 *
 * posX/Y/Z    — physics-world block centre (follows sub-level position).
 * vx/vy/vz    — sub-level linear velocity in km/h.
 * facingX/Y/Z — world-space screen-face normal (blockstate FACING rotated by ship orientation).
 */
public record VelocityDataPacket(
        BlockPos key,
        float posX, float posY, float posZ,
        float vx, float vy, float vz,
        float facingX, float facingY, float facingZ
) implements CustomPacketPayload {

    public static final Type<VelocityDataPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "velocity_data"));

    public static final StreamCodec<ByteBuf, VelocityDataPacket> CODEC = new StreamCodec<>() {
        @Override
        public VelocityDataPacket decode(ByteBuf buf) {
            BlockPos key = BlockPos.STREAM_CODEC.decode(buf);
            float posX = buf.readFloat(), posY = buf.readFloat(), posZ = buf.readFloat();
            float vx   = buf.readFloat(), vy   = buf.readFloat(), vz   = buf.readFloat();
            float fx   = buf.readFloat(), fy   = buf.readFloat(), fz   = buf.readFloat();
            return new VelocityDataPacket(key, posX, posY, posZ, vx, vy, vz, fx, fy, fz);
        }
        @Override
        public void encode(ByteBuf buf, VelocityDataPacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.key());
            buf.writeFloat(p.posX()); buf.writeFloat(p.posY()); buf.writeFloat(p.posZ());
            buf.writeFloat(p.vx());  buf.writeFloat(p.vy());  buf.writeFloat(p.vz());
            buf.writeFloat(p.facingX()); buf.writeFloat(p.facingY()); buf.writeFloat(p.facingZ());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(VelocityDataPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (Minecraft.getInstance().level != null)
                VelocityInterfaceRenderer.receive(pkt);
        });
    }
}
