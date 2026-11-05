package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.ClientPacketHandlers;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C — sent every 2 ticks while a player fires a Coil Weapon (and once with active = false when they stop),
 * to everyone tracking that player. Clients draw bolts from the shooter's muzzle to each target; with no
 * targets they draw short sputtering arcs ahead of the muzzle. Bolt shapes are generated client-side.
 */
public record CoilBeamPacket(int shooterId, boolean active, int[] targetIds) implements CustomPacketPayload {

    public static final Type<CoilBeamPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "coil_beam"));

    public static final StreamCodec<ByteBuf, CoilBeamPacket> CODEC = new StreamCodec<>() {
        @Override
        public CoilBeamPacket decode(ByteBuf buf) {
            int shooter = buf.readInt();
            boolean active = buf.readBoolean();
            int n = Math.min(buf.readUnsignedByte(), 16);
            int[] ids = new int[n];
            for (int i = 0; i < n; i++) ids[i] = buf.readInt();
            return new CoilBeamPacket(shooter, active, ids);
        }

        @Override
        public void encode(ByteBuf buf, CoilBeamPacket p) {
            buf.writeInt(p.shooterId());
            buf.writeBoolean(p.active());
            int n = Math.min(p.targetIds().length, 16);
            buf.writeByte(n);
            for (int i = 0; i < n; i++) buf.writeInt(p.targetIds()[i]);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(CoilBeamPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientPacketHandlers.coilBeam(pkt));
    }
}
