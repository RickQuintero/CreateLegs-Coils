package com.example.aeronautics_ik.locomotion.sable;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.locomotion.Drive;
import com.example.aeronautics_ik.locomotion.Leg;
import com.example.aeronautics_ik.locomotion.LegSpec;
import com.example.aeronautics_ik.locomotion.Locomotion;
import com.example.aeronautics_ik.locomotion.ShipState;
import com.example.aeronautics_ik.locomotion.SupportController;
import com.example.aeronautics_ik.network.LegSyncPacket;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * One walking ship. The ship is the controller: every Brain Controller on it is just a leg anchor that reports in
 * each tick ({@link #anchor}); the walker runs the shared {@link Locomotion} once per tick for all of them, and one
 * anchor (the leader) applies the resulting forces in Sable's physics step. Adding or breaking a Brain Controller
 * adds or drops its leg on the next tick. A Locomotion Core, if present, steers ({@link #drive}).
 */
public final class ShipWalker {

    private static final Map<ServerSubLevel, ShipWalker> WALKERS = Collections.synchronizedMap(new WeakHashMap<>());

    /** The ship's walker, created when its first anchor reports in. */
    public static ShipWalker of(ServerSubLevel ship) {
        return WALKERS.computeIfAbsent(ship, s -> new ShipWalker());
    }

    @Nullable
    public static ShipWalker get(ServerSubLevel ship) {
        return WALKERS.get(ship);
    }

    /** A snapshot of every walking ship, for development diagnostics (the dev benchmark's logging). */
    public static Map<ServerSubLevel, ShipWalker> all() {
        synchronized (WALKERS) {
            return new HashMap<>(WALKERS);
        }
    }

    private record Anchor(LegSpec spec, long seen) {}

    private final Locomotion locomotion = new Locomotion();
    private final Map<BlockPos, Anchor> anchors = new HashMap<>();   // game thread only
    private volatile BlockPos leader;
    private long lastTick = Long.MIN_VALUE;
    private Drive drive = Drive.NONE;
    private long driveSeen = Long.MIN_VALUE;
    private long sitSeen = Long.MIN_VALUE / 2;   // "never": far in the past, but gameTime - sitSeen must not overflow
    private volatile boolean physicsFailed;

    /** A Brain Controller reporting its leg for this tick. */
    public void anchor(BlockPos pos, LegSpec spec, long gameTime) {
        anchors.put(pos.immutable(), new Anchor(spec, gameTime));
    }

    /** A Locomotion Core's command for this tick; without one for a tick the ship just stands. */
    public void drive(Drive drive, long gameTime) {
        this.drive = drive;
        this.driveSeen = gameTime;
    }

    /** A Locomotion Core asking the ship to sit this tick; without one for a tick it stands back up. */
    public void sit(long gameTime) {
        this.sitSeen = gameTime;
    }

    public boolean isLeader(BlockPos pos) {
        return pos.equals(leader);
    }

    /** The Brain Controllers that reported in on this ship's latest tick (game thread). */
    public java.util.Set<BlockPos> anchorPositions() {
        return java.util.Set.copyOf(anchors.keySet());
    }

    public Locomotion locomotion() {
        return locomotion;
    }

    /** Plans this tick: called by every anchor, runs once (for whichever ticks first). Game thread. */
    public void tick(ServerSubLevel ship, long gameTime) {
        if (gameTime == lastTick) return;
        lastTick = gameTime;

        anchors.values().removeIf(a -> a.seen() < gameTime - 1);   // broken or detached Brain Controllers
        Map<Object, LegSpec> specs = new LinkedHashMap<>();
        BlockPos first = null;
        for (Map.Entry<BlockPos, Anchor> e : anchors.entrySet()) {
            specs.put(e.getKey(), e.getValue().spec());
            if (first == null || e.getKey().compareTo(first) < 0) first = e.getKey();
        }
        locomotion.setLegs(specs);
        leader = first;
        // Sitting: down to just above the ground, measured from the ship's lowest point (its world bounds).
        double hullBottom = ship.boundingBox() == null ? Double.NaN : ship.boundingBox().minY();
        locomotion.setSitting(gameTime - sitSeen <= 1, hullBottom);
        locomotion.setDrive(gameTime - driveSeen <= 1 ? drive : Drive.NONE);

        ShipState state = SableShip.lastTick(ship);
        if (state == null || specs.isEmpty()) return;
        locomotion.tick(state, new WorldTerrain(ship.getLevel()), 0.05);
        sync(ship, state);
    }

    /** Applies the legs' forces for one physics step. Physics thread, leader anchor only. */
    public void physics(ServerSubLevel ship, RigidBodyHandle handle, double timeStep) {
        if (!handle.isValid()) return;
        ShipState state = SableShip.state(ship, handle.getLinearVelocity(new Vector3d()), handle.getAngularVelocity(new Vector3d()));
        if (state == null) return;
        SupportController.Output out = locomotion.forces(state, timeStep);
        if (out.supporting() == 0) return;
        Pose3dc pose = ship.logicalPose();
        try {
            for (SupportController.Push push : out.pushes()) {
                Vector3d point = pose.transformPositionInverse(new Vector3d(push.point()));
                Vector3d impulse = pose.orientation().transformInverse(new Vector3d(push.force())).mul(timeStep);
                handle.applyImpulseAtPoint(point, impulse);
            }
            if (out.hold().lengthSquared() > 0) {
                handle.applyImpulseAtPoint(pose.transformPositionInverse(new Vector3d(state.com)),
                        pose.orientation().transformInverse(new Vector3d(out.hold())).mul(timeStep));
            }
            if (out.torque().lengthSquared() > 0) {
                handle.applyAngularImpulse(pose.orientation().transformInverse(new Vector3d(out.torque())).mul(timeStep));
            }
        } catch (RuntimeException e) {
            if (!physicsFailed) AeronauticsIK.LOGGER.warn("Walking ship: applying leg forces failed", e);
            physicsFailed = true;
        }
    }

    /** Sends every leg's foot (and the debug picture) to the players who can see the ship. */
    private void sync(ServerSubLevel ship, ShipState state) {
        List<LegSyncPacket.LegData> data = new ArrayList<>();
        Vector3d up = locomotion.framed(state).up();
        double weight = locomotion.weight();
        var loads = locomotion.loads();
        var required = locomotion.requiredPower();
        for (Leg leg : locomotion.legs()) {
            Vector3d foot = leg.foot(up);
            Vector3d hip = state.pose.toWorld(leg.spec.hipLocal());
            LegSyncPacket.Step step = leg.stepping && leg.stepSeconds > 0
                    ? new LegSyncPacket.Step(new Vector3d(leg.stepFrom), new Vector3d(leg.stepTo), (float) leg.stepT,
                            (float) (1 / leg.stepSeconds), (float) leg.spec.stepHeight())
                    : null;
            data.add(new LegSyncPacket.LegData((BlockPos) leg.key, (float) leg.spec.length(), foot,
                    leg.stepping, leg.supporting(hip), (float) leg.need, leg.home, leg.foothold, step,
                    weight > 0 ? (float) (loads.getOrDefault(leg.key, 0.0) / weight) : 0f,
                    (float) (double) required.getOrDefault(leg.key, 0.0), leg.spec.grip() ? leg.footNormal() : null));
        }
        LegSyncPacket packet = new LegSyncPacket(data, new Vector3d(state.com), locomotion.balancePoint(),
                (float) locomotion.pace(), locomotion.drive().active(), (float) locomotion.strain(), up, (float) state.mass);
        for (UUID id : ship.getTrackingPlayers()) {
            ServerPlayer player = ship.getLevel().getServer().getPlayerList().getPlayer(id);
            if (player != null) PacketDistributor.sendToPlayer(player, packet);
        }
    }
}
