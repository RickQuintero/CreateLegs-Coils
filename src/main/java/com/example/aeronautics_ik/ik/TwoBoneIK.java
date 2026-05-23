package com.example.aeronautics_ik.ik;

import net.minecraft.world.phys.Vec3;

/**
 * Analytical two-bone IK solver for a planar leg.
 *
 * Given:
 *   root       — 3-D world position of the hip joint
 *   target     — 3-D world position of the desired foot contact
 *   L1         — length of bone 1 (hip → knee)
 *   L2         — length of bone 2 (knee → foot)
 *   mirrorKnee — when false the knee bends downward (standard);
 *                when true  the knee bends upward (C-shape on the opposite side),
 *                i.e. hipAngle = pitchToTarget + hipBend instead of minus.
 *
 * Returns float[]{hipAngle, kneeAngle} in radians:
 *   hipAngle  — pitch of bone 1 from the horizontal (positive = up).
 *   kneeAngle — interior angle at the knee joint (0 = fully extended).
 */
public final class TwoBoneIK {

    private TwoBoneIK() {}

    /** Solve with explicit mirror flag. */
    public static float[] solve(Vec3 root, Vec3 target, float L1, float L2,
                                boolean mirrorKnee) {
        Vec3  delta = target.subtract(root);
        float dist  = (float) delta.length();

        float minDist = Math.abs(L1 - L2) + 0.001f;
        float maxDist = L1 + L2 - 0.001f;
        dist = Math.max(minDist, Math.min(maxDist, dist));

        // Knee angle via law of cosines
        float cosKnee = (L1 * L1 + L2 * L2 - dist * dist) / (2.0f * L1 * L2);
        cosKnee = clamp(cosKnee, -1f, 1f);
        float kneeAngle = (float) (Math.PI - Math.acos(cosKnee));

        float horizontal    = (float) Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float pitchToTarget = (float) Math.atan2(delta.y, horizontal);

        float cosHipBend = (dist * dist + L1 * L1 - L2 * L2) / (2.0f * dist * L1);
        cosHipBend = clamp(cosHipBend, -1f, 1f);
        float hipBend = (float) Math.acos(cosHipBend);

        // Standard: knee bends downward (subtract hipBend).
        // Mirrored:  knee bends upward  (add hipBend) — C-shape on opposite side.
        float hipAngle = mirrorKnee
                ? pitchToTarget + hipBend
                : pitchToTarget - hipBend;

        return new float[]{hipAngle, kneeAngle};
    }

    /** Convenience overload — no mirror (original behaviour). */
    public static float[] solve(Vec3 root, Vec3 target, float L1, float L2) {
        return solve(root, target, L1, L2, false);
    }

    public static float[] solveFabrik(Vec3 root, Vec3 target, float L1, float L2) {
        return solve(root, target, L1, L2, false);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
