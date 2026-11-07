package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** A foot aimed at a lip stands back from it; a foot on flat ground stands where it was aimed. */
class FootholdLipTest {

    private static final LegSpec SPEC = new LegSpec(new Vector3d(0, 0, 0), new Vector3d(1, 0, 0), 4);

    @Test
    void footStepsBackFromALip() {
        SimShip ship = new SimShip(100, 4, 1, 4);
        Terrain edge = SimShip.heightmap((x, z) -> x < 3.5 ? 0 : -4);   // a drop at x = 3.5
        Vector3d foot = FootPlanner.foothold(SPEC, ship.state(), edge, new Vector3d(3.3, 0, 0));
        assertNotNull(foot);
        assertTrue(foot.x < 3.0, "foot went to the lip at x = " + foot.x);
    }

    @Test
    void footOnFlatGroundStaysWhereAimed() {
        SimShip ship = new SimShip(100, 4, 1, 4);
        Terrain flat = SimShip.heightmap((x, z) -> 0);
        Vector3d foot = FootPlanner.foothold(SPEC, ship.state(), flat, new Vector3d(3.0, 0, 0));
        assertNotNull(foot);
        assertEquals(3.0, foot.x, 1e-6);
    }
}
