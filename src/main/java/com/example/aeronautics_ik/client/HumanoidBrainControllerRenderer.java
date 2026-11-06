package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.block.HumanoidBrainControllerBlock;
import com.example.aeronautics_ik.blockentity.HumanoidBrainControllerBlockEntity;
import com.example.aeronautics_ik.ik.StraightIK;
import com.example.aeronautics_ik.locomotion.LocomotionTuning;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;

import java.util.List;

/**
 * Draws a Humanoid Brain Controller's leg: hip (the block) → knee → foot, with the straight-limb solver
 * ({@link StraightIK}): the leg stays straight and as vertical as its foot allows, bending forward at the knee.
 *
 * <p>The foot comes from the server like any leg's ({@link ClientLegs}), brought into the ship's frame through its
 * interpolated pose. Without data the leg stands straight down at its standing height. The mesh is the shared
 * {@link LegMesh} with a forward-pointing sole for the Cube foot; the look comes from the block in front (segments)
 * and behind (knees and foot), since below is where the leg hangs.
 */
public class HumanoidBrainControllerRenderer implements BlockEntityRenderer<HumanoidBrainControllerBlockEntity> {

    public HumanoidBrainControllerRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(HumanoidBrainControllerBlockEntity be, float partialTick, PoseStack ps, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockPos pos = be.getBlockPos();
        if (RenderGuards.stale(be)) return;   // a stale reference: this block is gone
        Pose3dc pose = LegMesh.renderPose(level, pos, partialTick);
        // On a ship the leg is drawn by its proxy entity (so shader packs give it a shadow), once that exists.
        if (pose == null || !LegProxies.drawsLeg(pos)) drawLeg(be, ps, buffers, partialTick, pose);
        LegDebugOverlay.drawIfProbing(ps, buffers, pos, pose, new Vector3d(pos.getX(), pos.getY(), pos.getZ()), partialTick);
    }

    /** Draws the leg into {@code ps}, this block's own frame; see {@link BrainControllerRenderer#drawLeg}. */
    public static void drawLeg(HumanoidBrainControllerBlockEntity be, PoseStack ps, MultiBufferSource buffers, float partialTick,
                               @org.jetbrains.annotations.Nullable Pose3dc pose) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockPos pos = be.getBlockPos();
        Vector3d origin = new Vector3d(pos.getX(), pos.getY(), pos.getZ());

        Vector3d up = pose == null ? new Vector3d(0, 1, 0) : pose.orientation().transformInverse(new Vector3d(0, 1, 0));
        Direction facing = be.getBlockState().getValue(HumanoidBrainControllerBlock.FACING);
        Vector3d forward = new Vector3d(facing.getStepX(), 0, facing.getStepZ());

        ClientLegs.LegView view = ClientLegs.leg(pos);
        double length = view != null ? view.length() : be.legLength();
        Vector3d hip = new Vector3d(0.5, 0.5, 0.5);

        Vector3d foot = null;
        if (view != null && pose != null) {
            Vector3d world = view.foot(partialTick);
            if (world != null) foot = pose.transformPositionInverse(world).sub(origin);
        }
        boolean following = foot != null;
        if (foot == null) foot = new Vector3d(hip).fma(-length * LocomotionTuning.HUMANOID_STAND_HEIGHT, up);   // standing
        foot = LegFootBlend.smooth(pos, foot, following, partialTick);   // no snap between the walking foot and rest

        // Knees bend forward; a foot kicked straight ahead lifts the knee up instead.
        List<Vector3d> joints = StraightIK.solve(hip, foot, be.legConfig().knees(), length, forward, up);

        LegMesh.drawLeg(ps, buffers, level, pose, origin, joints, be.legConfig(), length,
                LegMaterial.of(level, pos.relative(facing), LegMaterial.DEFAULT_SEGMENTS),
                LegMaterial.of(level, pos.relative(facing.getOpposite()), LegMaterial.DEFAULT_JOINTS),
                up, forward, forward, true, null);
    }

    @Override
    public AABB getRenderBoundingBox(HumanoidBrainControllerBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(be.legLength() + 3);
    }

    // Not shouldRenderOffScreen: see BrainControllerRenderer (Sable can keep stale off-screen block entities).

    @Override
    public int getViewDistance() {
        return 128;
    }
}
