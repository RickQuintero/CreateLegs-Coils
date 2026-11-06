package com.example.aeronautics_ik.locomotion;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * One leg while the ship runs: where its foot is planted, and the step it's taking. World space throughout.
 * Created and removed by {@link Locomotion} as Brain Controllers appear and disappear.
 */
public final class Leg {

    public final Object key;          // whatever identifies the anchor (the Brain Controller's position)
    public LegSpec spec;

    @Nullable public Vector3d planted;     // foot on the ground; null while it has no footing
    @Nullable public Vector3d plantedNormal;   // the way the surface under it faces
    public boolean stepping;
    public final Vector3d stepFrom = new Vector3d();
    public final Vector3d stepTo = new Vector3d();
    public final Vector3d stepFromNormal = new Vector3d(0, 1, 0);
    public final Vector3d stepToNormal = new Vector3d(0, 1, 0);
    public double stepT;                   // 0 → 1 over the step
    public double stepSeconds;
    /**
     * How far the body has swayed to make room for this leg's step. Its foothold is planned as if the body hadn't
     * moved, so the sway can't cancel the very step it makes room for. Zero when not waiting or stepping.
     */
    public final Vector3d sway = new Vector3d();

    // Last planning results, kept for debugging and syncing.
    @Nullable public Vector3d home;        // ideal rest spot (before terrain)
    @Nullable public Vector3d foothold;    // where it would put its foot now
    @Nullable public Vector3d footholdNormal;
    public double need;                    // drift ÷ trigger; ≥ 1 means it wants to step

    public Leg(Object key, LegSpec spec) {
        this.key = key;
        this.spec = spec;
    }

    /** A detached copy of the contact state (planted foot, step), for another thread to read safely. */
    public Leg copy() {
        Leg c = new Leg(key, spec);
        c.planted = planted == null ? null : new Vector3d(planted);
        c.plantedNormal = plantedNormal == null ? null : new Vector3d(plantedNormal);
        c.stepping = stepping;
        c.stepFrom.set(stepFrom);
        c.stepTo.set(stepTo);
        c.stepFromNormal.set(stepFromNormal);
        c.stepToNormal.set(stepToNormal);
        c.stepT = stepT;
        c.stepSeconds = stepSeconds;
        c.sway.set(sway);
        c.home = home == null ? null : new Vector3d(home);
        c.foothold = foothold == null ? null : new Vector3d(foothold);
        c.footholdNormal = footholdNormal == null ? null : new Vector3d(footholdNormal);
        c.need = need;
        return c;
    }

    /** Where the foot is right now: planted, or along its step arc. Null when it has no footing. */
    @Nullable
    public Vector3d foot(Vector3dc up) {
        if (stepping) return arc(stepFrom, stepTo, stepT, spec.stepHeight(), up);
        return planted == null ? null : new Vector3d(planted);
    }

    /** The way the foot's sole faces right now: its surface's normal, turning from one to the next along a step. */
    @Nullable
    public Vector3d footNormal() {
        if (!stepping) return plantedNormal == null ? null : new Vector3d(plantedNormal);
        double t = stepT * stepT * (3 - 2 * stepT);
        Vector3d n = new Vector3d(stepFromNormal).lerp(stepToNormal, t);
        return n.lengthSquared() < 1e-6 ? new Vector3d(stepToNormal) : n.normalize();
    }

    /**
     * The foot along a step at progress {@code t} (0..1): eased from {@code from} to {@code to}, lifted by up to
     * {@code height} mid-step. Shared with the client, which advances {@code t} smoothly between updates.
     */
    public static Vector3d arc(Vector3dc from, Vector3dc to, double t, double height, Vector3dc up) {
        t = Math.max(0, Math.min(1, t));
        double ease = t * t * (3 - 2 * t);
        return new Vector3d(from).lerp(to, ease).fma(Math.sin(Math.PI * t) * height, up);
    }

    /** True when this leg is carrying weight: planted, not stepping, and within reach of its hip. */
    public boolean supporting(Vector3dc hipWorld) {
        return !stepping && planted != null && planted.distance(hipWorld) <= spec.maxReach();
    }
}
