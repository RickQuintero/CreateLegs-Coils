package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * What a leg is: where its hip sits on the ship and which way it points. Everything else derives from its length
 * and three proportions: how far out from the hip the foot rests, how high the hip stands, and how far the foot may
 * drift before it steps. Insect legs (Brain Controller) use {@link LocomotionTuning#HOME_RADIUS},
 * {@link LocomotionTuning#STAND_HEIGHT} and {@link LocomotionTuning#STEP_TRIGGER}: splayed out, crouched, roomy;
 * humanoid legs ({@link #humanoid}) rest straight under the hip, stand tall and keep their feet close. The planner,
 * gait and balance treat both the same way.
 *
 * @param hipLocal     hip position in ship-local coordinates (the controller's centre)
 * @param outwardLocal direction the leg reaches out (insect) or faces (humanoid), in ship-local coordinates
 * @param length       total leg length in blocks (upper + lower)
 * @param homeShare    how far out from the hip the foot rests, as a fraction of the length
 * @param standShare   hip height above the foothold while standing, as a fraction of the length
 * @param stepShare    how far the foot may drift from its spot before it steps, as a fraction of the length
 * @param power        how much of the ship this leg may carry, as a multiple of the usual limit (1 = as always;
 *                     see {@link LocomotionTuning#MAX_LEG_LOAD})
 * @param grip         whether its foot can hold onto any surface (a ship climbs when all its legs can)
 */
public record LegSpec(Vector3dc hipLocal, Vector3dc outwardLocal, double length, double homeShare, double standShare,
                      double stepShare, double power, boolean grip) {

    /** An insect leg: the Brain Controller's proportions. */
    public LegSpec(Vector3dc hipLocal, Vector3dc outwardLocal, double length) {
        this(hipLocal, outwardLocal, length, LocomotionTuning.HOME_RADIUS, LocomotionTuning.STAND_HEIGHT);
    }

    /** A leg with its own rest spot and stance, stepping like an insect leg. */
    public LegSpec(Vector3dc hipLocal, Vector3dc outwardLocal, double length, double homeShare, double standShare) {
        this(hipLocal, outwardLocal, length, homeShare, standShare, LocomotionTuning.STEP_TRIGGER, 1.0);
    }

    public LegSpec(Vector3dc hipLocal, Vector3dc outwardLocal, double length, double homeShare, double standShare, double stepShare) {
        this(hipLocal, outwardLocal, length, homeShare, standShare, stepShare, 1.0);
    }

    public LegSpec(Vector3dc hipLocal, Vector3dc outwardLocal, double length, double homeShare, double standShare,
                   double stepShare, double power) {
        this(hipLocal, outwardLocal, length, homeShare, standShare, stepShare, power, false);
    }

    /** A humanoid leg (Humanoid Brain Controller): foot under the hip, standing tall, stepping close. */
    public static LegSpec humanoid(Vector3dc hipLocal, Vector3dc forwardLocal, double length) {
        return new LegSpec(hipLocal, forwardLocal, length, LocomotionTuning.HUMANOID_HOME_RADIUS,
                LocomotionTuning.HUMANOID_STAND_HEIGHT, LocomotionTuning.HUMANOID_STEP_TRIGGER);
    }

    public LegSpec {
        hipLocal = new Vector3d(hipLocal);
        outwardLocal = new Vector3d(outwardLocal).normalize();
        length = Math.max(LocomotionTuning.MIN_LEG_LENGTH, Math.min(LocomotionTuning.MAX_LEG_LENGTH, length));
        homeShare = Math.max(0, homeShare);
        standShare = Math.max(0.05, Math.min(LocomotionTuning.MAX_REACH * LocomotionTuning.COMFORT_REACH, standShare));
        stepShare = Math.max(0.05, stepShare);
        power = Math.max(LocomotionTuning.MIN_LEG_POWER, Math.min(LocomotionTuning.MAX_LEG_POWER, power));
    }

    /** The same leg standing at another height (sitting lowers it). */
    public LegSpec withStandShare(double share) {
        return new LegSpec(hipLocal, outwardLocal, length, homeShare, share, stepShare, power, grip);
    }

    /** The same leg with another power (Leg Power in the controller's screen). */
    public LegSpec withPower(double p) {
        return new LegSpec(hipLocal, outwardLocal, length, homeShare, standShare, stepShare, p, grip);
    }

    /** The same leg with or without a foot that grips (a Grip foot). */
    public LegSpec withGrip(boolean g) {
        return new LegSpec(hipLocal, outwardLocal, length, homeShare, standShare, stepShare, power, g);
    }

    public double upper() { return length * LocomotionTuning.UPPER_SHARE; }
    public double lower() { return length - upper(); }
    public double standHeight() { return length * standShare; }
    public double homeRadius() { return length * homeShare; }
    public double maxReach() { return length * LocomotionTuning.MAX_REACH; }
    public double stepTrigger() { return length * stepShare; }
    public double stepHeight() { return length * LocomotionTuning.STEP_HEIGHT; }
}
