package com.example.aeronautics_ik.locomotion;

import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * A snapshot of the ship for one tick or physics step: where it is, how it moves, and how heavy it is.
 * World space is Minecraft's (Y up). The Sable integration fills it from the sub-level; tests fill it from a
 * simulated body.
 */
public final class ShipState {

    /** Ship-local ↔ world transforms. */
    public interface Pose {
        Vector3d toWorld(Vector3dc local);
        Vector3d dirToWorld(Vector3dc localDir);
        Vector3d toLocal(Vector3dc world);
        Vector3d dirToLocal(Vector3dc worldDir);
    }

    public final Pose pose;
    public final Vector3d com;               // centre of mass, world
    public final Vector3d velocity;          // linear velocity of the centre of mass, world, blocks/s
    public final Vector3d angularVelocity;   // world, rad/s
    public final double mass;
    /**
     * Inertia tensor about the centre of mass, world axes. Levelling turns the angular acceleration it wants into a
     * torque through this, so a long ship's easy roll and hard pitch each get the torque they need, no more.
     */
    public final Matrix3d inertia;
    public final Vector3d gravity;           // world, blocks/s² (Sable's default is (0, -11, 0))
    public final boolean climbing;           // gravity here is a surface's pull, held by gripping feet

    public ShipState(Pose pose, Vector3dc com, Vector3dc velocity, Vector3dc angularVelocity,
                     double mass, Matrix3dc inertia, Vector3dc gravity) {
        this(pose, com, velocity, angularVelocity, mass, inertia, gravity, false);
    }

    private ShipState(Pose pose, Vector3dc com, Vector3dc velocity, Vector3dc angularVelocity,
                      double mass, Matrix3dc inertia, Vector3dc gravity, boolean climbing) {
        this.pose = pose;
        this.com = new Vector3d(com);
        this.velocity = new Vector3d(velocity);
        this.angularVelocity = new Vector3d(angularVelocity);
        this.mass = mass;
        this.inertia = new Matrix3d(inertia);
        this.gravity = new Vector3d(gravity);
        this.climbing = climbing;
    }

    /** The same ship climbing: pulled toward the surface it walks on instead of down. */
    public ShipState climbing(Vector3dc g) {
        return new ShipState(pose, com, velocity, angularVelocity, mass, inertia, g, true);
    }

    /** World "up": against gravity. */
    public Vector3d up() {
        return gravity.lengthSquared() < 1e-9 ? new Vector3d(0, 1, 0) : new Vector3d(gravity).negate().normalize();
    }

    public double g() {
        return gravity.length();
    }

    /** Velocity of a world point fixed to the ship: v + ω × (p − com). */
    public Vector3d velocityAt(Vector3dc point) {
        Vector3d r = new Vector3d(point).sub(com);
        return new Vector3d(angularVelocity).cross(r).add(velocity);
    }

    /** The ship's own up axis in world space. */
    public Vector3d shipUp() {
        return pose.dirToWorld(new Vector3d(0, 1, 0)).normalize();
    }

    /** Removes the vertical (along {@code up}) part of a vector. */
    public static Vector3d horizontal(Vector3dc v, Vector3dc up) {
        return new Vector3d(v).fma(-v.dot(up), up);
    }
}
