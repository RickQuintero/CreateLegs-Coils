package com.example.aeronautics_ik.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.joml.Vector3d;

/**
 * Smooths a drawn leg's foot when it switches between following its IK target (a foot the walking system placed)
 * and hanging in its rest pose (no footing, no data): instead of snapping, the foot fades from where it was drawn to
 * the new target, the same exponential fade as the step corrections ({@link ClientLegs}). Nothing about the IK or
 * the walking state changes; only what's drawn between the two.
 *
 * <p>Time based (the client's game time plus the frame's fraction), so drawing the same leg twice in a frame (the
 * main pass and a shader pack's shadow pass) gives the same foot.
 */
public final class LegFootBlend {

    private static final FootFade FADE = new FootFade();

    private LegFootBlend() {}

    /**
     * @param anchor    the leg's controller
     * @param target    where the foot should be now (block-local): the IK foot, or the rest pose
     * @param following true while {@code target} is the walking system's foot, false for the rest pose
     * @return the foot to draw
     */
    public static Vector3d smooth(BlockPos anchor, Vector3d target, boolean following, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        double now = (mc.level == null ? 0 : mc.level.getGameTime()) + partialTick;
        return FADE.smooth(anchor.immutable(), target, following, now);
    }
}
