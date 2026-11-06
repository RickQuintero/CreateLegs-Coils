package com.example.aeronautics_ik.client.sound;

import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.IntStream;

/**
 * The decisions behind the turret sounds, with no game classes so they can be tested: what stage a beam is in, how many
 * voices may play and how loud they should be together.
 */
public final class TurretAudioMix {

    private TurretAudioMix() {}

    /**
     * Gain for one of {@code voices} similar sounds playing together. Unrelated sounds add up as the square root of their
     * number, so this holds the total about level: ten turrets sound like more guns, not ten times as loud.
     */
    public static float duck(double voices) {
        return (float) (1.0 / Math.sqrt(Math.max(1.0, voices)));
    }

    /** Moves towards {@code target} by at most {@code step}. */
    public static float approach(float value, float target, float step) {
        return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
    }

    /** Indices of the {@code max} smallest distances, nearest first. */
    public static int[] nearest(double[] distances, int max) {
        return IntStream.range(0, distances.length).boxed()
                .sorted(Comparator.comparingDouble(i -> distances[i]))
                .limit(max).mapToInt(Integer::intValue).toArray();
    }

    /**
     * Which one-shot belongs to this tick of a weapon's run. Every sound of a run hangs off these edges, so the start
     * plays once however many state packets arrive, and the loop is never restarted while the weapon runs.
     */
    public static final class Stages {

        public static final int START = 1, STOP = 2, IMPACT = 4;
        /** A signal gap this short doesn't count as stopping: packets can bunch up. */
        static final int STOP_HOLD = 2;
        /** After stopping, this long before a new start: a fast redstone clock mustn't stutter the sounds. */
        static final int RESTART_HOLD = 8;
        /** Ticks between impact bursts. */
        static final int IMPACT_GAP = 10;

        private boolean on, wasHitting;
        private int offFor = RESTART_HOLD, sinceStop = RESTART_HOLD, sinceImpact = IMPACT_GAP, onFor;

        /** @return the events of this tick, as bits */
        public int tick(boolean firing, boolean hitting) {
            sinceStop++;
            sinceImpact++;
            offFor = firing ? 0 : offFor + 1;
            int events = 0;
            if (!on && firing && sinceStop >= RESTART_HOLD) {
                on = true;
                onFor = 0;
                events |= START;
            } else if (on && offFor > STOP_HOLD) {
                on = false;
                sinceStop = 0;
                events |= STOP;
            }
            if (on) onFor++;
            if (on && hitting && !wasHitting && sinceImpact >= IMPACT_GAP) {
                events |= IMPACT;
                sinceImpact = 0;
            }
            wasHitting = on && hitting;
            return events;
        }

        public boolean on() {
            return on;
        }

        /** Ticks since this run started. */
        public int onFor() {
            return onFor;
        }

        /** Nothing left to do: this can be forgotten. */
        public boolean finished() {
            return !on && sinceStop >= RESTART_HOLD;
        }
    }

    /** How many shots were heard over the last few ticks, for ducking a rapid barrage. */
    public static final class ShotMeter {

        private final int[] perTick;
        private long tick;

        public ShotMeter(int ticks) {
            perTick = new int[ticks];
        }

        public void advance() {
            tick++;
            perTick[(int) (tick % perTick.length)] = 0;
        }

        public void add() {
            perTick[(int) (tick % perTick.length)]++;
        }

        public int recent() {
            return Arrays.stream(perTick).sum();
        }
    }
}
