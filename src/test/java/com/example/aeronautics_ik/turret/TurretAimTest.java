package com.example.aeronautics_ik.turret;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TurretAimTest {

    private static void assertDir(double x, double y, double z, Vector3d v) {
        assertEquals(x, v.x, 1e-9, "x of " + v);
        assertEquals(y, v.y, 1e-9, "y of " + v);
        assertEquals(z, v.z, 1e-9, "z of " + v);
    }

    @Test
    void zeroAimLooksDownMinusZ() {
        assertDir(0, 0, -1, TurretAim.direction(0, 0));
        assertDir(0, 1, 0, TurretAim.direction(0, 90));
    }

    @Test
    void yawAndPitchRoundTrip() {
        for (double yaw = -170; yaw <= 180; yaw += 35) {
            for (double pitch = -15; pitch <= 85; pitch += 20) {
                Vector3d d = TurretAim.direction(yaw, pitch);
                assertEquals(1.0, d.length(), 1e-9);
                assertEquals(yaw, TurretAim.yawOf(d), 1e-6);
                assertEquals(pitch, TurretAim.pitchOf(d), 1e-6);
            }
        }
    }

    @Test
    void yawTurnsTheShortWayAcrossTheSeam() {
        assertEquals(-175, TurretAim.stepYaw(175, -170, 10), 1e-9);    // 175 -> 185 is -175
        assertEquals(170, TurretAim.stepYaw(-175, 170, 15), 1e-9);
        assertEquals(30, TurretAim.stepYaw(20, 30, 45), 1e-9);         // never overshoots
    }

    @Test
    void wrapStaysInRange() {
        assertEquals(180, TurretAim.wrap(180), 1e-9);
        assertEquals(180, TurretAim.wrap(-180), 1e-9);
        assertEquals(-90, TurretAim.wrap(270), 1e-9);
        assertEquals(10, TurretAim.wrap(730), 1e-9);
    }

    @Test
    void arcStopsAtTheMountPlane() {
        assertTrue(TurretAim.inArc(TurretAim.direction(40, -14)));
        assertFalse(TurretAim.inArc(TurretAim.direction(40, -16)));
        assertTrue(TurretAim.inArc(new Vector3d(0, 1, 0)));
        assertFalse(TurretAim.inArc(new Vector3d(0, -1, 0)));
    }

    @Test
    void interceptOfAStillTargetIsDistanceOverSpeed() {
        assertEquals(10, TurretAim.interceptTime(new Vector3d(30, 0, 0), new Vector3d(), 3), 1e-9);
    }

    @Test
    void interceptMeetsACrossingTarget() {
        Vector3d rel = new Vector3d(20, 5, -10), vel = new Vector3d(0.5, 0.1, 0.4);
        double t = TurretAim.interceptTime(rel, vel, 3);
        assertTrue(t > 0);
        Vector3d meet = new Vector3d(vel).mul(t).add(rel);
        assertEquals(3 * t, meet.length(), 1e-6, "the shot and the target reach the same point at the same time");
    }

    @Test
    void aTargetFasterThanTheShotAndFleeingIsNeverCaught() {
        assertEquals(-1, TurretAim.interceptTime(new Vector3d(10, 0, 0), new Vector3d(5, 0, 0), 3), 1e-9);
    }

    @Test
    void separationMeasuresTheAngleBetweenBarrels() {
        assertEquals(90, TurretAim.separation(0, 0, 90, 0), 1e-6);
        assertEquals(0, TurretAim.separation(33, 90, -120, 90), 1e-5);   // straight up: yaw doesn't matter
    }
}
