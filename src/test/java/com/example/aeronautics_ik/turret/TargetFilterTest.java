package com.example.aeronautics_ik.turret;

import com.example.aeronautics_ik.turret.TargetFilter.Kind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TargetFilterTest {

    @Test
    void eachCategoryIsIndependent() {
        assertTrue(TargetFilter.accepts(TargetFilter.PLAYERS, Kind.PLAYER));
        assertFalse(TargetFilter.accepts(TargetFilter.PLAYERS, Kind.HOSTILE));
        assertFalse(TargetFilter.accepts(TargetFilter.PLAYERS, Kind.ANIMAL));
        assertTrue(TargetFilter.accepts(TargetFilter.HOSTILES | TargetFilter.ANIMALS, Kind.ANIMAL));
        assertFalse(TargetFilter.accepts(0, Kind.HOSTILE));
    }

    @Test
    void newTurretsLeaveCrewAndAnimalsAlone() {
        assertTrue(TargetFilter.accepts(TargetFilter.DEFAULT, Kind.HOSTILE));
        assertFalse(TargetFilter.accepts(TargetFilter.DEFAULT, Kind.PLAYER));
        assertFalse(TargetFilter.accepts(TargetFilter.DEFAULT, Kind.ANIMAL));
    }

    @Test
    void othersAreNeverTargets() {
        assertFalse(TargetFilter.accepts(TargetFilter.ALL, Kind.OTHER));
    }

    @Test
    void unknownBitsAreDropped() {
        assertEquals(TargetFilter.ALL, TargetFilter.sanitize(0xFF));
    }

    @Test
    void scansAreThrottledAndSpreadOut() {
        int interval = 10;
        int[] perTick = new int[interval];
        for (int turret = 0; turret < 40; turret++) {
            int slot = turret * 7 - 90;            // position hashes can be negative
            int scans = 0;
            for (long t = 1000; t < 1000 + interval * 6; t++) {
                if (TargetFilter.scanDue(t, slot, interval)) {
                    scans++;
                    perTick[(int) (t % interval)]++;
                }
            }
            assertEquals(6, scans, "once per interval, no more");
        }
        for (int n : perTick) assertTrue(n > 0, "scans land on every tick, not all on one");
    }
}
