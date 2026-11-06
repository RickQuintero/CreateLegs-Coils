package com.example.aeronautics_ik.locomotion;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Collection;

/**
 * Which way is "up" for a climbing ship: the average facing of the surfaces under its feet, turned toward slowly.
 * Feet on a floor and a wall put it in between, which is how a ship rounds a corner: ground, wall, ceiling are one
 * smooth path, not separate modes.
 */
final class ClimbFrame {

    private ClimbFrame() {}

    /** All legs grip and there are enough of them to lift one at a time. */
    static boolean able(Collection<Leg> legs) {
        if (legs.size() < LocomotionTuning.CLIMB_MIN_LEGS) return false;
        for (Leg leg : legs) if (!leg.spec.grip()) return false;
        return true;
    }

    /** Average facing of the surfaces the feet are on or stepping to; null if no foot is on anything. */
    @Nullable
    static Vector3d wanted(Collection<Leg> legs) {
        Vector3d sum = new Vector3d();
        int feet = 0;
        for (Leg leg : legs) {
            Vector3d n = leg.stepping ? leg.stepToNormal : leg.planted == null ? null : leg.plantedNormal;
            if (n == null) continue;
            sum.add(n);
            feet++;
        }
        if (feet == 0) return null;
        // Opposite surfaces cancel out (a ship braced in a shaft): no direction to prefer.
        return sum.length() < 0.1 * feet ? new Vector3d() : sum.normalize();
    }

    /**
     * One tick's turn of the frame toward {@code wanted}, at most {@link LocomotionTuning#CLIMB_TURN_DEG}, and none
     * while the body hasn't caught up: a frame running away from the body would tip it past what the legs can right.
     *
     * @return the new up, or null when the ship is simply walking on level ground again
     */
    @Nullable
    static Vector3d step(Vector3dc current, Vector3dc wanted, Vector3dc shipUp, Vector3dc worldUp, double dt) {
        double end = Math.toRadians(LocomotionTuning.CLIMB_END_DEG);
        if (wanted.lengthSquared() == 0) return new Vector3d(current);
        if (current.angle(worldUp) < end && wanted.angle(worldUp) < end) return null;
        double angle = current.angle(wanted);
        if (shipUp.angle(wanted) - angle > Math.toRadians(LocomotionTuning.CLIMB_LEAD_DEG)) return new Vector3d(current);
        double max = Math.toRadians(LocomotionTuning.CLIMB_TURN_DEG) * dt;
        if (angle <= max) return new Vector3d(wanted);
        Vector3d axis = new Vector3d(current).cross(wanted);
        if (axis.lengthSquared() < 1e-12) axis.set(Math.abs(current.x()) < 0.9 ? 1 : 0, 0, Math.abs(current.x()) < 0.9 ? 0 : 1).cross(current);
        axis.normalize();
        return new Vector3d(current).rotateAxis(max, axis.x, axis.y, axis.z);
    }
}
