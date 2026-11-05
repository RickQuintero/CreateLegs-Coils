package com.example.aeronautics_ik.network;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.ClientLegs;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C, every tick, to the players tracking a walking ship: where each leg's foot is (world space), so clients can
 * draw the legs, plus what the debug overlay shows (home spots, footholds, needs, centre of mass, weight shift, and
 * how hard balancing is: strain, see SupportController.Output).
 * Legs are identified by their Brain Controller's position (unique: ships live in their own plots).
 */
public record LegSyncPacket(List<LegData> legs, Vector3d com, @Nullable Vector3d balancePoint, float pace, boolean driven,
                            float strain)
        implements CustomPacketPayload {

    /** One leg. Foot, home and foothold are world positions; foot and foothold may be null (no footing). */
    public record LegData(BlockPos anchor, float length, @Nullable Vector3d foot, boolean stepping, boolean supporting,
                          float need, @Nullable Vector3d home, @Nullable Vector3d foothold) {}

    private static final int MAX_LEGS = 64;

    public static final Type<LegSyncPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "leg_sync"));

    public static final StreamCodec<ByteBuf, LegSyncPacket> CODEC = new StreamCodec<>() {
        @Override
        public LegSyncPacket decode(ByteBuf buf) {
            int n = Math.min(buf.readUnsignedByte(), MAX_LEGS);
            List<LegData> legs = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                BlockPos anchor = BlockPos.of(buf.readLong());
                float length = buf.readFloat();
                int flags = buf.readUnsignedByte();
                Vector3d foot = (flags & 1) != 0 ? readVec(buf) : null;
                Vector3d home = (flags & 2) != 0 ? readVec(buf) : null;
                Vector3d foothold = (flags & 4) != 0 ? readVec(buf) : null;
                float need = buf.readFloat();
                legs.add(new LegData(anchor, length, foot, (flags & 8) != 0, (flags & 16) != 0, need, home, foothold));
            }
            Vector3d com = readVec(buf);
            Vector3d balance = buf.readBoolean() ? readVec(buf) : null;
            float pace = buf.readFloat();
            boolean driven = buf.readBoolean();
            float strain = buf.readFloat();
            return new LegSyncPacket(legs, com, balance, pace, driven, strain);
        }

        @Override
        public void encode(ByteBuf buf, LegSyncPacket p) {
            int n = Math.min(p.legs().size(), MAX_LEGS);
            buf.writeByte(n);
            for (int i = 0; i < n; i++) {
                LegData leg = p.legs().get(i);
                buf.writeLong(leg.anchor().asLong());
                buf.writeFloat(leg.length());
                int flags = (leg.foot() != null ? 1 : 0) | (leg.home() != null ? 2 : 0) | (leg.foothold() != null ? 4 : 0)
                        | (leg.stepping() ? 8 : 0) | (leg.supporting() ? 16 : 0);
                buf.writeByte(flags);
                if (leg.foot() != null) writeVec(buf, leg.foot());
                if (leg.home() != null) writeVec(buf, leg.home());
                if (leg.foothold() != null) writeVec(buf, leg.foothold());
                buf.writeFloat(leg.need());
            }
            writeVec(buf, p.com());
            buf.writeBoolean(p.balancePoint() != null);
            if (p.balancePoint() != null) writeVec(buf, p.balancePoint());
            buf.writeFloat(p.pace());
            buf.writeBoolean(p.driven());
            buf.writeFloat(p.strain());
        }
    };

    private static Vector3d readVec(ByteBuf buf) {
        return new Vector3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    private static void writeVec(ByteBuf buf, Vector3d v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(LegSyncPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientLegs.receive(pkt));
    }
}
