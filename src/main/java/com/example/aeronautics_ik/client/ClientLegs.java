package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.network.LegSyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the client knows about walking ships' legs, from {@link LegSyncPacket}: each leg's foot (with the previous
 * one, to interpolate between ticks) and the debug picture. Keyed by Brain Controller position. Entries older than
 * a couple of seconds are ignored, so legs of ships that left view fall back to their resting pose.
 */
public final class ClientLegs {

    private ClientLegs() {}

    private static final long STALE_TICKS = 40;

    public record LegView(float length, @Nullable Vector3d previousFoot, @Nullable Vector3d foot, boolean stepping,
                          boolean supporting, float need, @Nullable Vector3d home, @Nullable Vector3d foothold, long time) {

        /** The foot between the last two updates, or null if the leg has no footing. */
        @Nullable
        public Vector3d foot(float partialTick) {
            if (foot == null) return null;
            if (previousFoot == null) return new Vector3d(foot);
            return new Vector3d(previousFoot).lerp(foot, partialTick);
        }
    }

    /** One ship's shared debug picture, stored under its lowest Brain Controller (which draws it). */
    public record ShipView(List<BlockPos> anchors, Vector3d com, @Nullable Vector3d balancePoint, float pace,
                           boolean driven, float strain, long time) {}

    private static final Map<BlockPos, LegView> LEGS = new HashMap<>();
    private static final Map<BlockPos, ShipView> SHIPS = new HashMap<>();

    public static void receive(LegSyncPacket packet) {
        long now = now();
        BlockPos lowest = null;
        List<BlockPos> anchors = new java.util.ArrayList<>();
        for (LegSyncPacket.LegData d : packet.legs()) {
            LegView old = LEGS.get(d.anchor());
            Vector3d previous = old != null && now - old.time() <= 2 ? old.foot() : null;
            LEGS.put(d.anchor(), new LegView(d.length(), previous, d.foot(), d.stepping(), d.supporting(), d.need(),
                    d.home(), d.foothold(), now));
            anchors.add(d.anchor());
            if (lowest == null || d.anchor().compareTo(lowest) < 0) lowest = d.anchor();
        }
        if (lowest != null) {
            SHIPS.put(lowest, new ShipView(anchors, packet.com(), packet.balancePoint(), packet.pace(), packet.driven(), packet.strain(), now));
        }
        if (LEGS.size() > 4096) prune(now);
    }

    @Nullable
    public static LegView leg(BlockPos anchor) {
        LegView v = LEGS.get(anchor);
        return v != null && now() - v.time() <= STALE_TICKS ? v : null;
    }

    /** The ship debug picture this anchor draws, if it's the ship's lowest anchor. */
    @Nullable
    public static ShipView ship(BlockPos anchor) {
        ShipView v = SHIPS.get(anchor);
        return v != null && now() - v.time() <= STALE_TICKS ? v : null;
    }

    private static void prune(long now) {
        LEGS.values().removeIf(v -> now - v.time() > STALE_TICKS);
        SHIPS.values().removeIf(v -> now - v.time() > STALE_TICKS);
    }

    private static long now() {
        return Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
    }
}
