package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;

/** Audit: a non-Grip walking ship stopping, reversing and crossing uneven ground. */
class CoreDampingAuditTest {

    private static final double DT = 1 / 60.0;

    static Map<Object, LegSpec> legs(int count, double len) {
        Map<Object, LegSpec> legs = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            double a = 2 * Math.PI * (i + 0.5) / count;
            Vector3d out = new Vector3d(Math.cos(a), 0, Math.sin(a));
            legs.put("leg" + i, new LegSpec(new Vector3d(out).mul(3), out, len));
        }
        return legs;
    }

    static String run(String name, DoubleBinaryOperator h, double mass, int legCount, double len, double speed) {
        return run(name, h, mass, legCount, len, speed, false);
    }

    /** @param core a Locomotion Core is present: it keeps sending a (zero-speed) drive when it isn't walking. */
    static String run(String name, DoubleBinaryOperator h, double mass, int legCount, double len, double speed, boolean core) {
        SimShip ship = new SimShip(mass, 6, 1, 6);
        ship.ground = h;
        ship.pos.set(0, h.applyAsDouble(0, 0) + len * LocomotionTuning.STAND_HEIGHT, 0);
        Locomotion loco = new Locomotion();
        loco.setLegs(legs(legCount, len));
        Terrain terrain = SimShip.heightmap(h);
        Vector3d fwd = new Vector3d(1, 0, 0), back = new Vector3d(-1, 0, 0);
        // Phase 0: drive forward until 8 s. Phase 1: stop until the ship is nearly still (max 8 s).
        // Phase 2: reverse, until it has turned round and moved 3 blocks back (max 10 s).
        int phase = 0;
        double phaseT = 0, speedAtStop = 0, slideAfterStop = 0, stopSecs = -1;
        Vector3d stopAt = null, reverseAt = null;
        double furthest = 0, reverseOvershoot = -1, tiltSq = 0, tiltN = 0, maxTilt = 0;
        for (int i = 0; i < 40 / DT; i++) {
            phaseT += DT;
            Drive d;
            if (phase == 0) d = new Drive(fwd, speed, 0);
            else if (phase == 1) d = core ? new Drive(fwd, 0, 0) : Drive.NONE;
            else d = new Drive(back, speed, 0);
            loco.setDrive(d);
            if (i % 3 == 0) loco.tick(ship.tickState(), terrain, 0.05);
            ship.step(loco.forces(ship.state(), DT), DT);
            double tilt = ship.tiltDegrees();
            tiltSq += tilt * tilt; tiltN++; maxTilt = Math.max(maxTilt, tilt);
            double vx = ship.vel.x;
            if (phase == 0 && phaseT >= 8) { phase = 1; phaseT = 0; stopAt = new Vector3d(ship.pos); speedAtStop = vx; }
            else if (phase == 1) {
                if (Math.abs(vx) < 0.1 && stopSecs < 0) { stopSecs = phaseT; slideAfterStop = ship.pos.x - stopAt.x; }
                if (phaseT >= 8 || stopSecs >= 0 && phaseT >= stopSecs + 1) { phase = 2; phaseT = 0; reverseAt = new Vector3d(ship.pos); furthest = ship.pos.x; }
            } else if (phase == 2) {
                furthest = Math.min(furthest, ship.pos.x);
                if (reverseOvershoot < 0 && vx < 0) reverseOvershoot = ship.pos.x - reverseAt.x;   // how far it went before turning back
                if (phaseT >= 10 || (ship.pos.x < reverseAt.x - 3)) break;
            }
        }
        String line = String.format(java.util.Locale.ROOT,
                "DAMP %s | mass=%.0f legs=%d len=%.0f speed=%.2f | speedAtStop=%.2f slideAfterStop=%.2f stopSecs=%.1f reverseOvershoot=%.2f tiltRms=%.1f maxTilt=%.1f endX=%.1f",
                name, mass, legCount, len, speed, speedAtStop, slideAfterStop, stopSecs, reverseOvershoot,
                Math.sqrt(tiltSq / Math.max(1, tiltN)), maxTilt, ship.pos.x);
        System.out.println(line);
        return line;
    }

    static DoubleBinaryOperator flat() {
        return (x, z) -> 0;
    }

    static DoubleBinaryOperator hardBumps() {
        return (x, z) -> 1.5 * Math.sin(1.1 * x) + 1.0 * Math.sin(2.3 * z);
    }

    static DoubleBinaryOperator bumpy() {
        return (x, z) -> 0.6 * Math.sin(0.9 * x) + 0.4 * Math.sin(1.7 * z);
    }

    @Test
    void dampingReport() {
        for (boolean core : new boolean[]{false, true}) {
            String tag = core ? " core" : " nocore";
            run("flat light 6" + tag, flat(), 200, 6, 8, 0.5, core);
            run("flat heavy 6" + tag, flat(), 2000, 6, 8, 0.5, core);
            run("flat heavy 4" + tag, flat(), 2000, 4, 8, 0.5, core);
            run("bumpy heavy 6" + tag, bumpy(), 2000, 6, 8, 0.5, core);
            run("hard heavy 6" + tag, hardBumps(), 2000, 6, 8, 0.5, core);
            run("hard light 4" + tag, hardBumps(), 200, 4, 8, 0.5, core);
        }
    }
}
