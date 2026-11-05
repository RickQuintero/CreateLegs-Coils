package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.ClientPacketHandlers;
import com.example.aeronautics_ik.leg.LegConfig;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C: open a leg controller's screen (Brain Controller or Humanoid Brain Controller).
 *
 * @param humanoid      which screen: the humanoid one, or the insect one
 * @param config        the controller's settings now
 * @param currentLength the length in use now (the measured one under Auto)
 */
public record OpenLegConfigPacket(BlockPos pos, boolean humanoid, LegConfig config, float currentLength)
        implements CustomPacketPayload {

    public static final Type<OpenLegConfigPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "open_leg_config"));

    public static final StreamCodec<ByteBuf, OpenLegConfigPacket> CODEC = new StreamCodec<>() {
        @Override public OpenLegConfigPacket decode(ByteBuf buf) {
            return new OpenLegConfigPacket(BlockPos.STREAM_CODEC.decode(buf), buf.readBoolean(),
                    LegConfig.STREAM_CODEC.decode(buf), buf.readFloat());
        }
        @Override public void encode(ByteBuf buf, OpenLegConfigPacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeBoolean(p.humanoid());
            LegConfig.STREAM_CODEC.encode(buf, p.config());
            buf.writeFloat(p.currentLength());
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(OpenLegConfigPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandlers.openLegConfig(pkt));
    }
}
