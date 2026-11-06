package com.example.aeronautics_ik.turret;

/** Which kinds of entity a turret shoots, as a bit mask (kept in the block entity and sent to its screen). */
public final class TargetFilter {

    public enum Kind { PLAYER, HOSTILE, ANIMAL, OTHER }

    public static final int PLAYERS = 1, HOSTILES = 2, ANIMALS = 4;
    public static final int ALL = PLAYERS | HOSTILES | ANIMALS;
    /** A new turret defends against monsters only, so it never shoots the crew or the livestock by surprise. */
    public static final int DEFAULT = HOSTILES;

    private TargetFilter() {}

    public static boolean accepts(int mask, Kind kind) {
        return switch (kind) {
            case PLAYER -> (mask & PLAYERS) != 0;
            case HOSTILE -> (mask & HOSTILES) != 0;
            case ANIMAL -> (mask & ANIMALS) != 0;
            case OTHER -> false;     // villagers, golems, armour stands: never targets
        };
    }

    public static int sanitize(int mask) {
        return mask & ALL;
    }

    /**
     * True on the ticks a turret looks for targets. {@code slot} is any number that differs between turrets
     * (its position's hash): turrets spread over the interval, so a ship full of them doesn't scan all at once.
     */
    public static boolean scanDue(long gameTime, int slot, int interval) {
        return Math.floorMod(gameTime + slot, (long) interval) == 0;
    }
}
