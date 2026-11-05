package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Humanoid legs (Humanoid Brain Controller) on the unchanged locomotion: the same planner, gait and balance as
 * insect legs, with only the proportions changed (feet under the hips, standing tall). Run the way Sable runs it
 * (two 0.025 s substeps per tick).
 */
class HumanoidWalkTest {

    private static final double LEG = 4.0;

    private static Map<Object, LegSpec> biped(double hipY, double hipSpacing) {
        Map<Object, LegSpec> legs = new LinkedHashMap<>();
        Vector3d forward = new Vector3d(1, 0, 0);
        legs.put("left", new LegSpec(new Vector3d(0, hipY, hipSpacing / 2), forward, LEG,
                LocomotionTuning.HUMANOID_HOME_RADIUS, LocomotionTuning.HUMANOID_STAND_HEIGHT));
        legs.put("right", new LegSpec(new Vector3d(0, hipY, -hipSpacing / 2), forward, LEG,
                LocomotionTuning.HUMANOID_HOME_RADIUS, LocomotionTuning.HUMANOID_STAND_HEIGHT));
        return legs;
    }

    private record Result(double maxSpin, double maxTilt, double endTilt, double maxRise, double walked, double endHeight, boolean finite) {}

    private static Result run(SimShip ship, Map<Object, LegSpec> legs, Drive drive, double seconds) {
        double hipY = legs.values().iterator().next().hipLocal().y();
        double stand = LEG * LocomotionTuning.HUMANOID_STAND_HEIGHT - hipY;
        ship.pos.set(0, stand, 0);
        ship.ground = (x, z) -> 0;
        ship.angVel.set(0.3, 0.05, -0.25);   // a shove at the start
        Terrain terrain = SimShip.heightmap(ship.ground);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        double maxSpin = 0, maxTilt = 0, endTilt = 0, maxRise = 0;
        boolean finite = true;
        Vector3d start = null;
        int settle = 60, ticks = settle + (int) Math.round(seconds * 20);
        for (int t = 0; t < ticks; t++) {
            loco.setDrive(t >= settle ? drive : Drive.NONE);
            if (t == settle) start = new Vector3d(ship.pos);
            loco.tick(ship.state(), terrain, 0.05);
            for (int s = 0; s < 2; s++) ship.step(loco.forces(ship.state(), 0.025), 0.025);
            if (!Double.isFinite(ship.pos.y) || !Double.isFinite(ship.angVel.x)) { finite = false; break; }
            maxSpin = Math.max(maxSpin, ship.angVel.length());
            maxTilt = Math.max(maxTilt, ship.tiltDegrees());
            maxRise = Math.max(maxRise, ship.pos.y - stand);
            if (t >= ticks - 20) endTilt = Math.max(endTilt, ship.tiltDegrees());
        }
        double walked = start == null ? 0 : new Vector3d(ship.pos).sub(start).mul(1, 0, 1).length();
        Result r = new Result(maxSpin, maxTilt, endTilt, maxRise, walked, ship.pos.y + hipY, finite);
        System.out.println("humanoid: " + r);
        return r;
    }

    @Test
    void standsUprightAtItsHeight() {
        SimShip body = new SimShip(80, 2, 4, 3);   // a torso: taller than it is wide, weight above the hips
        Result r = run(body, biped(-2, 1.5), Drive.NONE, 8);
        assertTrue(r.finite());
        assertTrue(r.maxSpin() < 2.5, "no spin-up: " + r);
        assertTrue(r.maxRise() < 1, "not launched: " + r);
        assertTrue(r.endTilt() < 4, "upright: " + r);
        assertEquals(LEG * LocomotionTuning.HUMANOID_STAND_HEIGHT, r.endHeight(), 0.6, "hips at standing height: " + r);
    }

    @Test
    void walksForwardUpright() {
        SimShip body = new SimShip(80, 2, 4, 3);
        Result r = run(body, biped(-2, 1.5), new Drive(new Vector3d(1, 0, 0), 0.5, 0), 12);
        assertTrue(r.finite());
        assertTrue(r.maxSpin() < 2.5, "no spin-up: " + r);
        assertTrue(r.maxRise() < 1, "not launched: " + r);
        assertTrue(r.endTilt() < 10, "stays upright: " + r);
        assertTrue(r.walked() > 4, "walks: " + r);
    }

    @Test
    void insectLegsKeepTheirProportions() {
        LegSpec insect = new LegSpec(new Vector3d(), new Vector3d(1, 0, 0), 4);
        assertEquals(4 * LocomotionTuning.HOME_RADIUS, insect.homeRadius(), 1e-12);
        assertEquals(4 * LocomotionTuning.STAND_HEIGHT, insect.standHeight(), 1e-12);
    }
}
