package com.example.aeronautics_ik.client;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Switching between the IK foot and the rest pose fades instead of snapping. */
class FootFadeTest {

    private static final Vector3d IK = new Vector3d(3, -10, 0);
    private static final Vector3d REST = new Vector3d(1, -4, 0);

    @Test
    void ikToRestFadesInsteadOfSnapping() {
        FootFade fade = new FootFade();
        Object leg = "a";
        for (double t = 0; t <= 20; t += 0.5) fade.smooth(leg, IK, true, t);
        Vector3d first = fade.smooth(leg, REST, false, 20.5);
        assertEquals(0, first.distance(IK), 1e-9, "the first frame after the switch is where the foot was drawn");
        double last = first.distance(REST);
        for (double t = 21; t <= 50; t += 0.5) {
            Vector3d f = fade.smooth(leg, REST, false, t);
            double d = f.distance(REST);
            assertTrue(d < last, "moves toward the rest pose every frame: " + d + " after " + last);
            assertTrue(last - d < 0.25 * IK.distance(REST), "no frame jumps a big part of the way: " + (last - d));
            last = d;
        }
        assertTrue(last < 0.02, "settled at rest after a second and a half (0.25 s time constant): " + last);
    }

    @Test
    void restToIkAndBackMidFadeNeverSnaps() {
        FootFade fade = new FootFade();
        Object leg = "b";
        fade.smooth(leg, REST, false, 100);
        Vector3d prev = fade.smooth(leg, REST, false, 101);
        boolean following = true;
        for (double t = 101.5; t <= 135; t += 0.5) {
            if (t == 103) following = false;   // footing lost again halfway through
            Vector3d f = fade.smooth(leg, following ? IK : REST, following, t);
            assertTrue(f.distance(prev) < 0.25 * IK.distance(REST), "no snap at " + t + ": " + f.distance(prev));
            prev = f;
        }
        assertEquals(0, prev.distance(REST), 0.05);
    }
}
