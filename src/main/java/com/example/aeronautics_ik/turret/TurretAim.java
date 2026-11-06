package com.example.aeronautics_ik.turret;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Aiming maths in a turret's own frame: +Y is out of the mount, -Z is yaw 0. Nothing here knows which way the turret
 * is mounted or whether it's on a ship; {@link TurretFrame} and {@link TurretMount} carry directions in and out.
 *
 * Yaw turns about local +Y, pitch raises the barrel towards +Y. The renderer applies the same two rotations in the
 * same order (yaw, then pitch), so what the server aims with is what's drawn.
 */
public final class TurretAim {

    /** The barrel can dip this far below the mount plane; the base stops it going lower. */
    public static final double MIN_PITCH = -15.0;
    public static final double MAX_PITCH = 90.0;

    private TurretAim() {}

    /** Unit direction of a barrel at this yaw and pitch (degrees). */
    public static Vector3d direction(double yaw, double pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch), c = Math.cos(p);
        return new Vector3d(-Math.sin(y) * c, Math.sin(p), -Math.cos(y) * c);
    }

    public static double yawOf(Vector3dc dir) {
        return Math.toDegrees(Math.atan2(-dir.x(), -dir.z()));
    }

    public static double pitchOf(Vector3dc dir) {
        double len = dir.length();
        return len < 1e-9 ? 0 : Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, dir.y() / len))));
    }

    /** Can the barrel point this way at all? */
    public static boolean inArc(Vector3dc dir) {
        return pitchOf(dir) >= MIN_PITCH;
    }

    public static double clampPitch(double pitch) {
        return Math.max(MIN_PITCH, Math.min(MAX_PITCH, pitch));
    }

    /** An angle in (-180, 180]. */
    public static double wrap(double deg) {
        double a = deg % 360;
        if (a > 180) a -= 360;
        if (a <= -180) a += 360;
        return a;
    }

    /** Turns from {@code current} towards {@code target} by at most {@code maxStep}, the short way round. */
    public static double stepYaw(double current, double target, double maxStep) {
        double d = wrap(target - current);
        return wrap(current + Math.max(-maxStep, Math.min(maxStep, d)));
    }

    public static double stepPitch(double current, double target, double maxStep) {
        return current + Math.max(-maxStep, Math.min(maxStep, target - current));
    }

    /** Angle in degrees between two barrel positions. */
    public static double separation(double yawA, double pitchA, double yawB, double pitchB) {
        double cos = direction(yawA, pitchA).dot(direction(yawB, pitchB));
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cos))));
    }

    /**
     * When a shot leaving the origin at {@code speed} meets a target at {@code rel} moving at {@code vel}, in ticks;
     * -1 if it never does. Solves |rel + vel t| = speed t for the earliest positive t.
     */
    public static double interceptTime(Vector3dc rel, Vector3dc vel, double speed) {
        double a = vel.dot(vel) - speed * speed;
        double b = 2 * rel.dot(vel);
        double c = rel.dot(rel);
        if (Math.abs(a) < 1e-9) return Math.abs(b) < 1e-9 ? -1 : positive(-c / b);
        double disc = b * b - 4 * a * c;
        if (disc < 0) return -1;
        double root = Math.sqrt(disc);
        double t0 = (-b - root) / (2 * a), t1 = (-b + root) / (2 * a);
        double lo = Math.min(t0, t1), hi = Math.max(t0, t1);
        return lo > 0 ? lo : positive(hi);
    }

    private static double positive(double t) {
        return t > 0 ? t : -1;
    }
}
