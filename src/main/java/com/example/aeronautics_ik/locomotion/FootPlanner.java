package com.example.aeronautics_ik.locomotion;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Where each foot should go.
 *
 * Home spot: from the hip, out along the leg's facing (the ship's frame, so it turns and tilts with the ship),
 * moved ahead by where the hip is heading, plus half a stride while moving so the planted foot sweeps under the hip.
 * Foothold: a ray cast down along gravity through the home spot; if that ground is too far for the leg to reach
 * comfortably (a drop, a ledge, the downhill side of a slope) the search is repeated closer to the hip, ending almost
 * under it.
 */
public final class FootPlanner {

    private FootPlanner() {}

    public static Vector3d hip(LegSpec spec, ShipState ship) {
        return ship.pose.toWorld(spec.hipLocal());
    }

    /** Horizontal direction the leg reaches out to, in world space. */
    public static Vector3d outward(LegSpec spec, ShipState ship) {
        Vector3d up = ship.up();
        Vector3d out = ShipState.horizontal(ship.pose.dirToWorld(spec.outwardLocal()), up);
        if (out.lengthSquared() < 1e-6) {
            // Leg facing straight down or up: reach away from the centre of mass instead.
            out = ShipState.horizontal(hip(spec, ship).sub(ship.com), up);
        }
        if (out.lengthSquared() < 1e-6) out = ShipState.horizontal(new Vector3d(1, 0, 0), up);
        return out.normalize();
    }

    /** Ideal rest spot at hip height: out from the hip and ahead along the hip's actual motion. */
    public static Vector3d home(LegSpec spec, ShipState ship) {
        return home(spec, ship, ship.velocityAt(hip(spec, ship)));
    }

    /**
     * Ideal rest spot at hip height: out from the hip and ahead along {@code hipMotion}. While the ship is driven
     * that's where the pilot is steering it, not how it happens to be moving (the body sways to shift its weight,
     * and feet that chased the sway would never settle).
     */
    public static Vector3d home(LegSpec spec, ShipState ship, Vector3dc hipMotion) {
        Vector3d hip = hip(spec, ship);
        Vector3d up = ship.up();
        Vector3d motion = ShipState.horizontal(hipMotion, up);
        Vector3d lead = new Vector3d(motion).mul(LocomotionTuning.LEAD_SECONDS);
        double speed = motion.length();
        if (speed > 1e-6) {
            double ramp = Math.min(1, speed / (LocomotionTuning.FULL_STRIDE_SPEED * spec.length()));
            lead.fma(ramp * LocomotionTuning.STANCE_AHEAD * spec.stepTrigger() / speed, motion);
        }
        double maxLead = LocomotionTuning.MAX_LEAD * spec.length();
        if (lead.length() > maxLead) lead.normalize().mul(maxLead);
        return hip.fma(spec.homeRadius(), outward(spec, ship)).add(lead);
    }

    /** Ground under the home spot within the leg's reach, or null if there is none. */
    @Nullable
    public static Vector3d foothold(LegSpec spec, ShipState ship, Terrain terrain) {
        return foothold(spec, ship, terrain, home(spec, ship));
    }

    /** Ground under the given home spot within the leg's reach, or null if there is none. */
    @Nullable
    public static Vector3d foothold(LegSpec spec, ShipState ship, Terrain terrain, Vector3dc home) {
        Terrain.Hit hit = footing(spec, ship, terrain, home);
        return hit == null ? null : hit.point();
    }

    /** {@link #foothold}, with the way the surface faces. */
    @Nullable
    public static Terrain.Hit footing(LegSpec spec, ShipState ship, Terrain terrain, Vector3dc home) {
        Vector3d hip = hip(spec, ship);
        Vector3d up = ship.up();
        Vector3d offset = ShipState.horizontal(new Vector3d(home).sub(hip), up);
        double above = LocomotionTuning.CAST_ABOVE * spec.length();
        double below = LocomotionTuning.CAST_BELOW * spec.length();
        double comfort = spec.maxReach() * LocomotionTuning.COMFORT_REACH;
        Terrain.Hit reachable = null, fallback = null;
        for (double pull : LocomotionTuning.PULL_IN) {
            Vector3d spot = new Vector3d(hip).fma(pull, offset);
            Terrain.Hit hit = terrain.surface(new Vector3d(spot).fma(above, up), new Vector3d(spot).fma(-below, up));
            if (hit == null) continue;
            double d = hit.point().distance(hip);
            if (d <= comfort && reliable(spec, ship, terrain, hit)) return hit;
            if (d <= spec.maxReach()) {
                if (fallback == null) fallback = hit;
                if (reachable == null && reliable(spec, ship, terrain, hit)) reachable = hit;
            }
        }
        // Nothing reliable within reach: keep the first spot the leg can reach, as before, rather than lose the foot.
        return reachable != null ? reachable : fallback;
    }

    /**
     * Whether a foothold is a reliable place to stand: the ground is flat around it, so the foot isn't balancing on a
     * lip, a broken corner or a rough patch. It samples the ground a pad's radius away in four directions; a drop, or
     * a height that differs by more than {@link LocomotionTuning#FOOT_FLAT_TOLERANCE}, makes the spot unreliable.
     */
    static boolean reliable(LegSpec spec, ShipState ship, Terrain terrain, Terrain.Hit hit) {
        Vector3d up = ship.up();
        Vector3d e1 = ShipState.horizontal(Math.abs(up.x) < 0.9 ? new Vector3d(1, 0, 0) : new Vector3d(0, 0, 1), up).normalize();
        Vector3d e2 = new Vector3d(up).cross(e1);
        double pad = LocomotionTuning.FOOT_PAD * spec.length();
        double above = LocomotionTuning.CAST_ABOVE * spec.length();
        double below = LocomotionTuning.CAST_BELOW * spec.length();
        double height = hit.point().dot(up);
        Vector3d[] dirs = {e1, new Vector3d(e1).negate(), e2, new Vector3d(e2).negate()};
        for (Vector3d dir : dirs) {
            Vector3d sample = new Vector3d(hit.point()).fma(pad, dir);
            Terrain.Hit ground = terrain.surface(new Vector3d(sample).fma(above, up), new Vector3d(sample).fma(-below, up));
            if (ground == null) return false;   // drops away: a lip
            if (Math.abs(ground.point().dot(up) - height) > LocomotionTuning.FOOT_FLAT_TOLERANCE) return false;   // a step or rough ground
        }
        return true;
    }

    /**
     * Where a gripping foot goes while the ship walks: as {@link #footing}, but a surface in the way or round an edge
     * counts too, which is how a climbing ship changes surface.
     * <ul>
     *   <li>Ahead: a surface the hip is heading into, at hip height (so it's a wall, not a step).</li>
     *   <li>Round an edge: past the end of this surface, back along the far side of it. Over the top of a wall, or
     *       down the face of a cliff.</li>
     * </ul>
     * Standing ships stay on the surface they're on.
     *
     * @param hipMotion how the hip is being driven
     */
    @Nullable
    public static Terrain.Hit gripFooting(LegSpec spec, ShipState ship, Terrain terrain, Vector3dc home, Vector3dc hipMotion) {
        Vector3d up = ship.up();
        Vector3d heading = ShipState.horizontal(hipMotion, up);
        if (heading.lengthSquared() < 1e-6) return footing(spec, ship, terrain, home);
        heading.normalize();
        Vector3d hip = hip(spec, ship);
        double comfort = spec.maxReach() * LocomotionTuning.COMFORT_REACH;

        Terrain.Hit ahead = terrain.surface(hip, new Vector3d(hip).fma(comfort, heading));
        if (ahead != null && -ahead.normal().dot(heading) > LocomotionTuning.GRIP_FACING) return ahead;

        Vector3d above = new Vector3d(home).fma(LocomotionTuning.CAST_ABOVE * spec.length(), up);
        Vector3d below = new Vector3d(home).fma(-LocomotionTuning.CAST_BELOW * spec.length(), up);
        if (terrain.surface(above, below) == null) {
            Vector3d past = new Vector3d(home).fma(-spec.standHeight() - LocomotionTuning.GRIP_WRAP_DEPTH * spec.length(), up);
            Terrain.Hit round = terrain.surface(past, new Vector3d(past).fma(-spec.length(), heading));
            if (round != null && round.normal().dot(heading) > LocomotionTuning.GRIP_FACING
                    && round.point().distance(hip) <= spec.maxReach()) return round;
        }
        return footing(spec, ship, terrain, home);
    }

    /** Preferred knee direction: up and out, so legs arch like a spider's instead of folding under the body. */
    public static Vector3d pole(LegSpec spec, ShipState ship) {
        return ship.up().fma(0.6, outward(spec, ship)).normalize();
    }

    static Vector3d horizontalOf(Vector3dc v, Vector3dc up) {
        return ShipState.horizontal(v, up);
    }
}
