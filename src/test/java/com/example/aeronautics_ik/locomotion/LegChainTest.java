package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The multi-knee chain: exact segment lengths, reaches the foot, bends one way, and never flips. */
class LegChainTest {

    private static final Vector3d HIP = new Vector3d(0, 3, 0);
    private static final Vector3d POLE = new Vector3d(0.5, 1, 0).normalize();

    @Test
    void everyKneeCountReachesTheFootWithEqualSegments() {
        Vector3d foot = new Vector3d(1.8, 0, 0.4);
        for (int knees = 1; knees <= LegKinematics.MAX_KNEES; knees++) {
            List<Vector3d> j = LegKinematics.chain(HIP, foot, knees, 4, POLE);
            assertEquals(knees + 2, j.size(), "hip, knees, foot");
            assertEquals(0, j.get(0).distance(HIP), 1e-9);
            assertEquals(0, j.get(j.size() - 1).distance(foot), 1e-4, "reaches the foot with " + knees + " knees");
            double s = 4.0 / (knees + 1);
            for (int i = 1; i < j.size(); i++) assertEquals(s, j.get(i).distance(j.get(i - 1)), 1e-4, "segment " + i);
        }
    }

    @Test
    void oneKneeIsTheTwoBoneSolve() {
        Vector3d foot = new Vector3d(1.2, 0, -0.5);
        List<Vector3d> j = LegKinematics.chain(HIP, foot, 1, 4, POLE);
        assertEquals(0, j.get(1).distance(LegKinematics.knee(HIP, foot, 2, 2, POLE)), 1e-9);
    }

    @Test
    void kneesAllBendTowardThePole() {
        Vector3d foot = new Vector3d(1.5, 0, 0);
        for (int knees : new int[]{2, 4, 16}) {
            List<Vector3d> j = LegKinematics.chain(HIP, foot, knees, 4, POLE);
            Vector3d dir = new Vector3d(foot).sub(HIP).normalize();
            Vector3d bend = new Vector3d(POLE).fma(-POLE.dot(dir), dir).normalize();
            for (int i = 1; i < j.size() - 1; i++) {
                assertTrue(new Vector3d(j.get(i)).sub(HIP).dot(bend) > -1e-9, knees + " knees: joint " + i + " on the pole side");
            }
        }
    }

    @Test
    void sixteenKneesMoveSmoothlyAsTheFootSweeps() {
        List<Vector3d> prev = null;
        for (double x = -2.5; x <= 3.5; x += 0.02) {
            List<Vector3d> j = LegKinematics.chain(HIP, new Vector3d(x, 0, 0.3), 16, 4, POLE);
            if (prev != null) {
                for (int i = 0; i < j.size(); i++) assertTrue(j.get(i).distance(prev.get(i)) < 0.1, "joint " + i + " jumped at x=" + x);
            }
            prev = j;
        }
    }

    @Test
    void outOfReachStraightensTowardTheFoot() {
        List<Vector3d> j = LegKinematics.chain(HIP, new Vector3d(0, -20, 0), 6, 4, POLE);
        for (Vector3d p : j) assertEquals(0, p.x, 0.01, "straight to within a hundredth of a block");
        assertEquals(-1, j.get(j.size() - 1).y, 0.01, "fully stretched, 4 blocks below the hip");
    }

    @Test
    void footAtTheHipStaysFinite() {
        List<Vector3d> j = LegKinematics.chain(HIP, new Vector3d(HIP), 16, 4, POLE);
        for (Vector3d p : j) assertTrue(Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z));
    }
}
