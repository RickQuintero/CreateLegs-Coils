package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.locomotion.Leg;
import com.example.aeronautics_ik.network.LegSyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the client knows about walking ships' legs, from {@link LegSyncPacket}: each leg's foot and step, and the
 * debug picture. Keyed by Brain Controller position. Entries older than a couple of seconds are ignored, so legs of
 * ships that left view fall back to their resting pose.
 *
 * <p>Smooth feet: a planted foot doesn't move (it's a fixed point in the world). A stepping foot is moved along its
 * step arc ({@link Leg#arc}) by the client's own continuous clock, from where the last update put it. Updates arrive
 * whenever the network delivers them, not on the client's ticks; blending the last two updates by the tick fraction
 * (as before) replayed or skipped part of the step whenever a tick got no update or two, which looked like
 * stop-motion. Advancing the step by time instead is continuous, and each update only corrects it slightly.
 */
public final class ClientLegs {

    private ClientLegs() {}

    private static final long STALE_TICKS = 40;
    private static final double SECONDS_PER_TICK = 0.05;

    /** How fast a correction from an update fades out (seconds): about two ticks. */
    private static final double CORRECTION_SECONDS = 0.1;
    /** Corrections bigger than this (a new foothold far away, a ship that jumped) snap instead of sliding. */
    private static final double MAX_CORRECTION = 2.0;

    /**
     * @param received   the client clock ({@link #clock}) when this update arrived
     * @param up         the ship's up, for the step arc's lift and the way the knees bend
     * @param normal     the way a gripping foot's sole faces, or null for feet that lie along {@code up}
     * @param lastNormal the sole's facing as drawn when this update arrived, turned from over one tick
     * @param correction where the foot was drawn just before this update minus where this update puts it; faded out
     *                   over {@link #CORRECTION_SECONDS}, so a step re-aimed mid-air or a late update slides instead of
     *                   jumping
     */
    public record LegView(float length, @Nullable Vector3d foot, boolean stepping, boolean supporting, float need,
                          @Nullable Vector3d home, @Nullable Vector3d foothold, @Nullable LegSyncPacket.Step step,
                          Vector3d up, double received, Vector3d correction, long time,
                          float loadShare, float requiredPower, float shipMass,
                          @Nullable Vector3d normal, @Nullable Vector3d lastNormal) {

        /** The foot now (this frame), or null if the leg has no footing. */
        @Nullable
        public Vector3d foot(float partialTick) {
            Vector3d at = target(partialTick);
            if (at == null || correction.lengthSquared() == 0) return at;
            double seconds = Math.max(0, clock(partialTick) - received) * SECONDS_PER_TICK;
            return at.fma(Math.exp(-seconds / CORRECTION_SECONDS), correction);
        }

        /** The way the sole faces now (this frame); null for feet that lie along {@link #up}. */
        @Nullable
        public Vector3d normal(float partialTick) {
            if (normal == null || lastNormal == null) return normal;
            double t = Math.max(0, Math.min(1, clock(partialTick) - received));
            Vector3d n = new Vector3d(lastNormal).lerp(normal, t);
            return n.lengthSquared() < 1e-6 ? new Vector3d(normal) : n.normalize();
        }

        /** Where this update says the foot is now, before smoothing the correction. */
        @Nullable
        Vector3d target(float partialTick) {
            if (stepping && step != null) {
                double seconds = Math.max(0, clock(partialTick) - received) * SECONDS_PER_TICK;
                return Leg.arc(step.from(), step.to(), step.t() + seconds * step.rate(), step.height(), up);
            }
            return foot == null ? null : new Vector3d(foot);
        }
    }

    /** One ship's shared debug picture, stored under its lowest Brain Controller (which draws it). */
    public record ShipView(List<BlockPos> anchors, Vector3d com, @Nullable Vector3d balancePoint, float pace,
                           boolean driven, float strain, long time) {}

    private static final Map<BlockPos, LegView> LEGS = new HashMap<>();
    private static final Map<BlockPos, ShipView> SHIPS = new HashMap<>();

    public static void receive(LegSyncPacket packet) {
        long now = now();
        float pt = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        double received = clock(pt);
        BlockPos lowest = null;
        List<BlockPos> anchors = new java.util.ArrayList<>();
        for (LegSyncPacket.LegData d : packet.legs()) {
            LegView old = LEGS.get(d.anchor());
            LegView next = new LegView(d.length(), d.foot(), d.stepping(), d.supporting(), d.need(),
                    d.home(), d.foothold(), d.step(), packet.up(), received, new Vector3d(), now,
                    d.loadShare(), d.requiredPower(), packet.mass(), d.normal(), old == null ? null : old.normal(pt));
            // Carry on from where the foot is drawn now: the difference to the new update fades out.
            Vector3d shown = old != null && now - old.time() <= 2 ? old.foot(pt) : null;
            Vector3d target = next.target(pt);
            if (shown != null && target != null) {
                Vector3d correction = shown.sub(target);
                if (correction.length() <= MAX_CORRECTION) next.correction().set(correction);
            }
            LEGS.put(d.anchor(), next);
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

    /** Every leg the client knows, for development diagnostics (the benchmark's smoothness sampling). */
    public static Map<BlockPos, LegView> snapshot() {
        return new HashMap<>(LEGS);
    }

    private static void prune(long now) {
        LEGS.values().removeIf(v -> now - v.time() > STALE_TICKS);
        SHIPS.values().removeIf(v -> now - v.time() > STALE_TICKS);
    }

    /** The client's continuous clock, in ticks: game time plus this frame's fraction of a tick. */
    private static double clock(float partialTick) {
        return now() + partialTick;
    }

    private static long now() {
        return Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
    }
}
