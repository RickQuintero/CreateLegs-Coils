package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.ElectricArcRenderer;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C — sent every ~3 game ticks from a Superconductor or ElectroLiftCoil
 * that is assembled on a Sable ship.
 *
 * The client uses the physics-world position to render electric arc geometry
 * at the block's actual visible location.  Arc shapes are generated
 * client-side so no arc data is transmitted.
 */
public record ElectricArcStatePacket(
        BlockPos key,           // plot-space BlockPos — unique block identifier
        double posX, double posY, double posZ,  // physics-world centre of the block
        float facingX, float facingY, float facingZ, // world-space facing (coil only)
        int power,              // 0–15; superconductor always uses 15
        boolean isCoil,         // false = superconductor, true = ElectroLiftCoil
        float speed             // rigid body linear speed (m/s); 0 for superconductor
) implements CustomPacketPayload {

    public static final Type<ElectricArcStatePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "electric_arc_state"));

    public static final StreamCodec<ByteBuf, ElectricArcStatePacket> CODEC = new StreamCodec<>() {
        @Override
        public ElectricArcStatePacket decode(ByteBuf buf) {
            return new ElectricArcStatePacket(
                    BlockPos.STREAM_CODEC.decode(buf),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readInt(), buf.readBoolean(), buf.readFloat());
        }

        @Override
        public void encode(ByteBuf buf, ElectricArcStatePacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.key());
            buf.writeDouble(p.posX()); buf.writeDouble(p.posY()); buf.writeDouble(p.posZ());
            buf.writeFloat(p.facingX()); buf.writeFloat(p.facingY()); buf.writeFloat(p.facingZ());
            buf.writeInt(p.power()); buf.writeBoolean(p.isCoil()); buf.writeFloat(p.speed());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ElectricArcStatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (Minecraft.getInstance().level != null)
                ElectricArcRenderer.receive(pkt);
        });
    }
}
