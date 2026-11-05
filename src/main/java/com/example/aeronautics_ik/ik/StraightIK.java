package com.example.aeronautics_ik.ik;

import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;

/**
 * Straight-limb IK: a limb that stays as straight as it can and bends at the middle, like a human leg at the knee or
 * an arm at the elbow. Reusable for any limb: legs (bend forward, fall back up), arms later (bend backward, fall back
 * down).
 *
 * <p>The limb is {@code joints + 1} equal segments from the root (hip, shoulder) to the target (foot, hand). The
 * upper half of the segments stays in one straight line (the thigh), the lower half in another (the shin), and with
 * an odd segment count the middle one is the kneecap between them. The two halves lean the same angle {@code α} to
 * either side of the root→target line, toward {@code bend}, so the limb:
 * <ul>
 *   <li>lies along the root→target line, straight down when the foot is under the hip;</li>
 *   <li>is fully straight when the target is at full reach;</li>
 *   <li>bends only as much as it must to shorten, at the knee, in the plane of the bend direction.</li>
 * </ul>
 * Because the halves are symmetric, their sideways parts cancel and the reach along the line is
 * {@code s·(k·cos α + z)} ({@code s} the segment length, {@code k} leaning segments, {@code z} the kneecap, 0 or 1).
 * So {@code α} has a closed form: no iteration, no solver state, and joints that move smoothly with the target (no
 * flipping), which keeps the limb steady on uneven ground.
 *
 * <p>Unlike {@code LegKinematics.chain} (the Brain Controller's insect legs, which curl evenly along their whole
 * length), the bend here is concentrated where a human limb bends.
 */
public final class StraightIK {

    public static final int MAX_JOINTS = 16;

    private StraightIK() {}

    /**
     * @param root     where the limb starts (hip, shoulder)
     * @param target   where its end should go (foot, hand)
     * @param joints   bends along the limb, 1..{@value #MAX_JOINTS} (1 = a single knee)
     * @param length   total limb length
     * @param bend     which way the knee goes (forward for legs, backward for arms)
     * @param fallback bend direction to use when {@code bend} lies along the limb (a leg kicking straight forward:
     *                 up for legs)
     * @return {@code joints + 2} points: root, each joint, end. The end is the target when it's within reach,
     *         else as far toward it as the limb reaches.
     */
    public static List<Vector3d> solve(Vector3dc root, Vector3dc target, int joints, double length, Vector3dc bend, Vector3dc fallback) {
        int n = Math.max(1, Math.min(MAX_JOINTS, joints)) + 1;   // segments
        double s = length / n;
        int z = n % 2;                                           // the kneecap segment, with an odd count
        int k = n - z;                                           // leaning segments, half each way

        Vector3d axis = new Vector3d(target).sub(root);
        double d = axis.length();
        if (d < 1e-9) axis.set(fallback).negate();               // target on the root: hang away from the fallback
        if (axis.lengthSquared() < 1e-12) axis.set(0, -1, 0);
        axis.normalize();

        // Reach from 5% of the length to (a hair under) full. With a kneecap the halves may fold past square
        // (cos α < 0) so the limb still shortens below one segment; without one cos α stays ≥ 0 by itself.
        double dMin = 0.05 * length;
        double dMax = length * (1 - 1e-9);
        d = Math.max(dMin, Math.min(dMax, d));
        double cos = (d / s - z) / k;
        double alpha = Math.acos(Math.max(-1, Math.min(1, cos)));

        Vector3d side = perpendicular(bend, axis);
        if (side == null) side = perpendicular(fallback, axis);
        if (side == null) side = perpendicular(Math.abs(axis.y) < 0.9 ? new Vector3d(0, 1, 0) : new Vector3d(1, 0, 0), axis);

        List<Vector3d> out = new ArrayList<>(n + 1);
        Vector3d p = new Vector3d(root);
        out.add(new Vector3d(p));
        for (int i = 0; i < n; i++) {
            double w = lean(i, n);
            Vector3d dir = new Vector3d(axis).mul(Math.cos(alpha * w)).fma(Math.sin(alpha * w), side);
            p.fma(s, dir);
            out.add(new Vector3d(p));
        }
        return out;
    }

    /** +1 for the upper half (leans toward the bend), −1 for the lower half, 0 for the kneecap. */
    static double lean(int i, int n) {
        int half = n / 2;
        if (i < half) return 1;
        if (n % 2 == 1 && i == half) return 0;
        return -1;
    }

    /** The part of {@code v} perpendicular to {@code axis}, normalized; null if {@code v} lies along it. */
    private static Vector3d perpendicular(Vector3dc v, Vector3dc axis) {
        Vector3d p = new Vector3d(v).fma(-v.dot(axis), axis);
        return p.lengthSquared() < 1e-8 ? null : p.normalize();
    }
}
