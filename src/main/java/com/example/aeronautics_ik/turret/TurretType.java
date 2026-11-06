package com.example.aeronautics_ik.turret;

/** What differs between the turrets. Lengths are in blocks; speeds are per tick. */
public enum TurretType {

    PLASMA("plasma", 200.0, 9.0, 30.0 / 16),
    LASER("laser", 96.0, 7.0, 30.0 / 16),
    COIL("coil", 10.0, 12.0, 21.0 / 16);

    /** Used for the model names. */
    public final String id;
    public final double range;
    /** How fast the head turns, in degrees per tick. */
    public final double turnSpeed;
    /** From the pivot to the end of the barrel. */
    public final double muzzle;

    public static double longestRange() {
        double longest = 0;
        for (TurretType t : values()) longest = Math.max(longest, t.range);
        return longest;
    }

    TurretType(String id, double range, double turnSpeed, double muzzle) {
        this.id = id;
        this.range = range;
        this.turnSpeed = turnSpeed;
        this.muzzle = muzzle;
    }
}
