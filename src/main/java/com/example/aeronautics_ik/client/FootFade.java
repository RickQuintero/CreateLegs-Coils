package com.example.aeronautics_ik.client;

import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Map;

/**
 * The math behind {@link LegFootBlend}, free of Minecraft: per leg, when the drawn foot switches between following
 * its IK target and its rest pose, carry on from where it was drawn and fade the difference out exponentially (the
 * same fade as the step corrections). Time is in ticks.
 */
final class FootFade {

    /** How fast the switch fades out (seconds): a quarter second, a visible swing rather than a snap. */
    static final double FADE_SECONDS = 0.25;
    /** Not drawn for this many ticks: start over where it is. */
    private static final double FORGET_TICKS = 40;

    private static final class State {
        boolean following;
        final Vector3d shown = new Vector3d();
        final Vector3d offset = new Vector3d();
        double since;
        double lastSeen;
    }

    private final Map<Object, State> states = new HashMap<>();

    Vector3d smooth(Object leg, Vector3d target, boolean following, double now) {
        State s = states.get(leg);
        if (s == null || now - s.lastSeen > FORGET_TICKS) {
            s = new State();
            s.following = following;
            s.since = now;
            states.put(leg, s);
        } else if (s.following != following) {
            s.following = following;
            s.offset.set(s.shown).sub(target);   // carry on from where it was drawn
            s.since = now;
        }
        s.lastSeen = now;
        double fade = Math.exp(-Math.max(0, now - s.since) * 0.05 / FADE_SECONDS);
        Vector3d out = new Vector3d(target).fma(fade, s.offset);
        s.shown.set(out);
        if (states.size() > 4096) states.values().removeIf(v -> now - v.lastSeen > FORGET_TICKS);
        return out;
    }
}
