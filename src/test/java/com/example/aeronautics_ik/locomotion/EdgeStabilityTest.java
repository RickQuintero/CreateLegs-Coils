package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;

/** Ships with ordinary (claw) feet walking over the sharp edge of a hill. */
class EdgeStabilityTest {

    private static final double DT = 1 / 60.0;

    /** Walks a ship across a height field and reports how it fares at the edge. */
    static String walk(String name, DoubleBinaryOperator h, double x0, double top0, double mass, int legCount, double len,
                       double speed, double seconds) {
        return walk(name, h, x0, top0, mass, legCount, len, speed, seconds, 1.0);
    }

    static String walk(String name, DoubleBinaryOperator h, double x0, double top0, double mass, int legCount, double len,
                       double speed, double seconds, double power) {
        SimShip ship = new SimShip(mass, 6, 1, 6);
        ship.ground = h;
        ship.pos.set(x0, top0 + len * LocomotionTuning.STAND_HEIGHT, 0);
        Map<Object, LegSpec> legs = new LinkedHashMap<>();
        for (int i = 0; i < legCount; i++) {
            double a = 2 * Math.PI * (i + 0.5) / legCount;
            Vector3d out = new Vector3d(Math.cos(a), 0, Math.sin(a));
            legs.put("leg" + i, new LegSpec(new Vector3d(out).mul(3), out, len).withPower(power));
        }
        Locomotion loco = new Locomotion();
        loco.setLegs(legs);
        loco.setDrive(new Drive(new Vector3d(1, 0, 0), speed, 0));
        Terrain terrain = SimShip.heightmap(h);
        double maxTilt = 0, timeOver = 0, maxX = x0;
        double lastT = 0;
        for (int i = 0; i < seconds / DT; i++) {
            if (i % 3 == 0) loco.tick(ship.tickState(), terrain, 0.05);
            ship.step(loco.forces(ship.state(), DT), DT);
            double tilt = ship.tiltDegrees();
            maxTilt = Math.max(maxTilt, tilt);
            if (tilt > 35) timeOver += DT;
            maxX = Math.max(maxX, ship.pos.x);
        }
        String line = String.format(java.util.Locale.ROOT,
                "EDGE %s | mass=%.0f legs=%d len=%.0f speed=%.2f power=%.2f | maxX=%.1f endX=%.1f endY=%.1f maxTilt=%.0f secsOver35=%.1f strain=%.2f pace=%.2f",
                name, mass, legCount, len, speed, power, maxX, ship.pos.x, ship.pos.y, maxTilt, timeOver, loco.strain(), loco.pace());
        System.out.println(line);
        return line;
    }

    /** A plateau 3 blocks high ending in a sharp drop at x = 20. */
    private static DoubleBinaryOperator sharpEdge(double top, double drop) {
        return (x, z) -> x < 20 ? top : top - drop;
    }

    /** A slope down from the top, 45 degrees, into the ground beyond. */
    private static DoubleBinaryOperator slopeEdge(double top) {
        return (x, z) -> x < 20 ? top : x < 23 ? top - (x - 20) : top - 3;
    }

    /** A bumpy top: a rough, broken edge, up to half a block of ripple. */
    private static DoubleBinaryOperator roughEdge(double top) {
        return (x, z) -> (x < 20 ? top + 0.5 * Math.sin(3 * x) * Math.cos(2 * z) : top - 3);
    }

    /** A 1-block ridge across the path, at x = 10..11. */
    private static DoubleBinaryOperator ridge() {
        return (x, z) -> x >= 10 && x < 11 ? 1 : 0;
    }

    @Test
    void walkForceReport() {
        walk("ridge light", ridge(), 0, 0, 200, 6, 8, 0.5, 20);
        walk("ridge heavy", ridge(), 0, 0, 8000, 6, 8, 0.5, 20);
        walk("ridge heavy p1 full", ridge(), 0, 0, 8000, 6, 8, 1.0, 20);
        walk("ridge heavy p2", ridge(), 0, 0, 8000, 6, 8, 0.5, 20, 2.0);
        walk("ridge heavy p0.5", ridge(), 0, 0, 8000, 6, 8, 0.5, 20, 0.5);
        walk("ridge heavy 24 legs", ridge(), 0, 0, 8000, 6, 24, 0.5, 20);
    }

    @Test
    void edgeReport() {
        walk("step light", sharpEdge(3, 3), 0, 3, 200, 6, 8, 0.5, 40);
        walk("step heavy", sharpEdge(3, 3), 0, 3, 2000, 6, 8, 0.5, 40);
        walk("slope light", slopeEdge(3), 0, 3, 200, 6, 8, 1.0, 40);
        walk("slope heavy", slopeEdge(3), 0, 3, 2000, 6, 8, 1.0, 40);
        walk("rough light", roughEdge(3), 0, 3, 200, 6, 8, 0.5, 40);
        walk("rough heavy", roughEdge(3), 0, 3, 2000, 6, 8, 0.5, 40);
    }
}
