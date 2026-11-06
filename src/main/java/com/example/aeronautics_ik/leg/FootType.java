package com.example.aeronautics_ik.leg;

/** What's drawn at the end of a procedural leg, on the IK endpoint (the foot the locomotion places). */
public enum FootType {
    /** Nothing: the leg ends in its last segment. */
    NONE,
    /** A flat pad (insect) or a sole pointing forward (humanoid). The default. */
    CUBE,
    /** Two long bars crossed in an X: a simple claw. */
    CLAW,
    /** Talons that bite into a surface: a ship with these on all its legs can climb walls and ceilings. */
    GRIP;

    private static final FootType[] VALUES = values();

    public static FootType of(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : CUBE;
    }

    public FootType next() {
        return VALUES[(ordinal() + 1) % VALUES.length];
    }

    public FootType previous() {
        return VALUES[(ordinal() + VALUES.length - 1) % VALUES.length];
    }

    /** Lang key of its name in the screens. */
    public String key() {
        return "gui.aeronautics_ik.foot." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
