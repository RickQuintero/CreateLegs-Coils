package com.example.aeronautics_ik.ik;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The humanoid limb solver: reaches its target, keeps its segments, stays straight, bends at the knee, never flips. */
class StraightIKTest {

    private static final Vector3d HIP = new Vector3d(0, 10, 0);
    private static final Vector3d FORWARD = new Vector3d(0, 0, 1);
    private static final Vector3d UP = new Vector3d(0, 1, 0);

    private static List<Vector3d> leg(Vector3d foot, int knees, double length) {
        return StraightIK.solve(HIP, foot, knees, length, FORWARD, UP);
    }

    @Test
    void reachesTheTargetAndKeepsEverySegmentLength() {
        for (int knees = 1; knees <= StraightIK.MAX_JOINTS; knees++) {
            // All within the 4-block reach of the hip at (0, 10, 0).
            for (double[] f : new double[][]{{0, 6.5, 0}, {0.8, 7, 1.2}, {-1, 7.5, -0.5}, {0, 9, 0}, {1.5, 7, 1.5}}) {
                Vector3d foot = new Vector3d(f[0], f[1], f[2]);
                assertTrue(foot.distance(HIP) < 4, "test target within reach");
                List<Vector3d> j = leg(foot, knees, 4);
                assertEquals(knees + 2, j.size());
                assertTrue(j.get(j.size() - 1).distance(foot) < 1e-6, "knees " + knees + " reaches " + foot + ": " + j.get(j.size() - 1));
                double seg = 4.0 / (knees + 1);
                for (int i = 0; i + 1 < j.size(); i++) assertEquals(seg, j.get(i).distance(j.get(i + 1)), 1e-9, "segment " + i);
            }
        }
    }

    @Test
    void standingFootUnderTheHipKeepsTheLegVerticalWithTheKneeForward() {
        List<Vector3d> j = leg(new Vector3d(0, 10 - 3, 0), 1, 4);   // stands at 75% of its length
        Vector3d knee = j.get(1);
        assertEquals(0, knee.x, 1e-9, "no sideways bend");
        assertTrue(knee.z > 0.5, "knee forward: " + knee);
        assertEquals(8.5, knee.y, 1e-9, "knee halfway down");
    }

    @Test
    void fullReachIsStraight() {
        Vector3d foot = new Vector3d(1, 10 - 3.5, 2);
        Vector3d dir = new Vector3d(foot).sub(HIP).normalize();
        foot = new Vector3d(HIP).fma(4, dir);
        for (int knees : new int[]{1, 2, 5}) {
            for (Vector3d p : leg(foot, knees, 4)) {
                Vector3d rel = new Vector3d(p).sub(HIP);
                assertTrue(new Vector3d(rel).cross(dir).length() < 1e-3, "on the line: " + p);
            }
        }
    }

    @Test
    void upperAndLowerHalvesStayStraight() {
        List<Vector3d> j = leg(new Vector3d(0, 7, 0.5), 3, 4);   // 4 segments: thigh = 0..2, shin = 2..4
        Vector3d thigh1 = new Vector3d(j.get(1)).sub(j.get(0)).normalize(), thigh2 = new Vector3d(j.get(2)).sub(j.get(1)).normalize();
        Vector3d shin1 = new Vector3d(j.get(3)).sub(j.get(2)).normalize(), shin2 = new Vector3d(j.get(4)).sub(j.get(3)).normalize();
        assertEquals(1, thigh1.dot(thigh2), 1e-9);
        assertEquals(1, shin1.dot(shin2), 1e-9);
        assertTrue(thigh1.dot(shin1) < 0.99, "bent at the knee");
    }

    @Test
    void unreachableTargetStraightensTowardIt() {
        Vector3d far = new Vector3d(0, -20, 0);
        List<Vector3d> j = leg(far, 1, 4);
        assertEquals(6, j.get(2).y, 1e-6, "end at full reach, straight down");
        assertEquals(0, j.get(1).z, 1e-3, "straight (the solver stops a hair short of locked straight)");
    }

    @Test
    void movesSmoothlyWithTheFoot() {
        for (int knees : new int[]{1, 2, 4, 16}) {
            List<Vector3d> prev = null;
            for (int i = 0; i <= 400; i++) {
                double t = i / 400.0;
                Vector3d foot = new Vector3d(Math.sin(t * 6) * 1.5, 10 - 2.2 - 1.3 * Math.sin(t * 9), Math.cos(t * 5) * 1.5);
                List<Vector3d> j = leg(foot, knees, 4);
                if (prev != null) {
                    for (int k = 0; k < j.size(); k++) assertTrue(j.get(k).distance(prev.get(k)) < 0.25, "knees " + knees + " joint " + k + " jumps at t=" + t);
                }
                prev = j;
            }
        }
    }

    @Test
    void kneeKickingStraightForwardBendsUpInsteadOfSideways() {
        List<Vector3d> j = leg(new Vector3d(0, 10, 3), 1, 4);   // foot straight ahead, level with the hip
        assertTrue(j.get(1).y > 10, "knee goes up: " + j.get(1));
        assertEquals(0, j.get(1).x, 1e-9);
    }
}
