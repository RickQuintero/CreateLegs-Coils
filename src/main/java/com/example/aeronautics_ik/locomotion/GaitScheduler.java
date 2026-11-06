package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Decides which legs may start a step this tick.
 *
 * A leg wants to step when its planted foot has drifted from its current foothold by more than its trigger
 * distance, or when it's nearly straight; once overstretched it holds nothing up and may always move.
 *
 * <p>Legs step in groups. With four or more legs, they're split into two alternating groups by going around the body
 * (every other leg), so four legs move in diagonal pairs (a trot) and six in tripods. With three or fewer, each leg
 * is its own group and they move one at a time. A group lifts when one of its legs wants to step and the feet that
 * stay down still balance the ship ({@link #isBalanced}); only one group is in the air at a time. Three legs or fewer
 * can never balance on the rest, so they step dynamically ({@link LocomotionTuning#DYNAMIC_MAX_LEGS}).
 *
 * <p>No queue-jumping: when the neediest group can't lift yet, nobody else lifts either. It becomes the waiting group,
 * the body shifts its weight over the other feet for it, and it keeps its place in line until it has stepped.
 */
public final class GaitScheduler {

    private GaitScheduler() {}

    /**
     * Can these planted feet hold the ship? Three or more: the centre of mass is inside them with the margin.
     * Exactly two: it lies near the line between them, away from its ends (dynamic balance, as in a trot; the legs
     * catch the small sway on the next step).
     */
    public static boolean isBalanced(List<Vector3d> feet, Vector3d com, Vector3d up, double margin, double meanLength) {
        if (feet.size() >= 3) return SupportPolygon.of(feet, up).contains(com, margin);
        if (feet.size() != 2) return false;
        double[] tl = lineOffset(feet.get(0), feet.get(1), com, up);
        return tl[0] >= LocomotionTuning.LINE_END_MARGIN && tl[0] <= 1 - LocomotionTuning.LINE_END_MARGIN
                && tl[1] <= LocomotionTuning.LINE_TOLERANCE * meanLength;
    }

    /**
     * How far (horizontally) the centre of mass is outside these feet: 0 inside three or more, the distance to the
     * segment between two, to the foot for one. Infinite with none.
     */
    public static double supportOffset(List<Vector3d> feet, Vector3d com, Vector3d up) {
        if (feet.isEmpty()) return Double.POSITIVE_INFINITY;
        if (feet.size() >= 3) return Math.max(0, -SupportPolygon.of(feet, up).depth(com));
        if (feet.size() == 1) return ShipState.horizontal(new Vector3d(feet.get(0)).sub(com), up).length();
        double[] tl = lineOffset(feet.get(0), feet.get(1), com, up);
        if (tl[0] >= 0 && tl[0] <= 1) return tl[1];
        Vector3d end = tl[0] < 0 ? feet.get(0) : feet.get(1);
        return ShipState.horizontal(new Vector3d(end).sub(com), up).length();
    }

    /** Where the centre of mass is along the line a→b (0..1) and how far it is from it, horizontally. */
    static double[] lineOffset(Vector3d a, Vector3d b, Vector3d com, Vector3d up) {
        Vector3d ha = ShipState.horizontal(a, up), ab = ShipState.horizontal(new Vector3d(b).sub(a), up);
        Vector3d c = ShipState.horizontal(com, up);
        double len2 = ab.lengthSquared();
        if (len2 < 1e-9) return new double[]{-1, Double.MAX_VALUE};
        double t = new Vector3d(c).sub(ha).dot(ab) / len2;
        return new double[]{t, new Vector3d(ha).fma(t, ab).distance(c)};
    }

    /**
     * The step groups. Four or more legs: two groups, alternating as you go around the centre of mass (in the ship's
     * own frame, so the split never changes while the ship turns). Fewer, or climbing: one leg per group.
     */
    public static List<List<Leg>> groups(List<Leg> legs, ShipState ship) {
        List<List<Leg>> groups = new ArrayList<>();
        if (legs.size() < 4 || ship.climbing) {   // climbing: one foot off the surface at a time
            for (Leg leg : legs) groups.add(List.of(leg));
            return groups;
        }
        Vector3d comLocal = ship.pose.toLocal(ship.com);
        List<Leg> around = new ArrayList<>(legs);
        around.sort(Comparator.comparingDouble((Leg l) ->
                Math.atan2(l.spec.hipLocal().z() - comLocal.z, l.spec.hipLocal().x() - comLocal.x)));
        List<Leg> even = new ArrayList<>(), odd = new ArrayList<>();
        for (int i = 0; i < around.size(); i++) (i % 2 == 0 ? even : odd).add(around.get(i));
        groups.add(even);
        groups.add(odd);
        return groups;
    }

    /** Legs to lift now, and the group waiting for the body to shift its weight (empty if none). */
    public record Plan(List<Leg> lift, List<Leg> waiting) {}

    public static Plan plan(List<Leg> legs, ShipState ship, List<Leg> committed) {
        Vector3d up = ship.up();
        int n = legs.size();
        boolean busy = false;
        double meanLength = 0;
        for (Leg leg : legs) {
            if (leg.stepping) busy = true;
            meanLength += leg.spec.length();
        }
        meanLength /= Math.max(1, n);
        double margin = LocomotionTuning.BALANCE_MARGIN * meanLength;

        List<Leg> lift = new ArrayList<>();
        for (Leg leg : legs) {
            leg.need = 0;
            if (leg.stepping || leg.planted == null || leg.foothold == null) continue;
            Vector3d hip = FootPlanner.hip(leg.spec, ship);
            double drift = ShipState.horizontal(new Vector3d(leg.planted).sub(leg.foothold), up).length();
            leg.need = drift / leg.spec.stepTrigger();
            // Nearly straight: wants to step (need 1 at the stretch trigger, 2 at full reach) before it's useless.
            double stretch = leg.planted.distance(hip) / leg.spec.maxReach();
            double t = LocomotionTuning.STRETCH_TRIGGER;
            if (stretch > t) leg.need = Math.max(leg.need, 1 + (stretch - t) / (1 - t));
            if (stretch > 1) {
                leg.need = Math.max(leg.need, 2.0);
                lift.add(leg);   // overstretched: it holds nothing up, so it can move whenever
            }
        }
        if (busy) return new Plan(lift, List.of());   // a group is already in the air

        // The neediest group goes next; the one already waiting keeps its place.
        List<List<Leg>> groups = groups(legs, ship);
        List<Leg> next = null;
        double nextNeed = 0;
        for (List<Leg> group : groups) {
            double need = group.stream().mapToDouble(l -> l.need).max().orElse(0);
            boolean isCommitted = committed != null && !committed.isEmpty() && group.containsAll(committed);
            if (isCommitted && need >= LocomotionTuning.KEEP_TURN_NEED) { next = group; break; }   // keeps its turn
            if (need < 1.0) continue;
            if (need > nextNeed) { next = group; nextNeed = need; }
        }
        if (next == null) return new Plan(lift, List.of());

        if (n <= LocomotionTuning.DYNAMIC_MAX_LEGS) {
            // Too few legs to stand on the rest: step and let the levelling assist hold it upright, but only if the
            // feet that stay down are close enough under the centre of mass for that assist to manage. Otherwise
            // the ship stands (the pace governor stops it) rather than tipping over at every step.
            List<Vector3d> rest = new ArrayList<>();
            for (Leg other : legs) {
                if (!next.contains(other) && !other.stepping && other.planted != null
                        && other.supporting(FootPlanner.hip(other.spec, ship))) rest.add(other.planted);
            }
            if (supportOffset(rest, ship.com, up) > LocomotionTuning.DYNAMIC_STEP_ARM * meanLength) return new Plan(lift, List.of());
            for (Leg leg : next) if (!lift.contains(leg) && leg.planted != null && leg.foothold != null) lift.add(leg);
            return new Plan(lift, List.of());
        }
        List<Vector3d> staying = new ArrayList<>();
        for (Leg other : legs) {
            if (next.contains(other) || lift.contains(other)) continue;
            if (other.supporting(FootPlanner.hip(other.spec, ship))) staying.add(other.planted);
        }
        if (!ship.climbing && !isBalanced(staying, ship.com, up, margin, meanLength)) {
            return new Plan(lift, next);   // wait for the weight shift; nobody jumps ahead
        }
        for (Leg leg : next) {
            if (!lift.contains(leg) && leg.planted != null && leg.foothold != null) lift.add(leg);
        }
        return new Plan(lift, List.of());
    }
}
