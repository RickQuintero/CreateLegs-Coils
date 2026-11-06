package com.example.aeronautics_ik.turret;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TurretFrameTest {

    private static final int[][] FACES = {{0, 1, 0}, {0, -1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    @Test
    void localUpIsTheMountFace() {
        for (int[] f : FACES) {
            Vector3d up = TurretFrame.forUp(f[0], f[1], f[2]).toBlock(new Vector3d(0, 1, 0));
            assertEquals(f[0], up.x, 1e-9);
            assertEquals(f[1], up.y, 1e-9);
            assertEquals(f[2], up.z, 1e-9);
        }
    }

    /** Whatever the mount, a direction taken to local and aimed at comes back out as the same direction. */
    @Test
    void aimRoundTripsInEveryOrientation() {
        Vector3d target = new Vector3d(3, 7, -4).normalize();
        for (int[] f : FACES) {
            TurretFrame frame = TurretFrame.forUp(f[0], f[1], f[2]);
            Vector3d local = frame.toLocal(new Vector3d(target));
            Vector3d barrel = TurretAim.direction(TurretAim.yawOf(local), TurretAim.pitchOf(local));
            Vector3d back = frame.toBlock(barrel);
            assertTrue(back.distance(target) < 1e-9, "mount " + f[0] + "," + f[1] + "," + f[2] + " gave " + back);
        }
    }

    /** A target straight out of the mount is pitch 90 no matter which face the turret stands on. */
    @Test
    void straightOutIsPitch90OnEveryFace() {
        for (int[] f : FACES) {
            Vector3d local = TurretFrame.forUp(f[0], f[1], f[2]).toLocal(new Vector3d(f[0], f[1], f[2]));
            assertEquals(90, TurretAim.pitchOf(local), 1e-6);
        }
    }

    /** A target behind the mount plane is out of arc on every face: "down" is the turret's own, not the world's. */
    @Test
    void arcFollowsTheMountNotTheWorld() {
        for (int[] f : FACES) {
            Vector3d local = TurretFrame.forUp(f[0], f[1], f[2]).toLocal(new Vector3d(-f[0], -f[1], -f[2]));
            assertFalse(TurretAim.inArc(local));
        }
    }

    /** On a tilted ship the same maths holds with the ship's rotation applied first, as TurretMount does. */
    @Test
    void aimRoundTripsOnARolledShip() {
        Quaterniond ship = new Quaterniond().rotateXYZ(0.7, -1.1, 0.4);
        Vector3d worldTarget = new Vector3d(-5, 2, 9).normalize();
        for (int[] f : FACES) {
            TurretFrame frame = TurretFrame.forUp(f[0], f[1], f[2]);
            Vector3d local = frame.toLocal(ship.transformInverse(new Vector3d(worldTarget)));
            Vector3d barrel = TurretAim.direction(TurretAim.yawOf(local), TurretAim.pitchOf(local));
            Vector3d back = ship.transform(frame.toBlock(barrel));
            assertTrue(back.distance(worldTarget) < 1e-9);
        }
    }
}
