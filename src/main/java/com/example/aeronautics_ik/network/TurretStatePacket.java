package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.ClientPacketHandlers;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C — where a turret's head is pointing and what it's doing. Sent only while something changes, at most every 2
 * ticks, and every 4 while firing as a sign of life. {@code pos} is the block's position (ship plot on a ship).
 *
 * @param beam      length of a laser's beam in blocks
 * @param arcTargets entities a coil turret is arcing to
 */
public record TurretStatePacket(BlockPos pos, float yaw, float pitch, boolean firing, float beam, int[] arcTargets)
        implements CustomPacketPayload {

    public static final Type<TurretStatePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "turret_state"));

    public static final StreamCodec<ByteBuf, TurretStatePacket> CODEC = new StreamCodec<>() {
        @Override
        public TurretStatePacket decode(ByteBuf buf) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            float yaw = buf.readFloat(), pitch = buf.readFloat();
            boolean firing = buf.readBoolean();
            float beam = buf.readFloat();
            int[] ids = new int[Math.min(buf.readUnsignedByte(), 16)];
            for (int i = 0; i < ids.length; i++) ids[i] = buf.readInt();
            return new TurretStatePacket(pos, yaw, pitch, firing, beam, ids);
        }

        @Override
        public void encode(ByteBuf buf, TurretStatePacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeFloat(p.yaw());
            buf.writeFloat(p.pitch());
            buf.writeBoolean(p.firing());
            buf.writeFloat(p.beam());
            int n = Math.min(p.arcTargets().length, 16);
            buf.writeByte(n);
            for (int i = 0; i < n; i++) buf.writeInt(p.arcTargets()[i]);
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TurretStatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandlers.turretState(pkt));
    }
}
