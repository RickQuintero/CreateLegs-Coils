package com.example.aeronautics_ik.locomotion;

/**
 * Every tuning value of the walking system, in one place.
 *
 * Nothing here is in absolute units of a particular ship: lengths are fractions of a leg's length and forces come
 * from the ship's own mass and gravity, so the same values work for a small walker and a large one.
 */
public final class LocomotionTuning {

    private LocomotionTuning() {}

    // ── Leg geometry (fractions of the leg's total length) ──────────────────

    /** Hip height above the foothold while standing. */
    public static final double STAND_HEIGHT = 0.55;
    /** How far out from the hip, sideways, the foot rests. */
    public static final double HOME_RADIUS = 0.45;
    /** A foot further than this from its hip is overstretched and no longer supports the ship. */
    public static final double MAX_REACH = 0.97;
    /** Upper leg share of the total length (the rest is the lower leg). */
    public static final double UPPER_SHARE = 0.5;
    /** Default leg length in blocks when it can't be measured (no ground under the hip). */
    public static final double DEFAULT_LEG_LENGTH = 4.0;
    /** Lengths a leg can be set to by hand (blocks). */
    public static final double MIN_LEG_LENGTH = 1.0;
    public static final double MAX_LEG_LENGTH = 64.0;
    /** Range an Auto (measured) length is kept in, as before longer legs could be set by hand. */
    public static final double AUTO_MIN_LEG_LENGTH = 1.5;
    public static final double AUTO_MAX_LEG_LENGTH = 16.0;

    // ── Humanoid legs (Humanoid Brain Controller): same planner, human proportions ──

    /**
     * Hip height above the foothold while standing: legs nearly straight, knees softly bent. Must stay under
     * MAX_REACH × COMFORT_REACH (0.82) so the foot under the hip is a comfortable foothold.
     */
    public static final double HUMANOID_STAND_HEIGHT = 0.75;
    // -- Leg power --

    /** Leg Power range (multiples of MAX_LEG_LOAD). 1 is how legs always were. */
    public static final double MIN_LEG_POWER = 0.25;
    public static final double MAX_LEG_POWER = 10.0;
    /**
     * The required-power readout is each leg's need averaged over about this long (seconds), counting zero while it
     * is lifted: what it carries over its steps, not the brief peaks when few feet are down (a short cap costs
     * nothing visible; a sustained one makes the ship sag).
     */
    public static final double REQUIRED_POWER_SECONDS = 1.0;

    /** Feet rest straight under the hips, not out to the side. */
    public static final double HUMANOID_HOME_RADIUS = 0.0;
    /**
     * A humanoid foot re-steps once it's this share of the leg away from its spot (insect legs: STEP_TRIGGER). Feet
     * under the hips can't wander the way splayed insect feet can: 0.2 is 1.2 blocks on a 6-block leg, less than the
     * usual hip spacing, so a foot never settles under the other hip.
     */
    public static final double HUMANOID_STEP_TRIGGER = 0.2;

    // ── Sitting (Locomotion Core, redstone from below) ──────────────────────

    /** While sitting, the hull's lowest block hovers this far above the ground (blocks): a jump gets a player on. */
    public static final double SIT_CLEARANCE = 0.15;
    /** Legs never fold the hips lower than this fraction of their length (both leg solvers reach down to 5%). */
    public static final double SIT_MIN_SHARE = 0.06;
    /** Hip height (fraction of the leg) to sit at when the hull's height isn't known. */
    public static final double SIT_FALLBACK_SHARE = 0.25;
    /** How fast it sits down and stands up: share of the way per second (1.5 s down, 2 s up). */
    public static final double SIT_DOWN_RATE = 1 / 1.5;
    public static final double STAND_UP_RATE = 1 / 2.0;
    /** After the sit signal ends, it stays down at least this long (ticks): 5 seconds. */
    public static final int SIT_HOLD_TICKS = 100;
    /** Measured hip height ÷ this = leg length, so the ship stands at the height it was built at. */
    public static final double AUTO_LENGTH_FROM_HEIGHT = STAND_HEIGHT;

    // ── Foot placement ──────────────────────────────────────────────────────

    /** Feet are placed where the hip will be this many seconds from now. */
    public static final double LEAD_SECONDS = 0.1;
    /** The lead never moves the foot more than this fraction of the leg length. */
    public static final double MAX_LEAD = 0.5;
    /**
     * While moving, feet are also placed this fraction of a stride ahead, so each foot sweeps from in front of the
     * hip to behind it while planted: longer strides from the same leg.
     */
    public static final double STANCE_AHEAD = 0.5;
    /**
     * The half-stride lead grows smoothly from nothing when standing to its full size at this hip speed (leg lengths
     * per second), so footholds never jump as the ship starts, stops or creeps.
     */
    public static final double FULL_STRIDE_SPEED = 0.25;
    /**
     * New footholds are chosen within this fraction of the leg's reach when possible, so a planted foot has room to
     * drift before the leg is stretched (on slopes the downhill legs would otherwise start almost straight).
     */
    public static final double COMFORT_REACH = 0.85;
    /** A planted leg stretched past this fraction of its reach wants to step, as urgently as a full stride at reach. */
    public static final double STRETCH_TRIGGER = 0.92;
    /** Foothold search: fractions of the home offset to try, outward first, ending almost under the hip. */
    public static final double[] PULL_IN = {1.0, 0.8, 0.6, 0.4, 0.2, 0.05};
    /** The foothold ray starts this far above hip height and ends this far below it (× leg length). */
    public static final double CAST_ABOVE = 0.3;
    public static final double CAST_BELOW = 1.2;

    // ── Stepping ────────────────────────────────────────────────────────────

    /** Horizontal drift of a planted foot from its foothold (× leg length) before the leg wants to step. */
    public static final double STEP_TRIGGER = 0.38;
    /** Foot lift at the top of a step (× leg length). */
    public static final double STEP_HEIGHT = 0.18;
    /** Step duration in seconds: base + per block of leg length, shortened while the body moves fast. */
    public static final double STEP_TIME_BASE = 0.16;
    public static final double STEP_TIME_PER_BLOCK = 0.05;
    public static final double STEP_TIME_MIN = 0.15;
    /** A step in progress follows its foothold if that moves more than this many blocks. */
    public static final double STEP_RETARGET = 0.3;
    /** Centre of mass must stay this far (× mean leg length) inside the planted feet for a leg to lift. */
    public static final double BALANCE_MARGIN = 0.06;
    /**
     * Two feet down (a trot): the centre of mass may be at most this far (× mean leg length) from the line between
     * them, and between 15% and 85% of the way along it. The springs and upright correction hold the body level
     * for the moment a diagonal pair is in the air.
     */
    public static final double LINE_TOLERANCE = 0.25;
    public static final double LINE_END_MARGIN = 0.15;
    /**
     * Once a group's need passes this, the body starts swaying over the other feet while it keeps walking, so the
     * weight is already there when the group wants to lift (a walking animal's side-to-side sway).
     */
    public static final double PRE_SHIFT_NEED = 0.5;
    /** A group waiting for its weight shift keeps its turn until it steps, unless its need falls below this (the ship stopped or turned away). */
    public static final double KEEP_TURN_NEED = 0.25;

    // ── Support and balance (frequencies in Hz, ratios unitless) ────────────

    /** Vertical "suspension" of the planted legs: natural frequency and damping ratio of the whole ship. */
    public static final double SUPPORT_HZ = 1.6;
    public static final double SUPPORT_DAMPING = 0.9;
    /** A single leg never pushes more than this many times its share of the ship's weight. */
    public static final double MAX_LEG_LOAD = 3.0;

    /** Feet that must be gripping for a climbing ship to hold on fully; with fewer it starts to slip off. */
    public static final int CLIMB_HOLD_FEET = 2;
    /** Fewest legs a ship can climb on: one lifts at a time, and the rest must hold. */
    public static final int CLIMB_MIN_LEGS = 4;
    /** How fast the climbing frame turns toward the surface under the feet (degrees per second). */
    public static final double CLIMB_TURN_DEG = 30;
    /** A foot's pad, as a share of the leg's length: how far round a foothold the ground is checked for a lip. */
    public static final double FOOT_PAD = 0.15;
    /** Ground around a foothold may differ in height by this much (blocks) and still count as flat. */
    public static final double FOOT_FLAT_TOLERANCE = 0.3;
    /** The frame is rounding a corner while the feet's surfaces are this far from it (degrees). */
    public static final double CLIMB_CORNER_DEG = 8;
    /** Pace while rounding a corner: a long-legged ship walks fast, and the frame turns at a fixed rate. */
    public static final double CLIMB_CORNER_PACE = 0.25;
    /** Within this of world up with every foot on level ground, the ship is simply walking again (degrees). */
    public static final double CLIMB_END_DEG = 1;
    /** How squarely a surface must face the heading for a gripping foot to take it (cosine). */
    public static final double GRIP_FACING = 0.5;
    /** How far past an edge's surface a foot looks round it, as a share of the leg's length. */
    public static final double GRIP_WRAP_DEPTH = 0.15;
    /** How fast the hold learns its correction (1/s²): about critically damped against IDLE_TRACTION_RATE. */
    public static final double CLIMB_TRIM_RATE = 0.5;
    /** The largest correction the hold may learn, as a share of gravity. */
    public static final double CLIMB_TRIM_MAX = 0.1;
    /** Faster than this (blocks/s) isn't a creep: Sable reports velocity spikes when a ship is placed or woken. */
    public static final double CLIMB_TRIM_MAX_SPEED = 0.5;
    /** How quickly planted feet pull the body toward the commanded velocity (per second). */
    public static final double TRACTION_RATE = 4.0;
    /** Same, with no Locomotion Core: feet only resist drifting, so coils and propellers can still move the ship. */
    public static final double IDLE_TRACTION_RATE = 1.5;
    /** Horizontal grip per unit of vertical load (friction coefficient). */
    public static final double FRICTION = 0.9;
    /** Levelling: how firmly the feet hold the body level (natural frequency of the tilt, damping ratio). */
    public static final double LEVEL_HZ = 1.2;
    /** Levelling with a Locomotion Core in command: firmer, so a walking ship holds level on uneven ground. */
    public static final double CORE_LEVEL_HZ = 2.0;
    public static final double LEVEL_DAMPING = 1.0;
    /**
     * Share of the levelling the feet can't provide (e.g. tipping about the line between two feet in a trot) that is
     * applied anyway as a direct torque, the way a gyroscope would. 0 = pure legs, 1 = never tips.
     */
    public static final double LEVEL_ASSIST = 0.5;
    /**
     * Ships with this many legs or fewer can't lift a foot without the rest tipping them (any two feet of a tripod
     * sit well off to one side of its centre of mass), so they step dynamically: one leg at a time, no weight shift,
     * and the levelling the feet can't give is applied in full.
     */
    public static final int DYNAMIC_MAX_LEGS = 3;
    /** Tilts smaller than this aren't corrected (only damped): no constant fussing over tiny errors. */
    public static final double LEVEL_DEADBAND_DEG = 0.5;
    /**
     * Righting torque limit, as a lever (x mean leg length) under the ship's weight. Legs push on the ground; they
     * can't twist a ship harder than its weight on a leg-length lever.
     */
    public static final double MAX_LEVEL_ARM = 1.0;
    /**
     * Limit of the direct (gyroscope-like) steadying torque, as a lever (x mean leg length) under the ship's weight.
     * Enough to hold a tripod over two feet for a step, or two legs under a beam balanced over them; not enough to
     * hold a ship whose weight is far outside its feet, which then tips onto its hull instead of being held up by
     * an invisible hand.
     */
    public static final double MAX_ASSIST_ARM = 1.3;
    /**
     * Ships too small to stand on the rest of their feet (see DYNAMIC_MAX_LEGS) lift a leg only while the feet staying
     * down are within this lever (x mean leg length) of the centre of mass, inside what the assist can steady.
     */
    public static final double DYNAMIC_STEP_ARM = 1.2;
    /** Beyond this tilt the ship is falling: levelling starts letting go, and is gone by the give-up tilt. */
    public static final double SAFE_TILT_DEG = 25;
    public static final double GIVE_UP_TILT_DEG = 50;
    /** Strain (see SupportController.Output) at which walking starts slowing, and at which it stops. */
    public static final double STRAIN_SLOW = 0.6;
    public static final double STRAIN_STOP = 1.0;

    // ── Driving (Locomotion Core) ───────────────────────────────────────────

    /** Full-power walking speed, in leg lengths per second. */
    public static final double WALK_SPEED = 0.9;
    /** Full-power turning speed, in radians per second. */
    public static final double TURN_RATE = 0.4;

    // ── Pace governor: the drive slows down when the legs can't keep up ─────

    /**
     * Below this step need (drift ÷ trigger) of the worst planted leg, full pace. Kept above 1 (where a leg steps)
     * so the governor only slows the ship when a leg that should step can't, never before it gets the chance.
     */
    public static final double PACE_FULL_NEED = 1.1;
    /** At this need the drive stops until the legs catch up. */
    public static final double PACE_STOP_NEED = 1.8;
    /** Fraction of the way to the new pace taken each tick. */
    public static final double PACE_SMOOTHING = 0.3;
    /**
     * Grip ships (every leg with a Grip foot) walk at most as fast as legs this long. Speed grows with leg length, so
     * a 24-block-leg ship at half drive reached a lip at 14 blocks/s, far faster than its feet could place themselves.
     */
    public static final double GRIP_SPEED_LEG_CAP = 8;
    /** A grip ship past this tilt (degrees) lets go of its surface and falls back onto it, rather than hang upside down. */
    public static final double GRIP_RELEASE_TILT_DEG = 120;
    /**
     * Grip ships: when the centre of mass is within this share of a balance margin of the feet's edge, the pace drops
     * at once (a lip is ahead) rather than over the smoothing.
     */
    public static final double LIP_BRAKE = 0.5;

    /** Walking speed (blocks/s) for a drive (0..1) on legs of this mean length; grip ships' legs count as at most the cap. */
    public static double walkSpeed(double driveSpeed, double meanLength, boolean gripShip) {
        return driveSpeed * WALK_SPEED * (gripShip ? Math.min(meanLength, GRIP_SPEED_LEG_CAP) : meanLength);
    }

    // ── Weight shift: move the body over the feet that will stay down ───────

    /** The weight shift aims for this many balance margins of depth inside the feet that stay down. */
    public static final double SHIFT_DEPTH = 1.5;
    /** How quickly the centre of mass moves toward its balance point (per second). */
    public static final double SHIFT_RATE = 4.0;
    /** Fastest weight shift, in leg lengths per second. */
    public static final double SHIFT_MAX_SPEED = 0.6;
}
