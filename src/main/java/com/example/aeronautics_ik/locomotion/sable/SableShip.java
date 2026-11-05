package com.example.aeronautics_ik.locomotion.sable;

import com.example.aeronautics_ik.locomotion.ShipState;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Reads a Sable ship into the locomotion core's terms.
 *
 * Frames: a ship's blocks live in its plot (ship-local coordinates); {@code logicalPose()} maps them to the world.
 * Sable reports velocities in world space, and takes impulses at plot-local points with local vectors.
 */
public final class SableShip {

    private SableShip() {}

    /** Plot-local ↔ world, through the ship's current pose. */
    public static ShipState.Pose pose(Pose3dc pose) {
        return new ShipState.Pose() {
            @Override public Vector3d toWorld(Vector3dc local) { return pose.transformPosition(new Vector3d(local)); }
            @Override public Vector3d dirToWorld(Vector3dc d) { return pose.orientation().transform(new Vector3d(d)); }
            @Override public Vector3d toLocal(Vector3dc world) { return pose.transformPositionInverse(new Vector3d(world)); }
            @Override public Vector3d dirToLocal(Vector3dc d) { return pose.orientation().transformInverse(new Vector3d(d)); }
        };
    }

    /**
     * The ship's state on the game thread, from the motion Sable measured over the last tick. Sable keeps that spin
     * in the ship's own frame ({@code last⁻¹ · current}), so it's turned into world space here.
     */
    @Nullable
    public static ShipState lastTick(ServerSubLevel ship) {
        Vector3d spin = ship.logicalPose().orientation().transform(new Vector3d(ship.latestAngularVelocity));
        return state(ship, ship.latestLinearVelocity, spin);
    }

    /**
     * The ship's state, or null while Sable has no usable mass for it (just assembled, empty).
     *
     * @param velocity        world-space linear velocity of the centre of mass
     * @param angularVelocity world-space angular velocity
     */
    @Nullable
    public static ShipState state(ServerSubLevel ship, Vector3dc velocity, Vector3dc angularVelocity) {
        MassData mass = ship.getMassTracker();
        if (mass == null || mass.isInvalid() || !(mass.getMass() > 0)) return null;
        Pose3dc pose = ship.logicalPose();
        Vector3d com = pose.transformPosition(new Vector3d(mass.getCenterOfMass()));
        // Sable's tensor is about the centre of mass in plot axes; turned into world axes: R · I · Rᵀ.
        Matrix3d r = new Matrix3d().rotation(pose.orientation());
        Matrix3d inertia = new Matrix3d(r).mul(mass.getInertiaTensor()).mul(new Matrix3d(r).transpose());
        if (!Double.isFinite(inertia.determinant()) || !(inertia.determinant() > 0)) return null;
        Vector3d gravity = DimensionPhysicsData.getGravity(ship.getLevel(), com);
        return new ShipState(pose(pose), com, velocity, angularVelocity, mass.getMass(), inertia, gravity);
    }
}
