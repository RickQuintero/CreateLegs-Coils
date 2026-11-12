package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ships with Grip feet walking from one surface to another, in a world of boxes. */
class ClimbingTest {

    private static final double DT = 1 / 60.0;
    private static final double BIG = 1000;
    private static final Drive EAST = new Drive(new Vector3d(1, 0, 0), 0.5, 0);

    /** Solid boxes; rays report the face they hit, like blocks. */
    private static final class Boxes implements Terrain {
        final List<double[]> boxes = new ArrayList<>();

        Boxes box(double x0, double y0, double z0, double x1, double y1, double z1) {
            boxes.add(new double[]{x0, y0, z0, x1, y1, z1});
            return this;
        }

        private boolean inside(Vector3dc p) {
            for (double[] b : boxes)
                if (p.x() > b[0] && p.x() < b[3] && p.y() > b[1] && p.y() < b[4] && p.z() > b[2] && p.z() < b[5]) return true;
            return false;
        }

        @Override
        public Vector3d raycast(Vector3dc from, Vector3dc to) {
            Hit hit = surface(from, to);
            return hit == null ? null : hit.point();
        }

        @Override
        public Hit surface(Vector3dc from, Vector3dc to) {
            if (inside(from)) return null;
            double[] a = {from.x(), from.y(), from.z()}, d = {to.x() - a[0], to.y() - a[1], to.z() - a[2]};
            double best = 2;
            Vector3d normal = null;
            for (double[] b : boxes) {
                double t0 = 0, t1 = 1;
                int axis = -1;
                boolean miss = false;
                for (int i = 0; i < 3 && !miss; i++) {
                    if (Math.abs(d[i]) < 1e-12) {
                        miss = a[i] <= b[i] || a[i] >= b[i + 3];
                        continue;
                    }
                    double n = (b[i] - a[i]) / d[i], f = (b[i + 3] - a[i]) / d[i];
                    if (n > f) { double s = n; n = f; f = s; }
                    if (n > t0) { t0 = n; axis = i; }
                    t1 = Math.min(t1, f);
                    miss = t0 > t1;
                }
                if (miss || axis < 0 || t0 >= best) continue;
                best = t0;
                normal = new Vector3d();
                normal.setComponent(axis, d[axis] > 0 ? -1 : 1);
            }
            return normal == null ? null : new Hit(new Vector3d(from).lerp(to, best), normal);
        }
    }

    private static Map<Object, LegSpec> legs(boolean grip, int count) {
        Map<Object, LegSpec> legs = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            double a = 2 * Math.PI * (i + 0.5) / count;
            Vector3d out = new Vector3d(Math.cos(a), 0, Math.sin(a));
            legs.put("leg" + i, new LegSpec(new Vector3d(out).mul(3), out, 8).withGrip(grip));
        }
        return legs;
    }

    private record Run(SimShip ship, Locomotion loco) {
        Vector3d shipUp() {
            return ship.rot.transform(new Vector3d(0, 1, 0));
        }

        double onSurface(Vector3dc normal) {
            return loco.legs().stream().filter(l -> l.plantedNormal != null && l.plantedNormal.distance(normal) < 1e-6).count();
        }
    }

    private static Run start(Vector3d at, Map<Object, LegSpec> legs) {
        SimShip ship = new SimShip(2000, 6, 1, 6);
        ship.pos.set(at);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        return new Run(ship, loco);
    }

    private static void walk(Run r, Terrain terrain, Drive drive, double seconds) {
        r.loco.setDrive(drive);
        for (int i = 0; i < seconds / DT; i++) {
            if (i % 3 == 0) r.loco.tick(r.ship.tickState(), terrain, 0.05);
            r.ship.step(r.loco.forces(r.ship.state(), DT), DT);
        }
    }

    private static void walkUntil(Run r, Terrain terrain, Drive drive, double seconds, java.util.function.BooleanSupplier done) {
        for (double t = 0; t < seconds && !done.getAsBoolean(); t += 0.5) walk(r, terrain, drive, 0.5);
    }

    /** A floor, and a cliff to the east of x = 12 standing 40 high. */
    private static Boxes cliff() {
        return new Boxes().box(-BIG, -10, -BIG, BIG, 0, BIG).box(12, -10, -BIG, BIG, 40, BIG);
    }

    @Test
    void walksFromTheGroundOntoAWall() {
        Run r = start(new Vector3d(0, 4.4, 0), legs(true, 6));
        walkUntil(r, cliff(), EAST, 60, () -> r.ship.pos.y > 20);
        Vector3d wall = new Vector3d(-1, 0, 0);
        assertTrue(r.ship.pos.y > 12, "only reached y " + r.ship.pos.y + " at x " + r.ship.pos.x);
        assertEquals(6, r.onSurface(wall), "feet on the wall");
        assertTrue(Math.toDegrees(r.shipUp().angle(wall)) < 10, "body off the wall by " + Math.toDegrees(r.shipUp().angle(wall)));
    }

    @Test
    void keepsClimbingAtLengthAndStopsWhenTold() {
        Run r = start(new Vector3d(0, 4.4, 0), legs(true, 6));
        walkUntil(r, cliff(), EAST, 60, () -> r.ship.pos.y > 20);
        double y = r.ship.pos.y;
        walk(r, cliff(), Drive.NONE, 10);
        double stopped = r.ship.pos.y;
        walk(r, cliff(), Drive.NONE, 10);
        assertTrue(Math.abs(r.ship.pos.y - stopped) < 0.3, "drifted from " + stopped + " to " + r.ship.pos.y);
        assertTrue(r.ship.pos.y > y - 2, "slid down from " + y + " to " + r.ship.pos.y);
    }

    @Test
    void walksOverTheTopOfAWall() {
        Boxes low = new Boxes().box(-BIG, -10, -BIG, BIG, 0, BIG).box(12, -10, -BIG, BIG, 14, BIG);
        Run r = start(new Vector3d(0, 4.4, 0), legs(true, 6));
        walk(r, low, EAST, 120);
        assertTrue(r.ship.pos.x > 16 && r.ship.pos.y > 14, "stuck at " + r.ship.pos);
        assertEquals(6, r.onSurface(new Vector3d(0, 1, 0)), "feet on the top");
        assertTrue(Math.toDegrees(r.shipUp().angle(new Vector3d(0, 1, 0))) < 10, "body not level again");
    }

    @Test
    void walksFromAWallOntoACeiling() {
        Boxes overhang = new Boxes().box(-BIG, -10, -BIG, BIG, 0, BIG).box(12, -10, -BIG, BIG, 40, BIG).box(-BIG, 22, -BIG, BIG, 40, BIG);
        Run r = start(new Vector3d(0, 4.4, 0), legs(true, 6));
        walk(r, overhang, EAST, 120);
        Vector3d down = new Vector3d(0, -1, 0);
        assertEquals(6, r.onSurface(down), "feet on the ceiling, ship at " + r.ship.pos);
        assertTrue(Math.toDegrees(r.shipUp().angle(down)) < 10, "body not under the ceiling");
        assertTrue(r.ship.pos.x < 10, "not walking along the ceiling: at " + r.ship.pos);
    }

    @Test
    void walksFromACeilingRoundItsEdgeAndAcrossTheTop() {
        Boxes roof = new Boxes().box(-BIG, -10, -BIG, BIG, 0, BIG).box(12, -10, -BIG, BIG, 40, BIG).box(-14, 22, -BIG, BIG, 34, BIG);
        Run r = start(new Vector3d(0, 4.4, 0), legs(true, 6));
        walkUntil(r, roof, EAST, 200, () -> r.ship.pos.y > 35 && r.ship.pos.x > -5);
        assertTrue(r.ship.pos.y > 35, "stuck at " + r.ship.pos);
        assertTrue(r.ship.pos.x > -5, "stuck at the edge: " + r.ship.pos);
    }

    @Test
    void walksDownACliff() {
        Boxes ledge = new Boxes().box(-BIG, -10, -BIG, BIG, 0, BIG).box(-BIG, -10, -BIG, 12, 14, BIG);
        Run r = start(new Vector3d(0, 18.4, 0), legs(true, 6));
        walk(r, ledge, EAST, 120);
        assertTrue(r.ship.pos.x > 12 && r.ship.pos.y < 10, "stuck at " + r.ship.pos);
    }

    @Test
    void steersOnAWall() {
        Run r = start(new Vector3d(0, 4.4, 0), legs(true, 6));
        walkUntil(r, cliff(), EAST, 60, () -> r.ship.pos.y > 15);
        Vector3d before = r.ship.rot.transform(new Vector3d(1, 0, 0));
        walk(r, cliff(), new Drive(new Vector3d(1, 0, 0), 0.3, 0.5), 3);
        Vector3d after = r.ship.rot.transform(new Vector3d(1, 0, 0));
        assertEquals(6, r.onSurface(new Vector3d(-1, 0, 0)), "still on the wall");
        assertTrue(Math.toDegrees(before.angle(after)) > 15, "turned only " + Math.toDegrees(before.angle(after)));
    }

    @Test
    void otherFeetNeverClimb() {
        Run r = start(new Vector3d(0, 4.4, 0), legs(false, 6));
        walk(r, cliff(), EAST, 30);
        assertTrue(r.ship.pos.y < 8, "climbed to " + r.ship.pos.y);
        assertEquals(0, r.loco.forces(r.ship.state(), DT).hold().length());
    }

    @Test
    void oneOrdinaryFootStopsTheWholeShip() {
        Map<Object, LegSpec> legs = legs(true, 6);
        legs.put("leg0", legs.get("leg0").withGrip(false));
        Run r = start(new Vector3d(0, 4.4, 0), legs);
        walk(r, cliff(), EAST, 30);
        assertTrue(r.ship.pos.y < 8, "climbed to " + r.ship.pos.y);
    }

    @Test
    void gripFeetWalkLikeAnyOthersOnFlatGround() {
        Boxes flat = new Boxes().box(-BIG, -10, -BIG, BIG, 0, BIG);
        Run grip = start(new Vector3d(0, 4.4, 0), legs(true, 6));
        Run plain = start(new Vector3d(0, 4.4, 0), legs(false, 6));
        // Without a Locomotion Core: the Core's firmer levelling is for non-Grip walkers, so it would tell them apart.
        walk(grip, flat, Drive.NONE, 20);
        walk(plain, flat, Drive.NONE, 20);
        assertTrue(grip.ship.pos.distance(plain.ship.pos) < 1e-6, grip.ship.pos + " vs " + plain.ship.pos);
    }

    @Test
    void frameTurnsAtItsRateAndWaitsForTheBody() {
        Vector3d up = new Vector3d(0, 1, 0), wall = new Vector3d(-1, 0, 0);
        Vector3d step = ClimbFrame.step(up, wall, up, 0.05);
        assertEquals(LocomotionTuning.CLIMB_TURN_DEG * 0.05, Math.toDegrees(step.angle(up)), 0.01);
        // No waiting for the body: a frame leaning away from the surface still turns toward it.
        Vector3d leaning = new Vector3d(-1, 1, 0).normalize();
        assertTrue(ClimbFrame.step(leaning, wall, up, 0.05).angle(leaning) > 0);
        assertNull(ClimbFrame.step(up, up, up, 0.05));
    }
}
