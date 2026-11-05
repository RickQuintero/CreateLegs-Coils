package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sitting (Locomotion Core, redstone from below): the ship lowers itself on its legs until the hull is just above the
 * ground, stays level and still, then stands back up, for insect and humanoid legs alike. Plus the 5-second hold.
 */
class SittingTest {

    /** Hull bottom height (world) of a sim ship: its box's lowest point. */
    private static double hullBottom(SimShip ship) {
        return ship.pos.y - ship.half.y;
    }

    private record Run(double standHull, double sitHull, double backHull, double maxTilt, double sitDrift, boolean finite) {}

    /** Stands 3 s, sits for {@code sitSeconds} (while told to walk), stands again for 5 s. Hull heights above ground 0. */
    private static Run run(SimShip ship, Map<Object, LegSpec> legs, double standHeight, double sitSeconds) {
        double hipY = legs.values().iterator().next().hipLocal().y();
        ship.pos.set(0, standHeight - hipY, 0);
        ship.ground = (x, z) -> 0;
        Terrain terrain = SimShip.heightmap(ship.ground);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        Drive walk = new Drive(new Vector3d(1, 0, 0), 1.0, 0);
        int stand = 60, sit = (int) (sitSeconds * 20), back = 100;
        double standHull = 0, sitHull = 0, maxTilt = 0;
        Vector3d sitStart = null;
        double sitDrift = 0;
        boolean finite = true;
        for (int t = 0; t < stand + sit + back; t++) {
            boolean sitting = t >= stand && t < stand + sit;
            loco.setLegs(legs);
            loco.setSitting(sitting, hullBottom(ship));
            loco.setDrive(sitting ? walk : Drive.NONE);   // told to walk while sitting: it must not
            loco.tick(ship.state(), terrain, 0.05);
            for (int s = 0; s < 2; s++) ship.step(loco.forces(ship.state(), 0.025), 0.025);
            if (!Double.isFinite(ship.pos.y)) { finite = false; break; }
            maxTilt = Math.max(maxTilt, ship.tiltDegrees());
            if (t == stand - 1) standHull = hullBottom(ship);
            if (t == stand + 20) sitStart = new Vector3d(ship.pos);
            if (t == stand + sit - 1) {
                sitHull = hullBottom(ship);
                sitDrift = new Vector3d(ship.pos).sub(sitStart).mul(1, 0, 1).length();
            }
        }
        Run r = new Run(standHull, sitHull, hullBottom(ship), maxTilt, sitDrift, finite);
        System.out.println("sitting: " + r);
        return r;
    }

    @Test
    void insectShipSitsDownAndStandsBackUp() {
        SimShip ship = new SimShip(60, 6, 1, 6);
        double leg = 6;
        Map<Object, LegSpec> legs = SimShip.ringOfLegs(List.of(new double[]{3, 3}, new double[]{-3, 3}, new double[]{-3, -3}, new double[]{3, -3}), -0.5, leg);
        Run r = run(ship, legs, leg * LocomotionTuning.STAND_HEIGHT, 6);
        assertTrue(r.finite());
        assertTrue(r.standHull() > 2.5, "standing high: " + r);
        // Hull lowest point just above the ground: within reach of a jump (top of the lowest block < 1.25).
        assertEquals(LocomotionTuning.SIT_CLEARANCE, r.sitHull(), 0.25, "sits with the hull just off the ground: " + r);
        assertTrue(r.sitDrift() < 0.3, "doesn't walk while sitting: " + r);
        assertTrue(r.maxTilt() < 5, "stays level: " + r);
        assertEquals(r.standHull(), r.backHull(), 0.3, "stands back up to its height: " + r);
    }

    @Test
    void humanoidRobotSitsDownAndStandsBackUp() {
        SimShip body = new SimShip(80, 2, 4, 3);
        double leg = 4;
        Map<Object, LegSpec> legs = new LinkedHashMap<>();
        for (int s = -1; s <= 1; s += 2) {
            legs.put(s, LegSpec.humanoid(new Vector3d(0, -2, s * 0.75), new Vector3d(1, 0, 0), leg));
        }
        Run r = run(body, legs, leg * LocomotionTuning.HUMANOID_STAND_HEIGHT, 6);
        assertTrue(r.finite());
        // The hips are at the hull's bottom, so it sits as low as its legs fold: 12% of the leg length.
        double lowest = LocomotionTuning.SIT_MIN_SHARE * leg;
        assertEquals(Math.max(lowest, LocomotionTuning.SIT_CLEARANCE + 0.0), r.sitHull() + 0.0, 0.3, "crouched low: " + r);
        assertTrue(r.sitHull() < r.standHull() - 2, "much lower than standing: " + r);
        assertTrue(r.maxTilt() < 6, "stays upright: " + r);
        assertEquals(r.standHull(), r.backHull(), 0.3, "stands back up: " + r);
    }

    @Test
    void sitHoldsFiveSecondsAfterTheSignalAndRestartsWhenItReturns() {
        SitTimer timer = new SitTimer();
        assertFalse(timer.update(false, 0), "nothing yet");
        assertTrue(timer.update(true, 10), "signal on: sit");
        assertTrue(timer.update(false, 11), "just released: still sitting");
        assertTrue(timer.update(false, 10 + LocomotionTuning.SIT_HOLD_TICKS - 1), "4.95 s later: still sitting");
        assertFalse(timer.update(false, 10 + LocomotionTuning.SIT_HOLD_TICKS), "5 s later: stand");
        assertTrue(timer.update(true, 200), "signal again");
        assertTrue(timer.update(false, 250), "released at 200: still sitting at 250");
        assertTrue(timer.update(true, 290), "reapplied: the hold restarts");
        assertTrue(timer.update(false, 290 + LocomotionTuning.SIT_HOLD_TICKS - 1), "held from 290, not 200");
        assertFalse(timer.update(false, 290 + LocomotionTuning.SIT_HOLD_TICKS), "then stands");
    }
}
