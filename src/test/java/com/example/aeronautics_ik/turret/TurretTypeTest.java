package com.example.aeronautics_ik.turret;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TurretTypeTest {

    @Test
    void ranges() {
        assertEquals(200.0, TurretType.PLASMA.range, 1e-9, "five times the original 40");
        assertEquals(96.0, TurretType.LASER.range, 1e-9, "twice the original 48");
        assertEquals(10.0, TurretType.COIL.range, 1e-9, "the Coil Weapon's reach, unchanged");
    }

    /** The shared target search must reach as far as any turret can. */
    @Test
    void theLongestRangeCoversEveryTurret() {
        for (TurretType t : TurretType.values()) assertTrue(TurretType.longestRange() >= t.range);
    }
}
