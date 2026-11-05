package com.example.aeronautics_ik.leg;

import com.example.aeronautics_ik.locomotion.LegKinematics;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.StreamCodec;

/**
 * A procedural leg's settings, shared by the Brain Controller (insect legs) and the Humanoid Brain Controller.
 * Always valid: every constructor clamps. Only {@code length} reaches the locomotion; the rest is how the leg is
 * drawn.
 *
 * @param length    0 = Auto (measured from the ground when the ship first runs), else 1..64 blocks
 * @param knees     joints along the leg, 1..16
 * @param rootWidth thickness at the hip in pixels (1/16 block), 0 = Auto (from the length, as before)
 * @param tipWidth  thickness at the foot in pixels, 0 = Auto (70% of the root, as before)
 * @param foot      what's drawn on the foot
 * @param power     Leg Power in quarters: how much of the ship this leg may carry, as a multiple of the usual
 *                  limit (4 = 1x, as legs always were; 1..40 = 0.25x..10x)
 */
public record LegConfig(int length, int knees, int rootWidth, int tipWidth, FootType foot, int power) {

    public static final int MIN_LENGTH = 1, MAX_LENGTH = 64;
    public static final int MIN_WIDTH = 1, MAX_WIDTH = 64;
    public static final int MIN_POWER = 1, MAX_POWER = 40, DEFAULT_POWER = 4;
    public static final LegConfig DEFAULT = new LegConfig(0, 1, 0, 0, FootType.CUBE);

    /** A leg at the usual power. */
    public LegConfig(int length, int knees, int rootWidth, int tipWidth, FootType foot) {
        this(length, knees, rootWidth, tipWidth, foot, DEFAULT_POWER);
    }

    /** Old saves stored an index into these length choices. */
    private static final int[] LEGACY_LENGTH_PRESETS = {0, 2, 3, 4, 5, 6, 8, 10, 12, 16};

    public LegConfig {
        length = length <= 0 ? 0 : Math.max(MIN_LENGTH, Math.min(MAX_LENGTH, length));
        knees = Math.max(1, Math.min(LegKinematics.MAX_KNEES, knees));
        rootWidth = rootWidth <= 0 ? 0 : Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, rootWidth));
        tipWidth = tipWidth <= 0 ? 0 : Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, tipWidth));
        if (foot == null) foot = FootType.CUBE;
        power = Math.max(MIN_POWER, Math.min(MAX_POWER, power));
    }

    /** Leg Power as a multiple of the usual limit (1.0 = as always). */
    public double powerFactor() {
        return power / 4.0;
    }

    public LegConfig withLength(int v) { return new LegConfig(v, knees, rootWidth, tipWidth, foot, power); }
    public LegConfig withKnees(int v) { return new LegConfig(length, v, rootWidth, tipWidth, foot, power); }
    public LegConfig withRootWidth(int v) { return new LegConfig(length, knees, v, tipWidth, foot, power); }
    public LegConfig withTipWidth(int v) { return new LegConfig(length, knees, rootWidth, v, foot, power); }
    public LegConfig withFoot(FootType v) { return new LegConfig(length, knees, rootWidth, tipWidth, v, power); }
    public LegConfig withPower(int v) { return new LegConfig(length, knees, rootWidth, tipWidth, foot, v); }

    /** Steps a value through Auto (0) → min … max, clamped at both ends. */
    public static int stepUp(int value, int min, int max) {
        return value <= 0 ? min : Math.min(max, value + 1);
    }

    public static int stepDown(int value, int min) {
        return value <= min ? 0 : value - 1;
    }

    // ── Geometry the renderers use (blocks) ──────────────────────────────────

    /** Thickness at the hip: the set width, or the old automatic one (from the leg length). */
    public double rootThickness(double legLength) {
        return rootWidth > 0 ? rootWidth / 16.0 : Math.max(0.18, Math.min(0.5, legLength * 0.06));
    }

    /** Thickness at the foot: the set width, or 70% of the root (the old taper). */
    public double tipThickness(double legLength) {
        return tipWidth > 0 ? tipWidth / 16.0 : rootThickness(legLength) * 0.7;
    }

    /** Thickness of segment {@code i} of {@code segments}, root to tip. */
    public double segmentThickness(int i, int segments, double legLength) {
        double t = segments <= 1 ? 0 : (double) i / (segments - 1);
        return rootThickness(legLength) + (tipThickness(legLength) - rootThickness(legLength)) * t;
    }

    /** Size of the foot: scaled from the tip so a thin tip gets a small foot (the default equals the old size). */
    public double footScale(double legLength) {
        return tipThickness(legLength) / 0.7;
    }

    // ── NBT ──────────────────────────────────────────────────────────────────

    public void save(CompoundTag tag) {
        tag.putInt("LegLength", length);
        tag.putInt("Knees", knees);
        tag.putInt("RootWidth", rootWidth);
        tag.putInt("TipWidth", tipWidth);
        tag.putInt("Foot", foot.ordinal());
        tag.putInt("Power", power);
    }

    public static LegConfig load(CompoundTag tag) {
        int length = tag.contains("LegLength") ? tag.getInt("LegLength")
                : LEGACY_LENGTH_PRESETS[Math.floorMod(tag.getInt("LegLengthSetting"), LEGACY_LENGTH_PRESETS.length)];
        int knees = tag.contains("Knees") ? tag.getInt("Knees") : 1;
        FootType foot = tag.contains("Foot") ? FootType.of(tag.getInt("Foot")) : FootType.CUBE;
        int power = tag.contains("Power") ? tag.getInt("Power") : DEFAULT_POWER;
        return new LegConfig(length, knees, tag.getInt("RootWidth"), tag.getInt("TipWidth"), foot, power);
    }

    // ── Network ──────────────────────────────────────────────────────────────

    public static final StreamCodec<ByteBuf, LegConfig> STREAM_CODEC = new StreamCodec<>() {
        @Override public LegConfig decode(ByteBuf buf) {
            return new LegConfig(buf.readByte(), buf.readByte(), buf.readUnsignedByte(), buf.readUnsignedByte(), FootType.of(buf.readByte()),
                    buf.readByte());
        }

        @Override public void encode(ByteBuf buf, LegConfig c) {
            buf.writeByte(c.length);
            buf.writeByte(c.knees);
            buf.writeByte(c.rootWidth);
            buf.writeByte(c.tipWidth);
            buf.writeByte(c.foot.ordinal());
            buf.writeByte(c.power);
        }
    };
}
