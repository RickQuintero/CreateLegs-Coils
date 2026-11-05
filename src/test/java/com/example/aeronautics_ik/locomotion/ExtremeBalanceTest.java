package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stress tests for balance: heavy, long and badly supported ships, run the way Sable runs them (two 0.025 s physics
 * substeps per tick, the body's real per-axis inertia, the hull resting on the ground when the legs can't hold it).
 *
 * The promise isn't that every ship stands: two legs under a long netherite beam can't hold it like a table.
 * It's that nothing runs away: no spinning up, no launching, and the ship settles, on its legs if they can hold
 * it, on its hull if they can't.
 */
class ExtremeBalanceTest {

    private static final double LEG = 4.0;

    static final class Report {
        double maxSpin, maxRise, maxTilt, endSpin, endTilt, walked;
        boolean finite = true;

        @Override public String toString() {
            return String.format("spin ≤ %.2f rad/s (end %.2f), rise ≤ %.2f, tilt ≤ %.1f° (end %.1f°), walked %.1f%s",
                    maxSpin, endSpin, maxRise, maxTilt, endTilt, walked, finite ? "" : ", NaN");
        }
    }

    /** Settles for 3 s, then runs {@code drive} for {@code seconds}; the last second is "the end". */
    private static Report run(String name, SimShip ship, Map<Object, LegSpec> legs, Drive drive, double seconds) {
        double hipY = -ship.half.y;
        double stand = LEG * LocomotionTuning.STAND_HEIGHT - hipY;
        ship.pos.set(0, stand, 0);
        ship.ground = (x, z) -> 0;
        if (ship.angVel.lengthSquared() == 0) ship.angVel.set(0.5, 0.1, -0.4);   // shoved at the start: nothing real starts perfectly still
        Terrain terrain = SimShip.heightmap(ship.ground);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        Report r = new Report();
        Vector3d start = null;
        int settle = 60, ticks = settle + (int) Math.round(seconds * 20);
        for (int t = 0; t < ticks; t++) {
            loco.setDrive(t >= settle ? drive : Drive.NONE);
            if (t == settle) start = new Vector3d(ship.pos);
            loco.tick(ship.state(), terrain, 0.05);
            for (int s = 0; s < 2; s++) ship.step(loco.forces(ship.state(), 0.025), 0.025);
            if (!Double.isFinite(ship.pos.y) || !Double.isFinite(ship.angVel.x)) { r.finite = false; break; }
            double spin = ship.angVel.length();
            r.maxSpin = Math.max(r.maxSpin, spin);
            r.maxRise = Math.max(r.maxRise, ship.pos.y - stand);
            r.maxTilt = Math.max(r.maxTilt, ship.tiltDegrees());
            if (t >= ticks - 20) {
                r.endSpin = Math.max(r.endSpin, spin);
                r.endTilt = Math.max(r.endTilt, ship.tiltDegrees());
            }
        }
        if (start != null) r.walked = new Vector3d(ship.pos).sub(start).mul(1, 0, 1).length();
        System.out.println(name + ": " + r);
        return r;
    }

    private static Map<Object, LegSpec> legs(double hipY, double[]... hips) {
        return SimShip.ringOfLegs(List.of(hips), hipY, LEG);
    }

    private static final Drive FORWARD = new Drive(new Vector3d(1, 0, 0), 0.5, 0);

    /** Never runs away: bounded spin, never launched, and at rest by the end. */
    private static void assertNoRunaway(Report r) {
        assertTrue(r.finite, "numbers stay finite: " + r);
        assertTrue(r.maxSpin < 2.5, "never spins up: " + r);
        assertTrue(r.maxRise < 1.0, "never launched upward: " + r);
        assertTrue(r.endSpin < 0.3, "comes to rest: " + r);
    }

    @Test
    void a_fourLegsBalancedBody() {
        SimShip ship = new SimShip(60, 6, 1, 6);
        Report r = run("A 4 legs balanced", ship, legs(-0.5, new double[]{3, 3}, new double[]{-3, 3}, new double[]{-3, -3}, new double[]{3, -3}), FORWARD, 12);
        assertNoRunaway(r);
        assertTrue(r.maxTilt < 5, "level: " + r);
        assertTrue(r.walked > 10, "walks: " + r);
    }

    @Test
    void b_fourLegsHeavyLongBody() {
        // Over twice as long as its stance and ten times heavier: the legs carry a beam overhanging them both ways.
        SimShip ship = new SimShip(600, 14, 2, 6);
        Report r = run("B 4 legs heavy long", ship, legs(-1, new double[]{3, 3}, new double[]{-3, 3}, new double[]{-3, -3}, new double[]{3, -3}), FORWARD, 12);
        assertNoRunaway(r);
        assertTrue(r.maxTilt < 8, "level: " + r);
        assertTrue(r.walked > 8, "walks: " + r);
    }

    @Test
    void c_twoLegsHeavyBody() {
        SimShip ship = new SimShip(600, 6, 1, 6);
        Report r = run("C 2 legs heavy", ship, legs(-0.5, new double[]{3, 0}, new double[]{-3, 0}), FORWARD, 12);
        assertNoRunaway(r);
    }

    @Test
    void d_twoLegsLongNetheriteBeamAlongTheLegs() {
        // 21 × 1 × 3 netherite: legs under the middle along the beam, so it can only roll off the line between them.
        SimShip ship = new SimShip(21 * 3 * 50, 21, 1, 3);
        Report r = run("D 2 legs, beam along", ship, legs(-0.5, new double[]{3, 0}, new double[]{-3, 0}), FORWARD, 12);
        assertNoRunaway(r);
    }

    @Test
    void d_twoLegsLongNetheriteBeamAcrossTheLegs() {
        // The same beam with the legs side by side under its middle: it can only pitch, about its heaviest axis.
        SimShip ship = new SimShip(21 * 3 * 50, 21, 1, 3);
        Report r = run("D 2 legs, beam across", ship, legs(-0.5, new double[]{0, 1.5}, new double[]{0, -1.5}), FORWARD, 12);
        assertNoRunaway(r);
    }

    @Test
    void d_twoLegsAtOneEndOfTheBeam() {
        // Both legs near one end: the centre of mass is far outside anything they can hold. It should tip onto
        // its hull and stay there, not fight it.
        SimShip ship = new SimShip(21 * 3 * 50, 21, 1, 3);
        Report r = run("D 2 legs at one end", ship, legs(-0.5, new double[]{9, 0}, new double[]{5, 0}), Drive.NONE, 12);
        assertNoRunaway(r);
    }

    @Test
    void recoversFromAKnockAndWalksOn() {
        SimShip ship = new SimShip(60, 6, 1, 6);
        Map<Object, LegSpec> legs = legs(-0.5, new double[]{3, 3}, new double[]{-3, 3}, new double[]{-3, -3}, new double[]{3, -3});
        ship.angVel.set(1.2, 0, 0.6);   // a hard shove before it settles
        Report r = run("knock", ship, legs, FORWARD, 12);
        assertNoRunaway(r);
        assertTrue(r.endTilt < 4, "level again: " + r);
        assertTrue(r.walked > 8, "still walks: " + r);
    }
}
