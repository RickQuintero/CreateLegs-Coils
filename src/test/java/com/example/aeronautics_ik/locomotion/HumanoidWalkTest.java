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
        legs.put("left", LegSpec.humanoid(new Vector3d(0, hipY, hipSpacing / 2), forward, LEG));
        legs.put("right", LegSpec.humanoid(new Vector3d(0, hipY, -hipSpacing / 2), forward, LEG));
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

    /**
     * Sable reports a velocity spike on the tick a ship is assembled. A leg touching the ground for the first time then
     * must still grab it under its hip, not where that spike says the hip is heading (which planted a foot under the
     * other hip, crossing the legs, and left it there).
     */
    @Test
    void feetLandUnderTheirHipsDespiteAnAssemblySpike() {
        SimShip body = new SimShip(80, 2, 4, 3);
        Map<Object, LegSpec> legs = biped(-2, 2);
        body.pos.set(0, LEG * LocomotionTuning.HUMANOID_STAND_HEIGHT + 2, 0);
        body.ground = (x, z) -> 0;
        Terrain terrain = SimShip.heightmap(body.ground);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        body.vel.set(0, 0, 30);   // the spike: one tick of nonsense speed sideways (toward the right hip)
        loco.tick(body.state(), terrain, 0.05);
        body.vel.zero();
        for (int t = 0; t < 80; t++) {   // 4 s standing
            loco.tick(body.state(), terrain, 0.05);
            for (int s = 0; s < 2; s++) body.step(loco.forces(body.state(), 0.025), 0.025);
        }
        for (Leg leg : loco.legs()) {
            Vector3d hip = FootPlanner.hip(leg.spec, body.state());
            Vector3d foot = leg.foot(body.state().up());
            double off = new Vector3d(foot).sub(hip).mul(1, 0, 1).length();
            System.out.println("humanoid foot " + leg.key + " " + String.format("%.2f", off) + " blocks from under its hip");
            assertTrue(off < 0.5, leg.key + " foot under its hip, not crossed: " + off + " off");
        }
    }

    /** A humanoid foot knocked out from under its hip steps back instead of staying there. */
    @Test
    void displacedFootStepsBackUnderItsHip() {
        SimShip body = new SimShip(80, 2, 4, 3);
        Map<Object, LegSpec> legs = biped(-2, 2);
        body.pos.set(0, LEG * LocomotionTuning.HUMANOID_STAND_HEIGHT + 2, 0);
        body.ground = (x, z) -> 0;
        Terrain terrain = SimShip.heightmap(body.ground);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        for (int t = 0; t < 40; t++) {
            loco.tick(body.state(), terrain, 0.05);
            for (int s = 0; s < 2; s++) body.step(loco.forces(body.state(), 0.025), 0.025);
        }
        Leg left = loco.legs().stream().filter(l -> l.key.equals("left")).findFirst().orElseThrow();
        left.planted.add(0, 0, -1.4);   // shoved 1.4 blocks toward the other foot (half a leg's old tolerance)
        for (int t = 0; t < 80; t++) {
            loco.tick(body.state(), terrain, 0.05);
            for (int s = 0; s < 2; s++) body.step(loco.forces(body.state(), 0.025), 0.025);
        }
        Vector3d hip = FootPlanner.hip(left.spec, body.state());
        double off = new Vector3d(left.foot(body.state().up())).sub(hip).mul(1, 0, 1).length();
        System.out.println("humanoid displaced foot ends " + String.format("%.2f", off) + " blocks from under its hip");
        assertTrue(off < 0.5, "stepped back under its hip: " + off + " off");
    }

    @Test
    void insectLegsKeepTheirProportions() {
        LegSpec insect = new LegSpec(new Vector3d(), new Vector3d(1, 0, 0), 4);
        assertEquals(4 * LocomotionTuning.HOME_RADIUS, insect.homeRadius(), 1e-12);
        assertEquals(4 * LocomotionTuning.STAND_HEIGHT, insect.standHeight(), 1e-12);
    }
}
