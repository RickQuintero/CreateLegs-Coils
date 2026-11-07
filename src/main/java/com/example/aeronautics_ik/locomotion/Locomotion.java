package com.example.aeronautics_ik.locomotion;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One ship's walking: its legs, where they step, and the forces they apply. Pure logic; the Sable integration
 * feeds it the ship's state each game tick ({@link #tick}) and applies {@link #forces} each physics step.
 *
 * <pre>
 *   setLegs ─ which Brain Controllers exist (added / removed / changed)
 *   tick    ─ posture → footholds → gait (who may lift) → steps → weight shift → pace   (game thread, 20 Hz)
 *   forces  ─ support + grip + upright from the planted feet           (physics thread, every step)
 * </pre>
 *
 * Posture (sitting) sits on top of all of that: while sitting, every leg's standing height eases down toward the
 * height that brings the hull near the ground ({@link #setSitting}), and the ship doesn't walk. The planner, gait,
 * support and the leg solvers just see a lower target height and do what they always do.
 */
public final class Locomotion {

    private final Map<Object, Leg> legs = new LinkedHashMap<>();
    private volatile List<Leg> snapshot = List.of();   // for the physics thread
    private volatile Drive drive = Drive.NONE;
    private volatile double pace = 1.0;
    private volatile double strain;                              // peak balance strain this tick (physics thread)
    private volatile double lastStrain;                          // the last full tick's
    private double balanceDepth = Double.POSITIVE_INFINITY;   // centre of mass inside the planted feet (debug)
    private volatile Vector3d balancePoint;                     // where the body is shifting its weight to (null = none)
    private List<Leg> committed = List.of();                    // next group to step, waiting for the weight shift
    private Vector3d swayOrigin;                                // centre of mass when that group started waiting
    private final Map<Object, LegSpec> baseSpecs = new LinkedHashMap<>();   // as the anchors report them
    private final Map<Object, Double> postureShare = new HashMap<>();      // stand share in use (sitting lowers it)
    private volatile Drive requestedDrive = Drive.NONE;
    private boolean sitRequested;
    private double hullBottom = Double.NaN;                     // lowest point of the ship along up (world), if known
    private double crouch;                                      // 0 standing … 1 sitting
    private volatile Vector3d climbUp;                          // the surface's up while climbing; null = against gravity
    private boolean climbForced;                                // set from outside (development): no following the feet
    private boolean cornering;                                  // the frame is turning to a new surface
    private volatile Vector3d holdTrim = new Vector3d();        // learned correction to the hold, blocks/s²

    /** Adds legs for new anchors, drops legs whose anchor is gone, and updates changed ones. */
    public void setLegs(Map<Object, LegSpec> specs) {
        legs.keySet().retainAll(specs.keySet());
        baseSpecs.keySet().retainAll(specs.keySet());
        postureShare.keySet().retainAll(specs.keySet());
        for (Map.Entry<Object, LegSpec> e : specs.entrySet()) {
            baseSpecs.put(e.getKey(), e.getValue());
            LegSpec spec = postured(e.getKey(), e.getValue());
            Leg leg = legs.get(e.getKey());
            if (leg == null) legs.put(e.getKey(), new Leg(e.getKey(), spec));
            else leg.spec = spec;
        }
        snapshot = legs.values().stream().map(Leg::copy).toList();
    }

    /** The walk and turn command; ignored while sitting (a sitting ship stays put). */
    public void setDrive(Drive drive) {
        this.requestedDrive = drive == null ? Drive.NONE : drive;
        this.drive = crouch > 0 || sitRequested ? Drive.NONE : requestedDrive;
    }

    /**
     * Sit (lower the ship toward the ground) or stand. Takes effect gradually over the next ticks.
     *
     * @param hullBottom the ship's lowest point along up (world), so the hull can come down to just above the
     *                   ground; NaN if unknown (legs then fold to a fixed share of their length)
     */
    public void setSitting(boolean sitting, double hullBottom) {
        this.sitRequested = sitting && climbUp == null;   // no sitting on a wall
        this.hullBottom = hullBottom;
    }

    /**
     * Walk on a surface whose up isn't against gravity, or null for normal walking. Everything here plans in terms of
     * {@link ShipState#up()}, so the ship is given a virtual gravity pointing into the surface and treats it as a floor.
     * {@link SupportController.Output#hold} then makes up the difference from real gravity, through the feet.
     */
    public void setClimbUp(@Nullable Vector3dc up) {
        climbForced = up != null;
        if (up == null) letGo();
        else climbUp = new Vector3d(up).normalize();
    }

    /** Off the surface: the feet on it are no floor to stand on under real gravity. */
    private void letGo() {
        if (climbUp == null) return;
        climbUp = null;
        for (Leg leg : legs.values()) {
            leg.planted = null;
            leg.stepping = false;
        }
        committed = List.of();
        snapshot = legs.values().stream().map(Leg::copy).toList();
    }

    /** Follows the surfaces under the feet, for a ship that can climb. Every other ship never leaves this at null. */
    private void updateClimbFrame(ShipState real, double dt) {
        cornering = false;
        if (climbForced) return;
        if (!ClimbFrame.able(legs.values())) {
            letGo();
            return;
        }
        Vector3d wanted = ClimbFrame.wanted(legs.values());
        if (wanted == null) {
            letGo();
            return;
        }
        Vector3d worldUp = real.up();
        Vector3d current = climbUp == null ? worldUp : climbUp;
        cornering = wanted.lengthSquared() > 0 && current.angle(wanted) > Math.toRadians(LocomotionTuning.CLIMB_CORNER_DEG);
        climbUp = ClimbFrame.step(current, wanted, worldUp, dt);
    }

    /** The ship as the legs see it: under the virtual gravity while climbing. */
    public ShipState framed(ShipState ship) {
        Vector3d c = climbUp;
        return c == null || ship.g() < 1e-9 ? ship : ship.climbing(new Vector3d(c).mul(-ship.g()));
    }

    /** What the gripping feet must add so the ship feels virtual gravity, not real; less with too few feet holding. */
    private Vector3d hold(ShipState real, ShipState framed, int feet) {
        double share = Math.min(1, (double) feet / LocomotionTuning.CLIMB_HOLD_FEET);
        return new Vector3d(framed.gravity).sub(real.gravity).add(holdTrim).mul(real.mass * share);
    }

    /**
     * Stops a standing ship creeping along the surface. In Sable a hold against gravity moves the ship slightly while
     * the physics velocity reads zero: on a wall, 0.13 blocks/s whatever the mass. (On the ground and along a surface's
     * normal the height spring absorbs the same effect.) Traction can't see it, so this measures the motion the game
     * tick sees, from the pose, and learns the correction.
     */
    private void learnHold(ShipState real, ShipState framed, double dt) {
        Vector3d creep = ShipState.horizontal(real.velocity, framed.up());
        if (drive.active() || creep.length() > LocomotionTuning.CLIMB_TRIM_MAX_SPEED) return;   // moving, or a one-tick spike
        Vector3d trim = new Vector3d(holdTrim).fma(-LocomotionTuning.CLIMB_TRIM_RATE * dt, creep);
        double max = LocomotionTuning.CLIMB_TRIM_MAX * real.g();
        holdTrim = trim.length() > max ? trim.normalize(max) : trim;
    }

    /** The correction the hold has learned, as a share of gravity (see {@link #learnHold}). */
    public double holdTrimShare(ShipState real) {
        return real.g() > 0 ? holdTrim.length() / real.g() : 0;
    }

    /** 0 standing … 1 fully sitting. */
    public double crouch() {
        return crouch;
    }

    private LegSpec postured(Object key, LegSpec base) {
        Double share = postureShare.get(key);
        return share == null ? base : base.withStandShare(share);
    }

    /**
     * Moves the crouch toward sitting or standing and lowers each leg's standing height accordingly: at full crouch
     * the hips sit just high enough for the hull to clear the ground by {@link LocomotionTuning#SIT_CLEARANCE}, never
     * lower than {@link LocomotionTuning#SIT_MIN_SHARE} of the leg, never higher than standing.
     */
    private void updatePosture(ShipState ship, double dt) {
        double target = sitRequested ? 1 : 0;
        double rate = target > crouch ? LocomotionTuning.SIT_DOWN_RATE : LocomotionTuning.STAND_UP_RATE;
        crouch = target > crouch ? Math.min(target, crouch + rate * dt) : Math.max(target, crouch - rate * dt);
        drive = crouch > 0 || sitRequested ? Drive.NONE : requestedDrive;
        Vector3d up = ship.up();
        for (Map.Entry<Object, LegSpec> e : baseSpecs.entrySet()) {
            LegSpec base = e.getValue();
            Leg leg = legs.get(e.getKey());
            if (leg == null) continue;
            if (crouch <= 0) {
                postureShare.remove(e.getKey());
                leg.spec = base;
                continue;
            }
            double sitHeight;
            if (Double.isFinite(hullBottom)) {
                double hipAboveHull = FootPlanner.hip(base, ship).dot(up) - hullBottom;
                sitHeight = hipAboveHull + LocomotionTuning.SIT_CLEARANCE;
            } else {
                sitHeight = LocomotionTuning.SIT_FALLBACK_SHARE * base.length();
            }
            sitHeight = Math.max(LocomotionTuning.SIT_MIN_SHARE * base.length(), Math.min(base.standHeight(), sitHeight));
            double share = base.standShare() + (sitHeight / base.length() - base.standShare()) * smooth(crouch);
            postureShare.put(e.getKey(), share);
            leg.spec = base.withStandShare(share);
        }
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    public Drive drive() {
        return drive;
    }

    public Collection<Leg> legs() {
        return legs.values();
    }

    /** Plan one game tick: footholds, which legs lift, and step progress. */
    public void tick(ShipState real, Terrain terrain, double dt) {
        updateClimbFrame(real, dt);
        ShipState ship = framed(real);
        if (ship != real) learnHold(real, ship, dt);
        else holdTrim = new Vector3d();
        Vector3d up = ship.up();
        updatePosture(ship, dt);
        List<Leg> all = new ArrayList<>(legs.values());

        if (!all.containsAll(committed)) committed = List.of();
        if (committed.isEmpty()) swayOrigin = null;
        else if (swayOrigin == null) swayOrigin = new Vector3d(ship.com);
        Vector3d sway = swayOrigin == null ? new Vector3d() : ShipState.horizontal(new Vector3d(ship.com).sub(swayOrigin), up);

        Drive d = drive;
        boolean climbable = !climbForced && ClimbFrame.able(all);
        for (Leg leg : all) {
            if (committed.contains(leg)) leg.sway.set(sway);   // frozen once it lifts, cleared when it lands
            else if (!leg.stepping) leg.sway.zero();
            Vector3d motion = intendedHipVelocity(leg, ship, d);
            leg.home = FootPlanner.home(leg.spec, ship, motion).sub(leg.sway);
            Terrain.Hit hold = climbable
                    ? FootPlanner.gripFooting(leg.spec, ship, terrain, leg.home, d.active() ? motion : new Vector3d())
                    : FootPlanner.footing(leg.spec, ship, terrain, leg.home);
            leg.foothold = hold == null ? null : hold.point();
            leg.footholdNormal = hold == null ? null : hold.normal();
            Vector3d hip = FootPlanner.hip(leg.spec, ship);
            if (leg.stepping) continue;
            if (leg.planted == null) {
                // First touch: grab the ground at the leg's rest spot, not led by the hip's motion. The motion can't be
                // trusted yet (Sable reports a velocity spike the tick a ship is assembled), and a foot planted where a
                // spike pointed stayed there: under the other hip, legs crossed.
                Terrain.Hit rest = FootPlanner.footing(leg.spec, ship, terrain, FootPlanner.home(leg.spec, ship, new Vector3d()));
                if (rest != null) {
                    leg.planted = rest.point();
                    leg.plantedNormal = rest.normal();
                } else if (leg.foothold != null) {
                    leg.planted = new Vector3d(leg.foothold);
                    leg.plantedNormal = leg.footholdNormal;
                }
            } else if (leg.foothold == null && leg.planted.distance(hip) > leg.spec.maxReach()) {
                leg.planted = null;                                                   // lifted off: no ground in reach
            }
        }

        double speed = ShipState.horizontal(ship.velocity, up).length();
        // A gripping ship with a foot off the edge of what it's on: it holds on and moves that foot, not waiting for a
        // weight shift that can't come. It only happens rounding an edge; flat ground never gets here.
        boolean atEdge = climbable && !ship.climbing && all.stream().anyMatch(l -> l.planted == null);
        ShipState gait = atEdge ? ship.climbing(ship.gravity) : ship;
        GaitScheduler.Plan plan = GaitScheduler.plan(all, gait, committed);
        committed = plan.waiting();
        for (Leg leg : plan.lift()) {
            leg.stepping = true;
            leg.stepFrom.set(leg.planted);
            leg.stepTo.set(leg.foothold);
            if (leg.plantedNormal != null) leg.stepFromNormal.set(leg.plantedNormal);
            if (leg.footholdNormal != null) leg.stepToNormal.set(leg.footholdNormal);
            leg.stepT = 0;
            double seconds = LocomotionTuning.STEP_TIME_BASE + LocomotionTuning.STEP_TIME_PER_BLOCK * leg.spec.length();
            leg.stepSeconds = Math.max(LocomotionTuning.STEP_TIME_MIN, seconds / (1 + speed / leg.spec.length()));
        }

        for (Leg leg : all) {
            if (!leg.stepping) continue;
            if (leg.foothold != null && leg.foothold.distance(leg.stepTo) > LocomotionTuning.STEP_RETARGET) {
                leg.stepTo.set(leg.foothold);   // follow the target while turning or speeding up
                if (leg.footholdNormal != null) leg.stepToNormal.set(leg.footholdNormal);
            }
            leg.stepT = Math.min(1, leg.stepT + dt / leg.stepSeconds);
            if (leg.stepT >= 1) {
                leg.stepping = false;
                leg.planted = new Vector3d(leg.stepTo);
                leg.plantedNormal = new Vector3d(leg.stepToNormal);
            }
        }
        updateBalancePoint(all, gait);
        updatePace(all, gait);
        snapshot = all.stream().map(Leg::copy).toList();   // the physics thread reads copies
    }

    /**
     * Weight shift: where the centre of mass should be. While a leg is up, safely inside the feet still down. While a
     * group wants to step but lifting it would tip the ship, over the other feet (inside three or more, onto the line
     * between two), so the body sways over them first and the gait lets the group go. "Safely" is
     * {@link LocomotionTuning#SHIFT_DEPTH} balance margins deep, and the body only moves as far as it must (toward the
     * middle of those feet), so the sway stays small.
     */
    public Vector3d balancePoint() {
        return balancePoint;
    }

    /**
     * The group that will want to step next, once it's past {@link LocomotionTuning#PRE_SHIFT_NEED}: the body starts
     * swaying over the other feet while it still walks, so the group can lift without the ship stopping to wait.
     */
    private static List<Leg> upcomingGroup(List<Leg> all, ShipState ship) {
        List<Leg> best = List.of();
        double bestNeed = LocomotionTuning.PRE_SHIFT_NEED;
        for (List<Leg> group : GaitScheduler.groups(all, ship)) {
            double need = group.stream().mapToDouble(l -> l.need).max().orElse(0);
            if (need >= bestNeed) { best = group; bestNeed = need; }
        }
        return best;
    }

    /** How the hip should be moving: the drive's walk and turn at full pace, or (undriven) how it is moving. */
    private Vector3d intendedHipVelocity(Leg leg, ShipState ship, Drive d) {
        Vector3d hip = FootPlanner.hip(leg.spec, ship);
        if (!d.active()) return ship.velocityAt(hip);
        Vector3d up = ship.up();
        double meanLength = 0;
        for (Leg l : legs.values()) meanLength += l.spec.length();
        meanLength /= Math.max(1, legs.size());
        Vector3d v = new Vector3d();
        Vector3d fwd = ShipState.horizontal(ship.pose.dirToWorld(d.forwardLocal()), up);
        if (fwd.lengthSquared() > 1e-9) v.set(fwd.normalize()).mul(LocomotionTuning.walkSpeed(d.speed(), meanLength, ClimbFrame.able(legs.values())));
        double yaw = d.turn() * LocomotionTuning.TURN_RATE;
        return v.add(new Vector3d(up).mul(yaw).cross(ShipState.horizontal(hip.sub(ship.com), up)));
    }

    private void updateBalancePoint(List<Leg> all, ShipState ship) {
        balancePoint = null;
        if (all.size() <= LocomotionTuning.DYNAMIC_MAX_LEGS) return;   // steps dynamically: no swaying
        if (ship.climbing) return;                                     // held by grip: nothing to tip over
        boolean anyStepping = all.stream().anyMatch(l -> l.stepping);
        // While a group waits, or is about to want a step: shift over the feet that will stay down when it lifts.
        // While stepping with three or more feet down (a crawl): keep the body inside them. A trot's two-foot swing
        // needs no shifting.
        List<Leg> leaving = anyStepping ? List.of() : committed;
        if (!anyStepping && leaving.isEmpty()) leaving = upcomingGroup(all, ship);
        if (!anyStepping && leaving.isEmpty()) return;
        List<Vector3d> staying = new ArrayList<>();
        Vector3d centre = new Vector3d();
        double meanLength = 0;
        for (Leg leg : all) {
            meanLength += leg.spec.length();
            if (leaving.contains(leg) || leg.stepping || !leg.supporting(FootPlanner.hip(leg.spec, ship))) continue;
            staying.add(leg.planted);
            centre.add(leg.planted);
        }
        meanLength /= all.size();
        Vector3d up = ship.up();

        if (staying.size() == 2 && !anyStepping) {
            // Two feet: move toward the line between them (away from its ends), only until comfortably within the
            // trot tolerance of it. The smaller the sway, the less the other legs are stretched by it.
            Vector3d a = staying.get(0), b = staying.get(1);
            double[] tl = GaitScheduler.lineOffset(a, b, ship.com, up);
            double end = LocomotionTuning.LINE_END_MARGIN + 0.05;
            double t = Math.max(end, Math.min(1 - end, tl[0]));
            Vector3d onLine = new Vector3d(a).lerp(b, t);
            Vector3d toLine = ShipState.horizontal(onLine.sub(ship.com), up);
            double keep = 0.5 * LocomotionTuning.LINE_TOLERANCE * meanLength;   // stop this far short of the line
            double dist = toLine.length();
            if (t == tl[0] && dist <= keep) return;                           // already there: no sway
            if (t == tl[0] && dist > keep) toLine.mul((dist - keep) / dist);
            balancePoint = new Vector3d(ship.com).add(toLine);
            return;
        }
        if (staying.size() < 3) return;
        centre.div(staying.size());

        SupportPolygon poly = SupportPolygon.of(staying, up);
        double want = LocomotionTuning.SHIFT_DEPTH * LocomotionTuning.BALANCE_MARGIN * meanLength;
        if (poly.depth(ship.com) >= want) return;                     // already safe: no sway
        // Depth grows along the line from the centre of mass toward the middle of the feet; find where it's enough.
        Vector3d toCentre = ShipState.horizontal(new Vector3d(centre).sub(ship.com), up);
        double lo = 0, hi = 1;
        if (poly.depth(new Vector3d(ship.com).add(toCentre)) < want) lo = hi;   // even the middle isn't enough: go there
        for (int i = 0; i < 12 && lo < hi; i++) {
            double mid = (lo + hi) / 2;
            if (poly.depth(new Vector3d(ship.com).fma(mid, toCentre)) >= want) hi = mid; else lo = mid;
        }
        balancePoint = new Vector3d(ship.com).fma(hi, toCentre);
    }

    private void updatePace(List<Leg> all, ShipState ship) {
        Vector3d up = ship.up();
        double worstNeed = 0, meanLength = 0;
        boolean anyStepping = false;
        List<Vector3d> down = new ArrayList<>();
        for (Leg leg : all) {
            meanLength += leg.spec.length();
            if (leg.stepping) { anyStepping = true; continue; }
            worstNeed = Math.max(worstNeed, leg.need);   // set by the gait this tick
            if (leg.supporting(FootPlanner.hip(leg.spec, ship))) down.add(leg.planted);
        }
        meanLength /= Math.max(1, all.size());
        balanceDepth = SupportPolygon.of(down, up).depth(ship.com);

        double target = 1 - (worstNeed - LocomotionTuning.PACE_FULL_NEED)
                / (LocomotionTuning.PACE_STOP_NEED - LocomotionTuning.PACE_FULL_NEED);
        target = Math.max(0, Math.min(1, target));
        if (!committed.isEmpty()) target = 0;   // a group is waiting for the weight shift: pause, shift, step, go on
        if (cornering) target = Math.min(target, LocomotionTuning.CLIMB_CORNER_PACE);   // give the body time to turn
        // Balance brake: a walker slows when its centre of mass leaves the feet. A climbing ship only has one to check
        // when its feet are all on one surface; across a corner the feet span two planes and there's no polygon.
        if (anyStepping && all.size() > 2 && down.size() >= 3 && (!ship.climbing || onOneSurface(all, up))) {
            double margin = LocomotionTuning.BALANCE_MARGIN * meanLength;
            target *= Math.max(0, Math.min(1, balanceDepth / margin));
        }
        // Struggling to stay balanced: walk slower, then not at all (standing still is the easiest to balance).
        lastStrain = strain;
        strain = 0;
        target *= 1 - Math.max(0, Math.min(1, (lastStrain - LocomotionTuning.STRAIN_SLOW)
                / (LocomotionTuning.STRAIN_STOP - LocomotionTuning.STRAIN_SLOW)));
        pace += (target - pace) * LocomotionTuning.PACE_SMOOTHING;
        // A grip ship with its centre of mass at the edge of its feet is about to walk off something: stop now.
        if (ClimbFrame.able(all) && anyStepping && down.size() >= 3
                && balanceDepth < LocomotionTuning.LIP_BRAKE * LocomotionTuning.BALANCE_MARGIN * meanLength) {
            pace = Math.min(pace, target);
        }
    }

    /** True when every foot that carries the ship is on a surface facing (within ~45°) the ship's current up. */
    private static boolean onOneSurface(List<Leg> all, Vector3d up) {
        for (Leg leg : all) {
            if (leg.planted == null || leg.stepping || leg.plantedNormal == null) continue;
            if (leg.plantedNormal.dot(up) < 0.7) return false;
        }
        return true;
    }

    /** Current pace (0..1): how much of the commanded walk/turn the legs can keep up with. */
    public double pace() {
        return pace;
    }

    /** How deep the centre of mass is inside the planted feet, in blocks (negative = outside). */
    public double balanceDepth() {
        return balanceDepth;
    }

    /** Forces for this physics step, from the latest plan. Safe to call from the physics thread. */
    public SupportController.Output forces(ShipState real, double dt) {
        ShipState ship = framed(real);
        List<Leg> current = snapshot;
        SupportController.Output out = current.isEmpty() ? SupportController.Output.NOTHING
                : SupportController.compute(current, ship, drive, pace, balancePoint, dt);
        if (ship != real) out = out.withHold(hold(real, ship, out.supporting()));
        strain = Math.max(out.strain(), strain);   // held until the next tick reads it
        Map<Object, Double> l = new HashMap<>();
        Vector3d up = ship.up();
        for (SupportController.Push p : out.pushes()) l.merge(p.key(), Math.max(0, p.force().dot(up)), Double::sum);
        loads = l;
        weight = ship.mass * ship.g();
        // Required power: each leg's need averaged over about a second (zero while lifted), so the readout shows what
        // it carries over its steps, steady as legs take turns.
        Map<Object, Double> now = new HashMap<>();
        for (SupportController.Push p : out.pushes()) now.merge(p.key(), p.requiredPower(), Math::max);
        double k = 1 - Math.exp(-dt / LocomotionTuning.REQUIRED_POWER_SECONDS);
        Map<Object, Double> r = new HashMap<>();
        for (Leg leg : current) {
            double old = requiredPower.getOrDefault(leg.key, 0.0);
            r.put(leg.key, old + (now.getOrDefault(leg.key, 0.0) - old) * k);
        }
        requiredPower = r;
        return out;
    }

    private volatile Map<Object, Double> loads = Map.of();
    private volatile Map<Object, Double> requiredPower = Map.of();
    private volatile double weight;

    /**
     * The power each leg needs to carry what balance asks of it, averaged over about a second: 1 is the usual limit.
     * Above the leg's power it's overloaded: capped, and the ship sags or stops.
     */
    public Map<Object, Double> requiredPower() {
        return requiredPower;
    }

    /** Each supporting leg's load (force along up, the last physics step); legs not carrying any are absent. */
    public Map<Object, Double> loads() {
        return loads;
    }

    /** The ship's weight (mass × gravity) at the last physics step. */
    public double weight() {
        return weight;
    }

    /** How hard balancing was over the last tick (see {@link SupportController.Output#strain}). */
    public double strain() {
        return lastStrain;
    }

    /** True when at least one leg has its foot on the ground. */
    public boolean grounded() {
        for (Leg leg : legs.values()) if (leg.planted != null) return true;
        return false;
    }
}
