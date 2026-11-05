package com.example.aeronautics_ik.leg;

/**
 * A block entity that grows a procedural leg: the Brain Controller (insect) or the Humanoid Brain Controller. The
 * shared screen and packets talk to either through this.
 */
public interface LegController {

    LegConfig legConfig();

    /** The length in use now: the hand-set one, or the measured one under Auto. */
    double legLength();

    /** From the screen: applies (clamped) and syncs to clients. Choosing Auto again re-measures. */
    void configure(LegConfig config);
}
