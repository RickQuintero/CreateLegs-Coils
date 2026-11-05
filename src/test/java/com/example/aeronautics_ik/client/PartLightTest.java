package com.example.aeronautics_ik.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** How leg parts are lit from the world and from the block they copy. */
class PartLightTest {

    /** Packed light as LevelRenderer.getLightColor makes it. */
    private static int world(int block, int sky) {
        return sky << 20 | block << 4;
    }

    private static int block(int packed) { return (packed & 0xFFFF) >> 4; }
    private static int sky(int packed) { return packed >>> 20; }

    // Vanilla values: Iron emits 0, Sea Lantern and Glowstone 15, Magma renders full bright.
    private static final int IRON = 0, SEA_LANTERN = 15, GLOWSTONE = 15;

    @Test
    void normalBlockKeepsWorldLightInEveryCondition() {
        int[][] conditions = {{0, 15}, {0, 4}, {0, 0}, {14, 0}, {7, 10}};   // day, dusk, cave, torch, mixed
        for (int[] c : conditions) {
            int w = world(c[0], c[1]);
            assertEquals(w, PartLight.of(w, IRON, 0, false), "iron must not change the world light");
        }
    }

    @Test
    void glowingBlocksLiftBlockLightButKeepTheSky() {
        for (int emission : new int[]{SEA_LANTERN, GLOWSTONE}) {
            int night = PartLight.of(world(0, 0), emission, 0, false);
            assertEquals(15, block(night), "glows in the dark");
            assertEquals(0, sky(night));
            int day = PartLight.of(world(0, 15), emission, 0, false);
            assertEquals(15, block(day));
            assertEquals(15, sky(day), "daylight still applies");
        }
    }

    @Test
    void weakEmitterOnlyRaisesLightUpToItsLevel() {
        // Like a lit redstone lamp's weaker cousins: emission 7 lifts a dark spot, not a torch-lit one.
        assertEquals(7, block(PartLight.of(world(2, 0), 7, 0, false)));
        assertEquals(12, block(PartLight.of(world(12, 0), 7, 0, false)));
    }

    @Test
    void fullBrightBlocksIgnoreTheWorld() {
        assertEquals(PartLight.FULL_BRIGHT, PartLight.of(world(0, 0), 0, 0, true));
        assertEquals(15, block(PartLight.FULL_BRIGHT));
        assertEquals(15, sky(PartLight.FULL_BRIGHT));
    }

    @Test
    void bakedFaceLightIsAFloor() {
        int bakedFull = world(15, 15);   // NeoForge neoforge_data block_light 15, sky_light 15
        int lit = PartLight.of(world(3, 2), 0, bakedFull, false);
        assertEquals(15, block(lit));
        assertEquals(15, sky(lit));
        int bakedBlockOnly = world(10, 0);
        lit = PartLight.of(world(3, 8), 0, bakedBlockOnly, false);
        assertEquals(10, block(lit));
        assertEquals(8, sky(lit));
    }

    @Test
    void mixedMaterialsAreLitIndependently() {
        int night = world(0, 0);
        // Top Sea Lantern (knees), bottom Iron (segments): only the knees glow.
        assertEquals(15, block(PartLight.of(night, SEA_LANTERN, 0, false)));
        assertEquals(0, block(PartLight.of(night, IRON, 0, false)));
    }

    @Test
    void outOfRangeEmissionIsClamped() {
        assertEquals(15, block(PartLight.of(world(0, 0), 99, 0, false)));
        assertEquals(0, block(PartLight.of(world(0, 0), -3, 0, false)));
    }
}
