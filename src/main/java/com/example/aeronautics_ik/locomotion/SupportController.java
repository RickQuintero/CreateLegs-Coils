package com.example.aeronautics_ik.locomotion;

import org.joml.Matrix3d;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The forces that make the legs real. Each supporting leg pushes on the ship through its planted foot, the way a
 * rigid leg passes the ground's reaction into the body, so the ship balances physically over its feet.
 *
 * <p>The controller first decides what the whole body needs, then shares it out among the feet:
 * <ul>
 *   <li>Height: a vertical force that holds the hips at standing height above the average height of the feet
 *       (measured from the average, so the body stays level on slopes and steps: uphill legs fold, downhill legs
 *       extend). It's a spring-damper sized from the ship's mass ({@link LocomotionTuning#SUPPORT_HZ}), so heavy and
 *       light ships behave the same.</li>
 *   <li>Grip: planted feet pull the body toward the commanded velocity (walking, turning, weight shift), each
 *       limited by friction against the load it carries.</li>
 *   <li>Level: a torque that rights the body ({@link LocomotionTuning#LEVEL_HZ}), after allowing for the tipping
 *       the grip forces cause.</li>
 * </ul>
 * The vertical loads are then chosen so that together they give exactly that force and torque, with the smallest
 * loads possible and none negative (a foot can push, never pull). With three or more feet around the centre of mass
 * that's always possible; with two (a trot), tipping about the line between them can't come from the feet, and only
 * {@link LocomotionTuning#LEVEL_ASSIST} of it is added as a direct torque (all of it for ships too small to balance
 * on their feet, {@link LocomotionTuning#DYNAMIC_MAX_LEGS}).
 */
public final class SupportController {

    private SupportController() {}

    /**
     * A force at a world point, from the leg {@code key}'s foot. {@code requiredPower} is the power this leg would
     * need to carry the load the balance asked of it (1 = within the usual limit; more = it's capped and the ship
     * sags or stops).
     */
    public record Push(Object key, Vector3d point, Vector3d force, double requiredPower) {}

    /** Everything to apply this physics step, in world space. */
    /**
     * @param strain how hard balancing is: 1 means the legs give all the steadying they're allowed to and it isn't
     *               enough, or the ship is tilted to the safe limit. Ordinary walking stays well below.
     * @param hold   force at the centre of mass from feet gripping a surface (see {@link Locomotion#setClimbUp});
     *               zero unless climbing
     */
    public record Output(List<Push> pushes, Vector3d torque, int supporting, double strain, Vector3d hold) {
        public static final Output NOTHING = new Output(List.of(), new Vector3d(), 0, 0);

        public Output(List<Push> pushes, Vector3d torque, int supporting, double strain) {
            this(pushes, torque, supporting, strain, new Vector3d());
        }

        public Output withHold(Vector3d hold) {
            return new Output(pushes, torque, supporting, strain, hold);
        }
    }

    /**
     * @param pace         0..1 from the pace governor; scales the walk and turn commands
     * @param balancePoint where to move the centre of mass (weight shift), or null
     */
    public static Output compute(List<Leg> legs, ShipState ship, Drive drive, double pace, Vector3d balancePoint, double dt) {
        Vector3d up = ship.up();
        List<Vector3d> feet = new ArrayList<>();
        List<Vector3d> hips = new ArrayList<>();
        List<Object> keys = new ArrayList<>();
        List<Double> powers = new ArrayList<>();
        double meanLength = 0;
        for (Leg leg : legs) {
            Vector3d hip = FootPlanner.hip(leg.spec, ship);
            meanLength += leg.spec.length();
            if (leg.supporting(hip)) {
                feet.add(leg.planted);
                hips.add(hip);
                keys.add(leg.key);
                powers.add(leg.spec.power());
            }
        }
        int n = feet.size();
        if (n == 0) return Output.NOTHING;
        meanLength /= legs.size();

        // Ground reference: every leg's foot (a stepping leg counts where it will land), so a lifting foot doesn't
        // make the reference, and with it the body, jump.
        double ground = 0;
        int counted = 0;
        for (Leg leg : legs) {
            Vector3d f = leg.stepping ? leg.stepTo : leg.planted;
            if (f == null) continue;
            ground += f.dot(up);
            counted++;
        }
        ground /= counted;

        // Height error and vertical speed, averaged over all hips (the average cancels out tilting).
        double heightError = 0, verticalSpeed = 0;
        for (Leg leg : legs) {
            Vector3d hip = FootPlanner.hip(leg.spec, ship);
            heightError += ground + leg.spec.standHeight() - hip.dot(up);
            verticalSpeed += ship.velocityAt(hip).dot(up);
        }
        heightError /= legs.size();
        verticalSpeed /= legs.size();

        double m = ship.mass, g = ship.g();
        double w0 = 2 * Math.PI * LocomotionTuning.SUPPORT_HZ;
        double lift = m * g + m * (w0 * w0 * heightError - 2 * LocomotionTuning.SUPPORT_DAMPING * w0 * verticalSpeed);
        // Each leg may carry up to its power times the usual share limit (Leg Power; 1 = as always).
        double baseLoad = LocomotionTuning.MAX_LEG_LOAD * m * g / n;
        double[] maxLoads = new double[n];
        double totalCapacity = 0;
        for (int i = 0; i < n; i++) {
            maxLoads[i] = baseLoad * powers.get(i);
            totalCapacity += maxLoads[i];
        }
        lift = Math.max(0, Math.min(totalCapacity, lift));

        // ── Grip ──
        double rate = drive.active() ? LocomotionTuning.TRACTION_RATE : LocomotionTuning.IDLE_TRACTION_RATE;
        Vector3d walk = new Vector3d();
        double yawRate = 0;
        if (drive.active()) {
            Vector3d fwd = ShipState.horizontal(ship.pose.dirToWorld(drive.forwardLocal()), up);
            if (fwd.lengthSquared() > 1e-9) walk = fwd.normalize().mul(pace * LocomotionTuning.walkSpeed(drive.speed(), meanLength, ClimbFrame.able(legs)));
            yawRate = pace * drive.turn() * LocomotionTuning.TURN_RATE;
        }
        if (balancePoint != null) {
            // Weight shift: drift the centre of mass toward the balance point, on top of any walking.
            Vector3d shift = ShipState.horizontal(new Vector3d(balancePoint).sub(ship.com), up).mul(LocomotionTuning.SHIFT_RATE);
            double max = LocomotionTuning.SHIFT_MAX_SPEED * meanLength;
            if (shift.length() > max) shift.normalize().mul(max);
            walk.add(shift);
        }
        List<Vector3d> grips = new ArrayList<>(n);
        Vector3d gripTorque = new Vector3d();
        double nominalGrip = LocomotionTuning.FRICTION * lift / n;
        for (int i = 0; i < n; i++) {
            // Each foot drives the body point above it (its hip), not the foot itself, so tilting doesn't feed back
            // into the grip.
            Vector3d hip = hips.get(i);
            Vector3d wanted = new Vector3d(up).mul(yawRate).cross(ShipState.horizontal(new Vector3d(hip).sub(ship.com), up)).add(walk);
            Vector3d grip = wanted.sub(ShipState.horizontal(ship.velocityAt(hip), up)).mul(m / n * rate);
            if (grip.length() > nominalGrip) grip.normalize().mul(nominalGrip);
            grips.add(grip);
            gripTorque.add(new Vector3d(feet.get(i)).sub(ship.com).cross(grip));
        }

        // ── Level ──
        // Wanted as an angular acceleration, then made a torque through the ship's own inertia (world axes), so each
        // axis gets what it needs: a long ship's easy roll gets a little, its hard pitch a lot.
        Vector3d shipUp = ship.shipUp();
        Vector3d tiltAxis = new Vector3d(shipUp).cross(up);
        double tilt = Math.atan2(tiltAxis.length(), shipUp.dot(up));
        // A grip ship that's upside down lets go of everything: its feet hold it in that pose and nothing turns it over,
        // so it falls onto a surface and grips again. (Only forces are dropped; the feet keep their places.)
        if (ClimbFrame.able(legs) && tilt > Math.toRadians(LocomotionTuning.GRIP_RELEASE_TILT_DEG)) return Output.NOTHING;
        // How fast the tilt changes: the horizontal part of the spin. Turning (spin about world up) never counts,
        // even while slightly tilted; damping it would fight the turn and, through the ship's own spin, wind the
        // tilt up instead of settling it.
        Vector3d tiltRate = ShipState.horizontal(ship.angularVelocity, up);
        // With a Locomotion Core in command, a non-Grip walker is levelled more firmly. Grip ships and ships without a
        // Core keep the levelling they always had.
        boolean coreLevel = drive.active() && !ClimbFrame.able(legs);
        double wl = 2 * Math.PI * (coreLevel ? LocomotionTuning.CORE_LEVEL_HZ : LocomotionTuning.LEVEL_HZ);
        // Spring toward level, ignoring the last fraction of a degree (no constant correcting of tiny errors), and
        // letting go between the safe and give-up tilts: a ship that far over is falling, and pushing harder on
        // its legs would only fling it.
        double letGo = smoothstep(Math.toRadians(LocomotionTuning.SAFE_TILT_DEG), Math.toRadians(LocomotionTuning.GIVE_UP_TILT_DEG), tilt);
        double spring = wl * wl * Math.max(0, tilt - Math.toRadians(LocomotionTuning.LEVEL_DEADBAND_DEG)) * (1 - letGo);
        Vector3d alpha = tiltAxis.lengthSquared() > 1e-18 ? new Vector3d(tiltAxis).normalize(spring) : new Vector3d();
        // Damping, exact over one physics step: it takes away the share 1 - e^(-2 zeta w dt) of the tilt rate per
        // step and never more. (A plain damper stronger than 1/dt overshoots: it reverses the spin each step and
        // grows it. On a long ship's easy roll axis that was the runaway that spun ships and threw them skyward.)
        double dampingRate = 2 * LocomotionTuning.LEVEL_DAMPING * wl;
        double kd = dt > 0 ? (1 - Math.exp(-dampingRate * dt)) / dt : dampingRate;
        alpha.fma(-kd, tiltRate);
        Vector3d levelTorque = ship.inertia.transform(alpha);
        Vector3d needed = ShipState.horizontal(levelTorque.sub(gripTorque), up);
        // The most righting torque legs could ever give: the ship's weight on a lever of one leg length.
        double weightTorque = m * g * meanLength;
        clampLength(needed, LocomotionTuning.MAX_LEVEL_ARM * weightTorque);

        // ── Share the loads ──
        double[] loads = distribute(feet, ship.com, up, lift, needed, meanLength, maxLoads, null);
        // What each leg would have to carry to hold the ship up and level, with no cap: the readout's "required
        // power" (Leg Power). From the weight, not the height spring, so it reads steady while the ship settles.
        double[] wanted = new double[n];
        double[] uncapped = new double[n];
        Arrays.fill(uncapped, Double.MAX_VALUE);
        distribute(feet, ship.com, up, m * g, needed, meanLength, uncapped, wanted);
        Vector3d fromFeet = new Vector3d();
        List<Push> pushes = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Vector3d foot = feet.get(i);
            Vector3d grip = grips.get(i);
            double maxGrip = LocomotionTuning.FRICTION * loads[i];
            if (grip.length() > maxGrip) grip.normalize().mul(maxGrip);
            pushes.add(new Push(keys.get(i), new Vector3d(foot), new Vector3d(up).mul(loads[i]).add(grip), wanted[i] / baseLoad));
            fromFeet.add(new Vector3d(foot).sub(ship.com).cross(up).mul(loads[i]));
        }
        // What the feet can't give (tipping about the line between two feet, or a centre of mass outside them) is
        // added as a direct torque, the way a gyroscope would, but only up to a modest budget: legs can steady a
        // ship that's nearly balanced on them, not hold up one that isn't. Past the budget the ship tips, and
        // strain reports it (the pace governor stops walking, the overlay turns red).
        Vector3d missing = ShipState.horizontal(needed.sub(fromFeet), up);
        double assistBudget = LocomotionTuning.MAX_ASSIST_ARM * weightTorque;
        double strain = Math.max(missing.length() / assistBudget, tilt / Math.toRadians(LocomotionTuning.SAFE_TILT_DEG));
        double assistShare = legs.size() <= LocomotionTuning.DYNAMIC_MAX_LEGS ? 1.0 : LocomotionTuning.LEVEL_ASSIST;
        Vector3d assist = clampLength(missing.mul(assistShare), assistBudget);
        return new Output(pushes, assist, n, strain);
    }

    private static Vector3d clampLength(Vector3d v, double max) {
        double len = v.length();
        if (len > max) v.mul(max / len);
        return v;
    }

    private static double smoothstep(double from, double to, double x) {
        double t = Math.max(0, Math.min(1, (x - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    /**
     * Vertical loads for the feet: together they push up with {@code lift} and turn the body by {@code torque}
     * (horizontal), with the smallest loads that do it and none below zero. Feet that would have to pull are dropped
     * and the rest re-solved. If the torque can't be made exactly (two feet in a line, the centre of mass outside the
     * feet), the closest the feet can do is returned, the lift taking priority.
     */
    static double[] distribute(List<Vector3d> feet, Vector3d com, Vector3d up, double lift, Vector3d torque,
                               double scale, double maxLoad) {
        double[] caps = new double[feet.size()];
        Arrays.fill(caps, maxLoad);
        return distribute(feet, com, up, lift, torque, scale, caps, null);
    }

    /**
     * As above with each foot's own cap; {@code wanted}, if given, receives each foot's load before capping (what
     * the balance asked of it).
     */
    static double[] distribute(List<Vector3d> feet, Vector3d com, Vector3d up, double lift, Vector3d torque,
                               double scale, double[] maxLoads, double[] wanted) {
        int n = feet.size();
        // Two horizontal axes to express torques in.
        Vector3d e1 = ShipState.horizontal(Math.abs(up.x) < 0.9 ? new Vector3d(1, 0, 0) : new Vector3d(0, 0, 1), up).normalize();
        Vector3d e2 = new Vector3d(up).cross(e1);
        final double forceWeight = 10;   // lift first, torque second
        double[][] a = new double[n][3];
        for (int i = 0; i < n; i++) {
            Vector3d arm = new Vector3d(feet.get(i)).sub(com).cross(up);   // torque per unit load
            a[i][0] = forceWeight;
            a[i][1] = arm.dot(e1) / scale;
            a[i][2] = arm.dot(e2) / scale;
        }
        double[] b = {forceWeight * lift, torque.dot(e1) / scale, torque.dot(e2) / scale};

        double[] w = new double[n];
        boolean[] active = new boolean[n];
        Arrays.fill(active, true);
        for (int iter = 0; iter < n; iter++) {
            // w = Aᵀ (A Aᵀ + λI)⁻¹ b over the active feet: the minimum-load solution (least squares when inexact).
            double[][] mm = new double[3][3];
            for (int i = 0; i < n; i++) {
                if (!active[i]) continue;
                for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) mm[r][c] += a[i][r] * a[i][c];
            }
            for (int d = 0; d < 3; d++) mm[d][d] += 1e-6;
            Matrix3d inv = new Matrix3d(mm[0][0], mm[1][0], mm[2][0], mm[0][1], mm[1][1], mm[2][1], mm[0][2], mm[1][2], mm[2][2]).invert();
            Vector3d y = inv.transform(new Vector3d(b[0], b[1], b[2]));
            boolean negative = false;
            for (int i = 0; i < n; i++) {
                w[i] = active[i] ? a[i][0] * y.x + a[i][1] * y.y + a[i][2] * y.z : 0;
                if (active[i] && w[i] < 0) negative = true;
            }
            if (!negative) break;
            int worst = -1;
            for (int i = 0; i < n; i++) if (active[i] && (worst < 0 || w[i] < w[worst])) worst = i;
            active[worst] = false;
            w[worst] = 0;
        }
        for (int i = 0; i < n; i++) {
            if (wanted != null) wanted[i] = Math.max(0, w[i]);
            w[i] = Math.max(0, Math.min(maxLoads[i], w[i]));
        }
        return w;
    }
}
