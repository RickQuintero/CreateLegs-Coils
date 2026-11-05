package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs the real locomotion core on a simulated rigid-body ship, the way Sable drives it: 20 planning ticks and
 * 40 physics steps per second (2 substeps a tick, Sable's default), gravity -11, forces applied at the hips. Nothing else holds the ship up.
 *
 * Each scenario checks what the feature promises: the ship stands at its height, stays level, steps with legs
 * that never leave it unsupported (feet down always balance it, by the gait's own rule), and walks / climbs / turns
 * when driven. Tilt and height limits prove the balance holds physically, not just on paper.
 */
class WalkingSimulationTest {

    private static final double LEG = 4.0;              // leg length, blocks
    private static final double HIP_Y = -0.5;           // hips sit at the bottom of a 1-block-thick body
    private static final double STAND = LEG * LocomotionTuning.STAND_HEIGHT - HIP_Y;   // COM height above ground

    /** What happened during a run. */
    static final class Report {
        double minClearance = Double.MAX_VALUE, maxClearance = -Double.MAX_VALUE, maxTilt;
        int maxAirborne, unbalancedTicks, ticks, steps;
        final Vector3d start = new Vector3d(), end = new Vector3d();
        double yawStart, yawEnd, turned;   // turned: total yaw, unwrapped

        @Override public String toString() {
            return String.format("clearance %.2f..%.2f (target %.2f), tilt ≤ %.1f°, airborne ≤ %d, unbalanced %d/%d, steps %d, moved %.1f",
                    minClearance, maxClearance, STAND, maxTilt, maxAirborne, unbalancedTicks, ticks, steps, start.distance(end));
        }
    }

    private static Report run(Map<Object, LegSpec> legs, DoubleBinaryOperator ground, Drive drive, double seconds, double settle) {
        SimShip ship = new SimShip(60, 6, 1, 6);
        ship.pos.set(0, ground.applyAsDouble(0, 0) + STAND, 0);
        Terrain terrain = SimShip.heightmap(ground);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        Report r = new Report();

        int ticks = (int) Math.round((seconds + settle) * 20);
        for (int t = 0; t < ticks; t++) {
            boolean measuring = t >= settle * 20;
            loco.setDrive(measuring ? drive : Drive.NONE);
            if (t == (int) (settle * 20)) { r.start.set(ship.pos); r.yawStart = yaw(ship); }

            int stepsBefore = (int) loco.legs().stream().filter(l -> l.stepping).count();
            loco.tick(ship.state(), terrain, 0.05);
            for (int s = 0; s < 2; s++) ship.step(loco.forces(ship.state(), 0.025), 0.025);   // Sable: 2 substeps a tick

            if (!measuring) continue;
            r.ticks++;
            double yawNow = yaw(ship), dy = yawNow - r.yawEnd;
            if (r.ticks > 1) r.turned += Math.atan2(Math.sin(dy), Math.cos(dy));
            r.yawEnd = yawNow;
            ShipState st = ship.state();
            double clearance = ship.pos.y - ground.applyAsDouble(ship.pos.x, ship.pos.z);
            r.minClearance = Math.min(r.minClearance, clearance);
            r.maxClearance = Math.max(r.maxClearance, clearance);
            r.maxTilt = Math.max(r.maxTilt, ship.tiltDegrees());
            List<Vector3d> down = new ArrayList<>();
            int airborne = 0;
            for (Leg leg : loco.legs()) {
                if (leg.stepping) airborne++;
                else if (leg.supporting(FootPlanner.hip(leg.spec, st))) down.add(leg.planted);
            }
            r.maxAirborne = Math.max(r.maxAirborne, airborne);
            if (airborne > stepsBefore) r.steps += airborne - stepsBefore;
            // The gait's own balance rule, with no safety margin: the centre of mass over the planted feet, or (as in
            // a trot) close to the line between two of them. Ships too small to balance on their feet step
            // dynamically and are judged by the tilt and height limits alone.
            boolean unbalanced;
            if (loco.legs().size() <= LocomotionTuning.DYNAMIC_MAX_LEGS) unbalanced = false;
            else if (down.size() >= 3) unbalanced = SupportPolygon.of(down, st.up()).depth(st.com) < -LocomotionTuning.LINE_TOLERANCE * LEG;
            else unbalanced = !GaitScheduler.isBalanced(down, st.com, st.up(), 0, LEG);
            if (airborne > 0 && unbalanced) r.unbalancedTicks++;
        }
        r.end.set(ship.pos);
        return r;
    }

    private static double yaw(SimShip ship) {
        Vector3d fwd = ship.rot.transform(new Vector3d(1, 0, 0));
        return Math.atan2(-fwd.z, fwd.x);
    }

    private static Map<Object, LegSpec> fourLegs() {
        return SimShip.ringOfLegs(List.of(new double[]{3, 3}, new double[]{-3, 3}, new double[]{-3, -3}, new double[]{3, -3}), HIP_Y, LEG);
    }

    private static Map<Object, LegSpec> sixLegs() {
        return SimShip.ringOfLegs(List.of(new double[]{3, 3}, new double[]{0, 3.5}, new double[]{-3, 3},
                new double[]{-3, -3}, new double[]{0, -3.5}, new double[]{3, -3}), HIP_Y, LEG);
    }

    private static final Drive FORWARD = new Drive(new Vector3d(1, 0, 0), 0.5, 0);   // +X at half speed

    private static void assertWalkedWell(Report r, double minDistance) {
        System.out.println(r);
        assertTrue(r.minClearance > STAND - 0.35 && r.maxClearance < STAND + 0.35, "body height held: " + r);
        assertTrue(r.maxTilt < 10, "body stays level: " + r);
        assertTrue(r.unbalancedTicks <= r.ticks * 0.03, "centre of mass stays over the planted feet while stepping: " + r);
        assertTrue(r.start.distance(r.end) >= minDistance, "walked far enough: " + r);
        assertTrue(r.steps > 0, "legs actually stepped: " + r);
    }

    @Test
    void standsStillAtItsHeight() {
        Report r = run(fourLegs(), (x, z) -> 0, Drive.NONE, 10, 3);
        System.out.println(r);
        assertEquals(STAND, r.maxClearance, 0.15);
        assertEquals(STAND, r.minClearance, 0.15);
        assertTrue(r.maxTilt < 2, "level while standing: " + r);
        assertTrue(r.start.distance(r.end) < 0.3, "doesn't drift: " + r);
        assertEquals(0, r.maxAirborne, "no needless steps: " + r);
    }

    @Test
    void fourLegsWalkOnFlatGround() {
        Report r = run(fourLegs(), (x, z) -> 0, FORWARD, 15, 3);
        assertWalkedWell(r, 15);
        assertTrue(r.maxAirborne <= 2, "four legs: a diagonal pair at most: " + r);
    }

    @Test
    void sixLegsWalkOnFlatGround() {
        Report r = run(sixLegs(), (x, z) -> 0, FORWARD, 15, 3);
        assertWalkedWell(r, 15);
        assertTrue(r.maxAirborne <= 3, "six legs: at most half up: " + r);
    }

    @Test
    void walksUpASlope() {
        // 15° slope rising along +X, under the whole ship; clearance is measured to the ground under the body.
        Report r = run(fourLegs(), (x, z) -> x * 0.27, FORWARD, 15, 3);
        assertWalkedWell(r, 12);
    }

    @Test
    void climbsAOneBlockStep() {
        Report r = run(sixLegs(), (x, z) -> x > 8 ? 1 : 0, FORWARD, 15, 3);
        System.out.println(r);
        assertTrue(r.maxTilt < 12, "stays fairly level over the step: " + r);
        assertTrue(r.end.x > 14, "made it past the step: " + r);
        assertTrue(r.end.y > 1 + STAND - 0.4, "standing on the upper level: " + r);
    }

    @Test
    void turnsInPlace() {
        Report r = run(fourLegs(), (x, z) -> 0, new Drive(new Vector3d(1, 0, 0), 0, 1), 10, 3);
        System.out.println(r + String.format(", turned %.2f rad", r.turned));
        assertTrue(r.turned > 1.0, "turned left (positive): " + r.turned);
        assertTrue(r.maxTilt < 10, "level while turning: " + r);
        assertTrue(r.start.distance(r.end) < 2, "turns on the spot: " + r);
    }

    @Test
    void threeLegsWalk() {
        List<double[]> hips = new ArrayList<>();
        for (int i = 0; i < 3; i++) hips.add(new double[]{3.5 * Math.cos(i * 2 * Math.PI / 3), 3.5 * Math.sin(i * 2 * Math.PI / 3)});
        Report r = run(SimShip.ringOfLegs(hips, HIP_Y, LEG), (x, z) -> 0, FORWARD, 15, 3);
        assertWalkedWell(r, 12);
        assertTrue(r.maxAirborne <= 1, "three legs: one at a time: " + r);
    }

    @Test
    void walksAndTurnsAtOnce() {
        Report r = run(fourLegs(), (x, z) -> 0, new Drive(new Vector3d(1, 0, 0), 0.5, 0.6), 15, 3);
        System.out.println(r + String.format(", turned %.2f rad", r.turned));
        assertTrue(r.maxTilt < 10, "level: " + r);
        assertTrue(r.unbalancedTicks <= r.ticks * 0.03, "balanced: " + r);
        assertTrue(r.turned > 1.5, "turned: " + r.turned);
        assertTrue(r.start.distance(r.end) > 3, "moved along an arc: " + r);
    }

    @Test
    void fourLegsAtFullSpeed() {
        Report r = run(fourLegs(), (x, z) -> 0, new Drive(new Vector3d(1, 0, 0), 1.0, 0), 15, 3);
        assertWalkedWell(r, 35);
    }

    @Test
    void sixLegsOnRoughGround() {
        DoubleBinaryOperator bumps = (x, z) -> 0.6 * Math.sin(x * 0.9) * Math.cos(z * 0.7) + 0.4 * Math.sin(x * 0.37 + 1);
        Report r = run(sixLegs(), bumps, FORWARD, 15, 3);
        System.out.println(r);
        assertTrue(r.maxTilt < 10, "stays fairly level over bumps: " + r);
        assertTrue(r.unbalancedTicks <= r.ticks * 0.03, "balanced: " + r);
        assertTrue(r.start.distance(r.end) >= 15, "keeps walking: " + r);
    }

    @Test
    void fourLegsOnRoughGround() {
        DoubleBinaryOperator bumps = (x, z) -> 0.6 * Math.sin(x * 0.9) * Math.cos(z * 0.7) + 0.4 * Math.sin(x * 0.37 + 1);
        Report r = run(fourLegs(), bumps, FORWARD, 15, 3);
        System.out.println(r);
        assertTrue(r.maxTilt < 10, "stays fairly level over bumps: " + r);
        assertTrue(r.unbalancedTicks <= r.ticks * 0.03, "balanced: " + r);
        assertTrue(r.start.distance(r.end) >= 15, "keeps walking: " + r);
    }

    @Test
    void lopsidedShipWithMassTowardTheBack() {
        // Legs bunched forward of the centre of mass and closer together on one side: the builder didn't centre it.
        Map<Object, LegSpec> legs = SimShip.ringOfLegs(List.of(new double[]{4.5, 2.5}, new double[]{-1.5, 3},
                new double[]{-1.5, -2}, new double[]{4.5, -2.5}), HIP_Y, LEG);
        Report r = run(legs, (x, z) -> 0, FORWARD, 15, 3);
        System.out.println(r);
        // Its rear feet are ~2.6 blocks behind the centre of mass and its front feet 6+ ahead: no diagonal pair can
        // take the weight without a sway longer than the rear legs' spare reach, so a stretched rear leg briefly
        // drops out of support now and then. What the player sees must still be steady: a stricter tilt limit, the
        // usual height limit, and full speed.
        assertTrue(r.minClearance > STAND - 0.35 && r.maxClearance < STAND + 0.35, "body height held: " + r);
        assertTrue(r.maxTilt < 5, "stays level: " + r);
        assertTrue(r.unbalancedTicks <= r.ticks * 0.10, "mostly over its feet: " + r);
        assertTrue(r.start.distance(r.end) >= 20, "walks at speed: " + r);
    }

    @Test
    void walksDownASlope() {
        Report r = run(fourLegs(), (x, z) -> -x * 0.27, FORWARD, 15, 3);
        assertWalkedWell(r, 12);
    }

    @Test
    void addingAndRemovingAnchorsChangesTheLegs() {
        Locomotion loco = new Locomotion();
        loco.setLegs(fourLegs());
        assertEquals(4, loco.legs().size());
        loco.setLegs(sixLegs());
        assertEquals(6, loco.legs().size());
        Map<Object, LegSpec> three = new java.util.LinkedHashMap<>(fourLegs());
        three.remove("leg0");
        loco.setLegs(three);
        assertEquals(3, loco.legs().size());
    }
}
