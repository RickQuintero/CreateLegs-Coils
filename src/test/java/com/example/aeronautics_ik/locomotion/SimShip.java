package com.example.aeronautics_ik.locomotion;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;
import java.util.function.DoubleBinaryOperator;

/**
 * A minimal rigid body standing in for a Sable ship in tests: gravity, forces at points, torque, a box inertia, and
 * (optionally) its hull resting on the ground. Ship-local coordinates are relative to the centre of mass.
 */
final class SimShip implements ShipState.Pose {

    static final Vector3d GRAVITY = new Vector3d(0, -11, 0);   // Sable's default

    final double mass;
    final Vector3d inertia;                 // principal moments, local axes
    final Vector3d half;                    // half extents of the body box, local
    final Vector3d pos = new Vector3d();    // centre of mass, world
    final Quaterniond rot = new Quaterniond();
    final Vector3d vel = new Vector3d();
    final Vector3d angVel = new Vector3d(); // world
    /** Motion of the pose that the body's velocity doesn't show, as Sable has under a hold against gravity. */
    final Vector3d unseenDrift = new Vector3d();
    /** Ground under the hull, for contact (null = only the legs ever touch anything). */
    DoubleBinaryOperator ground;

    SimShip(double mass, double sizeX, double sizeY, double sizeZ) {
        this.mass = mass;
        this.half = new Vector3d(sizeX / 2, sizeY / 2, sizeZ / 2);
        this.inertia = new Vector3d(mass / 12 * (sizeY * sizeY + sizeZ * sizeZ),
                                    mass / 12 * (sizeX * sizeX + sizeZ * sizeZ),
                                    mass / 12 * (sizeX * sizeX + sizeY * sizeY));
    }

    @Override public Vector3d toWorld(Vector3dc local) { return rot.transform(new Vector3d(local)).add(pos); }
    @Override public Vector3d dirToWorld(Vector3dc d) { return rot.transform(new Vector3d(d)); }
    @Override public Vector3d toLocal(Vector3dc world) { return rot.transformInverse(new Vector3d(world).sub(pos)); }
    @Override public Vector3d dirToLocal(Vector3dc d) { return rot.transformInverse(new Vector3d(d)); }

    ShipState state() {
        return state(false);
    }

    /**
     * @param spinInBodyFrame report the spin in the ship's own axes instead of the world's (what a physics engine
     *                        that keeps body-frame spin hands back), to test frame mistakes
     */
    ShipState state(boolean spinInBodyFrame) {
        org.joml.Matrix3d r = new org.joml.Matrix3d().rotation(rot);
        org.joml.Matrix3d world = new org.joml.Matrix3d(r).mul(new org.joml.Matrix3d().scaling(inertia)).mul(new org.joml.Matrix3d(r).transpose());
        Vector3d spin = spinInBodyFrame ? rot.transformInverse(new Vector3d(angVel)) : angVel;
        return new ShipState(this, pos, vel, spin, mass, world, GRAVITY);
    }

    /** The state the game tick sees: velocity measured from the pose, so it includes {@link #unseenDrift}. */
    ShipState tickState() {
        ShipState s = state();
        return new ShipState(this, s.com, new Vector3d(vel).add(unseenDrift), s.angularVelocity, mass, s.inertia, GRAVITY);
    }

    void step(SupportController.Output out, double dt) {
        Vector3d force = new Vector3d(GRAVITY).mul(mass).add(out.hold());
        Vector3d torque = new Vector3d(out.torque());
        for (SupportController.Push p : out.pushes()) {
            force.add(p.force());
            torque.add(new Vector3d(p.point()).sub(pos).cross(p.force()));
        }
        if (ground != null) contact(force, torque);
        vel.fma(dt / mass, force);
        // Euler's equations in body axes, gyroscopic term included (a real physics engine has it):
        // I·dω/dt = τ − ω × (I·ω)
        Vector3d wb = rot.transformInverse(new Vector3d(angVel));
        Vector3d lb = new Vector3d(wb).mul(inertia);
        Vector3d tl = rot.transformInverse(torque).sub(new Vector3d(wb).cross(lb)).div(inertia);
        angVel.fma(dt, rot.transform(tl));
        pos.fma(dt, vel).fma(dt, unseenDrift);
        // JOML's integrate applies the spin in world axes (q' = dq·q), which is what angVel is in.
        rot.integrate(dt, angVel.x, angVel.y, angVel.z).normalize();
    }

    /**
     * The hull's corners against the ground: a stiff spring-damper with friction, like a physics engine's contact,
     * so a ship its legs can't hold comes to rest on its hull instead of falling forever.
     */
    private void contact(Vector3d force, Vector3d torque) {
        double w = 2 * Math.PI * 3, k = mass * w * w / 4, c = 2 * 0.8 * w * mass / 4;
        for (int i = 0; i < 8; i++) {
            Vector3d corner = toWorld(new Vector3d((i & 1) == 0 ? -half.x : half.x, (i & 2) == 0 ? -half.y : half.y,
                    (i & 4) == 0 ? -half.z : half.z));
            double depth = ground.applyAsDouble(corner.x, corner.z) - corner.y;
            if (depth <= 0) continue;
            Vector3d v = new Vector3d(angVel).cross(new Vector3d(corner).sub(pos)).add(vel);
            double normal = Math.max(0, k * depth - c * v.y);
            Vector3d friction = new Vector3d(v.x, 0, v.z).mul(-c);
            if (friction.length() > 0.8 * normal) friction.normalize(0.8 * normal);
            Vector3d f = new Vector3d(friction.x, normal, friction.z);
            force.add(f);
            torque.add(new Vector3d(corner).sub(pos).cross(f));
        }
    }

    /** Degrees between the ship's up and world up. */
    double tiltDegrees() {
        Vector3d up = rot.transform(new Vector3d(0, 1, 0));
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up.y))));
    }

    /** Terrain from a height function: vertical rays only, which is all the planner casts. */
    static Terrain heightmap(DoubleBinaryOperator heightAt) {
        return (from, to) -> {
            double h = heightAt.applyAsDouble(from.x(), from.z());
            if (from.y() < h) return null;                   // starts inside the ground
            return to.y() <= h ? new Vector3d(from.x(), h, from.z()) : null;
        };
    }

    /** Hips at the corners/sides of a rectangle, each pointing straight out from the centre. */
    static java.util.Map<Object, LegSpec> ringOfLegs(List<double[]> hipXZ, double hipY, double legLength) {
        java.util.Map<Object, LegSpec> legs = new java.util.LinkedHashMap<>();
        int i = 0;
        for (double[] h : hipXZ) {
            Vector3d hip = new Vector3d(h[0], hipY, h[1]);
            legs.put("leg" + i++, new LegSpec(hip, new Vector3d(h[0], 0, h[1]), legLength));
        }
        return legs;
    }
}
