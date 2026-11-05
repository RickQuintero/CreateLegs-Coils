package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;

/**
 * Two-bone leg pose. The knee lies in the plane through hip and foot that contains the pole direction, on the
 * pole's side, so it can't flip between frames as long as the pole changes smoothly. No joint axes, no bearings:
 * the bend comes from geometry alone.
 */
public final class LegKinematics {

    private LegKinematics() {}

    /**
     * @param pole preferred bend direction (world); see {@link FootPlanner#pole}. Only its part perpendicular to
     *             the hip→foot line matters.
     * @return the knee position; the foot is pulled in to the reachable range if needed
     */
    public static Vector3d knee(Vector3dc hip, Vector3dc foot, double upper, double lower, Vector3dc pole) {
        Vector3d toFoot = new Vector3d(foot).sub(hip);
        double d = toFoot.length();
        double min = Math.abs(upper - lower) + 1e-3, max = upper + lower - 1e-3;
        double dc = Math.max(min, Math.min(max, d));
        Vector3d dir = d > 1e-9 ? toFoot.div(d) : new Vector3d(0, -1, 0);

        // Distance along hip→foot to the knee's foot point, and the knee's height off that line (law of cosines).
        double a = (upper * upper - lower * lower + dc * dc) / (2 * dc);
        double h = Math.sqrt(Math.max(0, upper * upper - a * a));

        Vector3d bend = new Vector3d(pole).fma(-pole.dot(dir), dir);
        if (bend.lengthSquared() < 1e-9) {
            // Pole parallel to the leg: bend toward any perpendicular, deterministically.
            bend = Math.abs(dir.y) < 0.9 ? new Vector3d(0, 1, 0).fma(-dir.y, dir) : new Vector3d(1, 0, 0).fma(-dir.x, dir);
        }
        bend.normalize();
        return new Vector3d(hip).fma(a, dir).fma(h, bend);
    }

    /** Most knees a leg can have. */
    public static final int MAX_KNEES = 16;

    /**
     * A leg of {@code knees + 1} equal segments reaching from hip to foot: every joint, hip first, foot last.
     *
     * <p>One knee is the two-bone solve above. With more, the chain bends the way a many-jointed limb does when
     * every joint takes an equal share of the bend: its joints lie on one arc, curving toward the pole. That pose
     * is found exactly (one number, the bend per joint, solved from the hip-foot distance), so unlike an iterative
     * solver (FABRIK, CCD) it can't converge to a different pose from one frame to the next or flip: it is a smooth
     * function of the foot, straightening fully at full reach.
     */
    public static List<Vector3d> chain(Vector3dc hip, Vector3dc foot, int knees, double length, Vector3dc pole) {
        int n = Math.max(1, Math.min(MAX_KNEES, knees)) + 1;
        List<Vector3d> joints = new ArrayList<>(n + 1);
        double s = length / n;
        if (n == 2) {
            Vector3d knee = knee(hip, foot, s, s, pole);
            joints.add(new Vector3d(hip));
            joints.add(knee);
            joints.add(new Vector3d(knee).add(new Vector3d(foot).sub(knee).normalize(s)));
            return joints;
        }
        Vector3d toFoot = new Vector3d(foot).sub(hip);
        double d = toFoot.length();
        Vector3d dir = d > 1e-9 ? new Vector3d(toFoot).div(d) : new Vector3d(0, -1, 0);
        Vector3d bend = new Vector3d(pole).fma(-pole.dot(dir), dir);
        if (bend.lengthSquared() < 1e-9) {
            bend = Math.abs(dir.y) < 0.9 ? new Vector3d(0, 1, 0).fma(-dir.y, dir) : new Vector3d(1, 0, 0).fma(-dir.x, dir);
        }
        bend.normalize();

        // Chord of n equal segments on an arc, each turning 2θ from the last: s·sin(nθ)/sin(θ). It falls from n·s
        // (straight, θ = 0) to 0 (closed loop, θ = π/n); find the θ that spans the hip-foot distance.
        double reach = n * s;
        double target = Math.max(0.05 * reach, Math.min(reach * (1 - 1e-6), d));
        double lo = 0, hi = Math.PI / n;
        for (int i = 0; i < 50; i++) {
            double mid = (lo + hi) / 2;
            double chord = s * Math.sin(n * mid) / Math.sin(mid);
            if (chord > target) lo = mid; else hi = mid;
        }
        double theta = (lo + hi) / 2;

        // Walk the arc: segment k heads (n-1-2k)·θ off the chord, toward the pole first, symmetric about the middle.
        Vector3d p = new Vector3d(hip);
        joints.add(new Vector3d(p));
        for (int k = 0; k < n; k++) {
            double phi = (n - 1 - 2 * k) * theta;
            p.fma(s * Math.cos(phi), dir).fma(s * Math.sin(phi), bend);
            joints.add(new Vector3d(p));
        }
        return joints;
    }
}
