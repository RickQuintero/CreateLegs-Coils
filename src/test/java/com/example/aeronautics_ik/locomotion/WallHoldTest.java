package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Stage 1 of climbing: a ship already on a surface stays there, under real gravity, with the surface as its floor. */
class WallHoldTest {

    private static final double DT = 1 / 60.0;
    private static final Map<Object, LegSpec> LEGS = SimShip.ringOfLegs(
            List.of(new double[]{3, 3}, new double[]{-3, 3}, new double[]{3, -3}, new double[]{-3, -3}), 0, 6);

    /** A flat surface through the origin facing {@code normal}. */
    private static Terrain plane(Vector3dc normal) {
        return (from, to) -> {
            double a = from.dot(normal), b = to.dot(normal);
            if (a < 0 || b > 0) return null;
            return new Vector3d(from).lerp(to, a / (a - b));
        };
    }

    /** Ship with its own up along {@code normal}, standing on the surface at the height its legs like. */
    private static SimShip onSurface(Vector3dc normal) {
        SimShip ship = new SimShip(2000, 8, 2, 8);
        ship.rot.rotationTo(new Vector3d(0, 1, 0), new Vector3d(normal));
        ship.pos.set(normal).mul(LEGS.values().iterator().next().standHeight());
        return ship;
    }

    private static void run(SimShip ship, Locomotion loco, Terrain terrain, double seconds) {
        for (int i = 0; i < seconds / DT; i++) {
            if (i % 3 == 0) loco.tick(ship.tickState(), terrain, 0.05);
            ship.step(loco.forces(ship.state(), DT), DT);
        }
    }

    private static void assertHolds(Vector3d normal) {
        SimShip ship = onSurface(normal);
        Vector3d start = new Vector3d(ship.pos);
        Locomotion loco = new Locomotion();
        loco.setLegs(LEGS);
        loco.setClimbUp(normal);
        run(ship, loco, plane(normal), 20);
        Vector3d shipUp = ship.rot.transform(new Vector3d(0, 1, 0));
        double tilt = Math.toDegrees(shipUp.angle(normal));
        assertTrue(ship.pos.distance(start) < 0.5, "moved " + ship.pos.distance(start) + " blocks");
        assertTrue(tilt < 3, "tilted " + tilt + " degrees off the surface");
        assertTrue(loco.legs().stream().allMatch(l -> l.planted != null), "a foot let go");
    }

    @Test
    void holdsOnAWall() {
        assertHolds(new Vector3d(-1, 0, 0));
    }

    @Test
    void holdsOnASlantedWall() {
        assertHolds(new Vector3d(-1, -0.4, 0.3).normalize());
    }

    @Test
    void holdsOnACeiling() {
        assertHolds(new Vector3d(0, -1, 0));
    }

    /** Real Sable moved a test ship up a wall at a steady 0.13 blocks/s, with the physics velocity reading zero. */
    @Test
    void stopsTheCreepTheVelocityDoesNotShow() {
        Vector3d normal = new Vector3d(-1, 0, 0);
        SimShip ship = onSurface(normal);
        ship.unseenDrift.set(0, 0.13, 0);
        Vector3d start = new Vector3d(ship.pos);
        Locomotion loco = new Locomotion();
        loco.setLegs(LEGS);
        loco.setClimbUp(normal);
        run(ship, loco, plane(normal), 30);
        double creep = new Vector3d(ship.vel).add(ship.unseenDrift).length();
        assertTrue(creep < 0.01, "still creeping at " + creep);
        assertTrue(ship.pos.distance(start) < 0.5, "crept " + ship.pos.distance(start) + " blocks");
    }

    @Test
    void aVelocitySpikeTeachesTheHoldNothing() {
        Vector3d normal = new Vector3d(-1, 0, 0);
        SimShip ship = onSurface(normal);
        Locomotion loco = new Locomotion();
        loco.setLegs(LEGS);
        loco.setClimbUp(normal);
        ship.vel.set(0, 0, 40);
        loco.tick(ship.tickState(), plane(normal), 0.05);
        assertEquals(0, loco.holdTrimShare(ship.state()));
    }

    @Test
    void lettingGoOfACeilingDropsTheShip() {
        Vector3d normal = new Vector3d(0, -1, 0);
        SimShip ship = onSurface(normal);
        Locomotion loco = new Locomotion();
        loco.setLegs(LEGS);
        loco.setClimbUp(normal);
        run(ship, loco, plane(normal), 2);
        loco.setClimbUp(null);
        run(ship, loco, plane(normal), 3);
        assertTrue(ship.pos.y < -20, "only fell to " + ship.pos.y);
    }

    @Test
    void fallsOffWithoutGrip() {
        Vector3d normal = new Vector3d(-1, 0, 0);
        SimShip ship = onSurface(normal);
        Locomotion loco = new Locomotion();
        loco.setLegs(LEGS);
        run(ship, loco, plane(normal), 3);
        assertTrue(ship.pos.y < -20, "only fell to " + ship.pos.y);
    }

    @Test
    void fallsWhenNoFootHolds() {
        Vector3d normal = new Vector3d(-1, 0, 0);
        SimShip ship = onSurface(normal);
        Locomotion loco = new Locomotion();
        loco.setLegs(LEGS);
        loco.setClimbUp(normal);
        run(ship, loco, (from, to) -> null, 3);
        assertTrue(ship.pos.y < -20, "only fell to " + ship.pos.y);
    }

    @Test
    void walkingOnTheGroundHasNoHold() {
        Vector3d up = new Vector3d(0, 1, 0);
        SimShip ship = onSurface(up);
        Locomotion loco = new Locomotion();
        loco.setLegs(LEGS);
        loco.tick(ship.state(), plane(up), 0.05);
        SupportController.Output out = loco.forces(ship.state(), DT);
        assertEquals(4, out.supporting());
        assertEquals(0, out.hold().length());
    }
}
