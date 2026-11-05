package com.example.aeronautics_ik.locomotion;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * What a leg is: where its hip sits on the ship and which way it points. Everything else derives from its length
 * and two proportions: how far out from the hip the foot rests and how high the hip stands. Insect legs (Brain
 * Controller) use {@link LocomotionTuning#HOME_RADIUS} and {@link LocomotionTuning#STAND_HEIGHT}, splayed out and
 * crouched; humanoid legs rest straight under the hip and stand tall. The planner, gait and balance treat both
 * the same way.
 *
 * @param hipLocal     hip position in ship-local coordinates (the controller's centre)
 * @param outwardLocal direction the leg reaches out (insect) or faces (humanoid), in ship-local coordinates
 * @param length       total leg length in blocks (upper + lower)
 * @param homeShare    how far out from the hip the foot rests, as a fraction of the length
 * @param standShare   hip height above the foothold while standing, as a fraction of the length
 */
public record LegSpec(Vector3dc hipLocal, Vector3dc outwardLocal, double length, double homeShare, double standShare) {

    /** An insect leg: the Brain Controller's proportions. */
    public LegSpec(Vector3dc hipLocal, Vector3dc outwardLocal, double length) {
        this(hipLocal, outwardLocal, length, LocomotionTuning.HOME_RADIUS, LocomotionTuning.STAND_HEIGHT);
    }

    public LegSpec {
        hipLocal = new Vector3d(hipLocal);
        outwardLocal = new Vector3d(outwardLocal).normalize();
        length = Math.max(LocomotionTuning.MIN_LEG_LENGTH, Math.min(LocomotionTuning.MAX_LEG_LENGTH, length));
        homeShare = Math.max(0, homeShare);
        standShare = Math.max(0.2, Math.min(LocomotionTuning.MAX_REACH * LocomotionTuning.COMFORT_REACH, standShare));
    }

    public double upper() { return length * LocomotionTuning.UPPER_SHARE; }
    public double lower() { return length - upper(); }
    public double standHeight() { return length * standShare; }
    public double homeRadius() { return length * homeShare; }
    public double maxReach() { return length * LocomotionTuning.MAX_REACH; }
    public double stepTrigger() { return length * LocomotionTuning.STEP_TRIGGER; }
    public double stepHeight() { return length * LocomotionTuning.STEP_HEIGHT; }
}
