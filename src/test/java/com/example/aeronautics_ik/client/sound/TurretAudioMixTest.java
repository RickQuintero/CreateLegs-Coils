package com.example.aeronautics_ik.client.sound;

import com.example.aeronautics_ik.client.sound.TurretAudioMix.ShotMeter;
import com.example.aeronautics_ik.client.sound.TurretAudioMix.Stages;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TurretAudioMixTest {

    private static int run(Stages s, boolean firing, boolean hitting, int ticks) {
        int all = 0;
        for (int i = 0; i < ticks; i++) all |= s.tick(firing, hitting);
        return all;
    }

    @Test
    void aLongRunStartsOnceAndNeverRestarts() {
        Stages s = new Stages();
        assertEquals(Stages.START, s.tick(true, false));
        for (int i = 0; i < 2000; i++) assertEquals(0, s.tick(true, false), "tick " + i);
    }

    @Test
    void stoppingPlaysTheShutdownOnce() {
        Stages s = new Stages();
        run(s, true, false, 20);
        assertEquals(Stages.STOP, run(s, false, false, 100));
        assertFalse(s.on());
    }

    @Test
    void aMissedTickDoesNotStopTheBeam() {
        Stages s = new Stages();
        run(s, true, false, 20);
        for (int i = 0; i < 50; i++) {
            assertEquals(0, s.tick(false, false));
            assertEquals(0, s.tick(true, false));
        }
    }

    @Test
    void aFastRedstoneClockCannotStutterTheSounds() {
        Stages s = new Stages();
        int starts = 0;
        for (int cycle = 0; cycle < 40; cycle++) {
            for (int i = 0; i < 4; i++) if ((s.tick(true, false) & Stages.START) != 0) starts++;
            for (int i = 0; i < 4; i++) if ((s.tick(false, false) & Stages.START) != 0) starts++;
        }
        assertTrue(starts <= 40 * 8 / (Stages.RESTART_HOLD + 4) + 1, "starts: " + starts);
    }

    @Test
    void impactFiresOnContactNotWhileBurning() {
        Stages s = new Stages();
        run(s, true, false, 20);
        assertEquals(Stages.IMPACT, s.tick(true, true));
        assertEquals(0, run(s, true, true, 100));
    }

    @Test
    void impactsAreSpacedOut() {
        Stages s = new Stages();
        run(s, true, false, 20);
        int impacts = 0;
        for (int i = 0; i < 100; i++) {
            if ((s.tick(true, i % 2 == 0) & Stages.IMPACT) != 0) impacts++;
        }
        assertTrue(impacts <= 100 / Stages.IMPACT_GAP + 1, "impacts: " + impacts);
    }

    @Test
    void noImpactBeforeTheBeamIsOn() {
        Stages s = new Stages();
        assertEquals(0, s.tick(false, true));
    }

    @Test
    void finishesOnlyAfterTheRestartHold() {
        Stages s = new Stages();
        run(s, true, false, 20);
        run(s, false, false, Stages.STOP_HOLD + 1);
        assertFalse(s.on());
        assertFalse(s.finished());
        run(s, false, false, Stages.RESTART_HOLD);
        assertTrue(s.finished());
    }

    @Test
    void duckingHoldsTheTotalLevel() {
        assertEquals(1f, TurretAudioMix.duck(0), 1e-6);
        assertEquals(1f, TurretAudioMix.duck(1), 1e-6);
        for (int n : new int[] {2, 4, 10, 40}) {
            double total = Math.sqrt(n) * TurretAudioMix.duck(n);
            assertEquals(1.0, total, 1e-6, "summed power of " + n + " voices");
        }
    }

    @Test
    void nearestKeepsTheClosest() {
        assertArrayEquals(new int[] {3, 1}, TurretAudioMix.nearest(new double[] {50, 4, 9, 1, 30}, 2));
        assertEquals(2, TurretAudioMix.nearest(new double[] {5, 6}, 4).length);
        assertEquals(0, TurretAudioMix.nearest(new double[0], 4).length);
    }

    @Test
    void approachNeverOvershoots() {
        assertEquals(0.5f, TurretAudioMix.approach(0.45f, 0.5f, 0.1f), 1e-6);
        assertEquals(0.3f, TurretAudioMix.approach(0.4f, 0f, 0.1f), 1e-6);
    }

    @Test
    void theMeterForgetsOldShots() {
        ShotMeter m = new ShotMeter(8);
        m.add();
        m.add();
        assertEquals(2, m.recent());
        for (int i = 0; i < 7; i++) m.advance();
        assertEquals(2, m.recent());
        m.advance();
        assertEquals(0, m.recent());
    }
}
