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
        Vector3d hip = hip(spec, ship);
        Vector3d up = ship.up();
        Vector3d offset = ShipState.horizontal(new Vector3d(home).sub(hip), up);
        double above = LocomotionTuning.CAST_ABOVE * spec.length();
        double below = LocomotionTuning.CAST_BELOW * spec.length();
        double comfort = spec.maxReach() * LocomotionTuning.COMFORT_REACH;
        Vector3d reachable = null;
        for (double pull : LocomotionTuning.PULL_IN) {
            Vector3d spot = new Vector3d(hip).fma(pull, offset);
            Vector3d hit = terrain.raycast(new Vector3d(spot).fma(above, up), new Vector3d(spot).fma(-below, up));
            if (hit == null) continue;
            double d = hit.distance(hip);
            if (d <= comfort) return hit;
            if (reachable == null && d <= spec.maxReach()) reachable = hit;
        }
        return reachable;   // nothing comfortable: the first spot the leg can still reach, if any
    }

    /** Preferred knee direction: up and out, so legs arch like a spider's instead of folding under the body. */
    public static Vector3d pole(LegSpec spec, ShipState ship) {
        return ship.up().fma(0.6, outward(spec, ship)).normalize();
    }

    static Vector3d horizontalOf(Vector3dc v, Vector3dc up) {
        return ShipState.horizontal(v, up);
    }
}
