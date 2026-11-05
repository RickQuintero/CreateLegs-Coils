package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Unit tests for the pieces: knee solve, support polygon, foot planner, gait rule. */
class LocomotionPartsTest {

    // ── LegKinematics ────────────────────────────────────────────────────────

    @Test
    void kneeKeepsBoneLengthsAndBendsTowardThePole() {
        Vector3d hip = new Vector3d(0, 3, 0), foot = new Vector3d(2, 0, 0), pole = new Vector3d(0, 1, 0);
        Vector3d knee = LegKinematics.knee(hip, foot, 2, 2, pole);
        assertEquals(2, knee.distance(hip), 1e-6);
        assertEquals(2, knee.distance(foot), 1e-6);
        // Knee is on the pole's side of the hip→foot line.
        Vector3d mid = new Vector3d(hip).add(foot).mul(0.5);
        assertTrue(new Vector3d(knee).sub(mid).dot(pole) > 0, "knee should bend toward the pole");
    }

    @Test
    void kneeNeverFlipsWhileTheFootMovesSmoothly() {
        Vector3d hip = new Vector3d(0, 3, 0), pole = new Vector3d(0.5, 1, 0).normalize();
        Vector3d prev = null;
        for (double x = -1.5; x <= 2.5; x += 0.05) {
            Vector3d knee = LegKinematics.knee(hip, new Vector3d(x, 0, 0.3), 2, 2, pole);
            if (prev != null) assertTrue(knee.distance(prev) < 0.3, "knee jumped at x=" + x);
            prev = knee;
        }
    }

    @Test
    void unreachableFootStraightensTheLegToward() {
        Vector3d hip = new Vector3d(0, 0, 0), foot = new Vector3d(0, -10, 0);
        Vector3d knee = LegKinematics.knee(hip, foot, 2, 2, new Vector3d(1, 0, 0));
        assertEquals(2, knee.distance(hip), 1e-6);
        assertTrue(knee.y < -1.9, "a fully stretched leg points at the target");
    }

    // ── SupportPolygon ───────────────────────────────────────────────────────

    @Test
    void polygonContainsItsCentreAndRespectsTheMargin() {
        List<Vector3d> feet = List.of(new Vector3d(-2, 0, -2), new Vector3d(2, 0, -2), new Vector3d(2, 0, 2), new Vector3d(-2, 0, 2));
        SupportPolygon poly = SupportPolygon.of(feet, new Vector3d(0, 1, 0));
        assertEquals(2, poly.depth(new Vector3d(0, 5, 0)), 1e-9);
        assertTrue(poly.contains(new Vector3d(1.5, 0, 0), 0.4));
        assertFalse(poly.contains(new Vector3d(1.9, 0, 0), 0.4));
        assertFalse(poly.contains(new Vector3d(3, 0, 0), 0));
    }

    @Test
    void twoFeetEncloseNothing() {
        SupportPolygon poly = SupportPolygon.of(List.of(new Vector3d(0, 0, 0), new Vector3d(2, 0, 0)), new Vector3d(0, 1, 0));
        assertFalse(poly.contains(new Vector3d(1, 0, 0), 0));
    }

    // ── FootPlanner ──────────────────────────────────────────────────────────

    @Test
    void footholdOnFlatGroundIsOutFromTheHip() {
        SimShip ship = new SimShip(50, 6, 1, 6);
        ship.pos.set(0, 2.7, 0);
        LegSpec spec = new LegSpec(new Vector3d(3, -0.5, 0), new Vector3d(1, 0, 0), 4);
        Vector3d f = FootPlanner.foothold(spec, ship.state(), SimShip.heightmap((x, z) -> 0));
        assertNotNull(f);
        assertEquals(0, f.y, 1e-9);
        assertEquals(3 + spec.homeRadius(), f.x, 1e-6);
    }

    @Test
    void footholdOverADropPullsInUntilItIsReachable() {
        SimShip ship = new SimShip(50, 6, 1, 6);
        ship.pos.set(0, 2.7, 0);
        LegSpec spec = new LegSpec(new Vector3d(3, -0.5, 0), new Vector3d(1, 0, 0), 4);
        // Cliff right past the hip: ground at 0 under the ship, 4 blocks lower beyond x = 3.5.
        Vector3d f = FootPlanner.foothold(spec, ship.state(), SimShip.heightmap((x, z) -> x > 3.5 ? -4 : 0));
        assertNotNull(f, "should find footing closer to the body");
        assertEquals(0, f.y, 1e-9);
        assertTrue(f.distance(FootPlanner.hip(spec, ship.state())) <= spec.maxReach());
    }

    @Test
    void noFootholdInTheAir() {
        SimShip ship = new SimShip(50, 6, 1, 6);
        ship.pos.set(0, 40, 0);
        LegSpec spec = new LegSpec(new Vector3d(3, -0.5, 0), new Vector3d(1, 0, 0), 4);
        assertNull(FootPlanner.foothold(spec, ship.state(), SimShip.heightmap((x, z) -> 0)));
    }

    @Test
    void footholdTurnsWithTheShip() {
        SimShip ship = new SimShip(50, 6, 1, 6);
        ship.pos.set(0, 2.7, 0);
        ship.rot.rotationY(Math.toRadians(90));
        LegSpec spec = new LegSpec(new Vector3d(3, -0.5, 0), new Vector3d(1, 0, 0), 4);
        Vector3d f = FootPlanner.foothold(spec, ship.state(), SimShip.heightmap((x, z) -> 0));
        assertNotNull(f);
        assertEquals(0, f.x, 1e-6);
        assertTrue(f.z < -3, "local +X maps to world -Z after a 90° turn");
    }

    // ── GaitScheduler ────────────────────────────────────────────────────────

    @Test
    void fourLegsStepInDiagonalPairs() {
        SimShip ship = new SimShip(50, 6, 1, 6);
        ship.pos.set(0, 2.7, 0);
        List<Leg> legs = new ArrayList<>();
        double[][] corners = {{3, 3}, {-3, 3}, {-3, -3}, {3, -3}};
        for (double[] c : corners) {
            Leg leg = new Leg(c, new LegSpec(new Vector3d(c[0], -0.5, c[1]), new Vector3d(c[0], 0, c[1]), 4));
            leg.foothold = FootPlanner.foothold(leg.spec, ship.state(), SimShip.heightmap((x, z) -> 0));
            leg.planted = new Vector3d(leg.foothold);
            legs.add(leg);
        }
        legs.get(0).planted.add(-1.2 * legs.get(0).spec.stepTrigger(), 0, 0);   // one foot has drifted behind
        List<Leg> chosen = GaitScheduler.plan(legs, ship.state(), List.of()).lift();
        assertEquals(List.of(legs.get(0), legs.get(2)), chosen.stream().sorted(java.util.Comparator.comparingInt(legs::indexOf)).toList(),
                "it lifts with its diagonal partner, standing on the other diagonal");
    }

    @Test
    void threeLegsStepOneAtATime() {
        SimShip ship = new SimShip(50, 6, 1, 6);
        ship.pos.set(0, 2.7, 0);
        List<Leg> legs = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            double a = i * 2 * Math.PI / 3;
            Vector3d hip = new Vector3d(3 * Math.cos(a), -0.5, 3 * Math.sin(a));
            Leg leg = new Leg(i, new LegSpec(hip, new Vector3d(hip.x, 0, hip.z), 4));
            leg.foothold = FootPlanner.foothold(leg.spec, ship.state(), SimShip.heightmap((x, z) -> 0));
            leg.planted = new Vector3d(leg.foothold).add(-1.2 * leg.spec.stepTrigger(), 0, 0);
            legs.add(leg);
        }
        GaitScheduler.Plan plan = GaitScheduler.plan(legs, ship.state(), List.of());
        assertTrue(plan.lift().size() <= 1, "a tripod can't lift two legs");
    }

    @Test
    void aLegStaysDownIfLiftingItWouldTipTheShip() {
        SimShip ship = new SimShip(50, 6, 1, 6);
        ship.pos.set(2.5, 2.7, 2.5);   // centre of mass far over one corner
        List<Leg> legs = new ArrayList<>();
        double[][] corners = {{3, 3}, {-3, 3}, {-3, -3}, {3, -3}};
        for (double[] c : corners) {
            Leg leg = new Leg(c, new LegSpec(new Vector3d(c[0] - 2.5, -0.5, c[1] - 2.5), new Vector3d(c[0], 0, c[1]), 4));
            leg.planted = new Vector3d(c[0] + Math.signum(c[0]) * 1.8, 0, c[1] + Math.signum(c[1]) * 1.8);
            leg.foothold = new Vector3d(leg.planted).add(2, 0, 0);
            legs.add(leg);
        }
        for (Leg leg : GaitScheduler.plan(legs, ship.state(), List.of()).lift()) {
            assertNotEquals(corners[0], leg.key, "the corner under the centre of mass must stay planted");
        }
    }
}
