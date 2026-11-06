package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.block.BrainControllerBlock;
import com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity;
import com.example.aeronautics_ik.locomotion.LegKinematics;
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
 * Draws a Brain Controller's insect leg: hip (the block) → knees → foot.
 *
 * <p>The server sends where each foot is in the world ({@link ClientLegs}); here it's brought into the ship's own
 * frame through the ship's interpolated render pose, so planted feet stay put on the ground while the ship moves,
 * and the joints are solved locally ({@link LegKinematics#chain}: the two-bone solve for one knee, an even arc for
 * more). A leg with no data (not on a ship, not synced yet) hangs in its resting pose.
 *
 * <p>The mesh ({@link LegMesh}) follows the controller's settings (thickness at root and tip, foot type); its look
 * comes from the blocks around the controller ({@link LegMaterial}): the block below dresses the segments, the block
 * above the knees and foot. With nothing there: iron segments, polished blackstone joints. Each part is lit by the
 * world where it is, and glows if its block glows (Sea Lantern, Glowstone, ...).
 *
 * <p>With a Probe Mover in hand the ship's walking debug picture is drawn too ({@link LegDebugOverlay}).
 */
public class BrainControllerRenderer implements BlockEntityRenderer<BrainControllerBlockEntity> {

    public BrainControllerRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(BrainControllerBlockEntity be, float partialTick, PoseStack ps, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockPos pos = be.getBlockPos();
        if (be.isRemoved() || level.getBlockEntity(pos) != be) return;   // a stale reference: this block is gone
        Pose3dc pose = LegMesh.renderPose(level, pos, partialTick);
        // On a ship the leg is drawn by its proxy entity (so shader packs give it a shadow), once that exists.
        if (pose == null || !LegProxies.drawsLeg(pos)) drawLeg(be, ps, buffers, partialTick, pose);
        LegDebugOverlay.drawIfProbing(ps, buffers, pos, pose, new Vector3d(pos.getX(), pos.getY(), pos.getZ()), partialTick);
    }

    /**
     * Draws the leg into {@code ps}, which must be this block's own frame (ship-local, block origin), as a block
     * entity renderer gets it. {@code pose} is the ship's render pose, or null in the world.
     */
    public static void drawLeg(BrainControllerBlockEntity be, PoseStack ps, MultiBufferSource buffers, float partialTick,
                               @org.jetbrains.annotations.Nullable Pose3dc pose) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockPos pos = be.getBlockPos();
        Vector3d origin = new Vector3d(pos.getX(), pos.getY(), pos.getZ());

        // Ship-local directions: up (against gravity, assumed world -Y) and the leg's outward facing.
        Vector3d up = pose == null ? new Vector3d(0, 1, 0) : pose.orientation().transformInverse(new Vector3d(0, 1, 0));
        Direction facing = be.getBlockState().getValue(BrainControllerBlock.FACING);
        Vector3d outward = new Vector3d(facing.getStepX(), 0, facing.getStepZ());

        ClientLegs.LegView view = ClientLegs.leg(pos);
        double length = view != null ? view.length() : be.legLength();
        Vector3d hip = new Vector3d(0.5, 0.5, 0.5);

        Vector3d foot = null;
        Vector3d sole = null;
        if (view != null && pose != null) {
            up = pose.orientation().transformInverse(new Vector3d(view.up()));   // a climbing ship's up is its surface's
            Vector3d world = view.foot(partialTick);
            if (world != null) foot = pose.transformPositionInverse(world).sub(origin);
            Vector3d normal = view.normal(partialTick);
            if (normal != null) sole = pose.orientation().transformInverse(normal);
        }
        boolean following = foot != null;
        if (foot == null) {
            // Resting: hanging out and down, as if standing on air.
            foot = new Vector3d(hip).fma(length * LocomotionTuning.HOME_RADIUS, outward).fma(-length * LocomotionTuning.STAND_HEIGHT, up);
        }
        foot = LegFootBlend.smooth(pos, foot, following, partialTick);   // no snap between the walking foot and rest
        Vector3d pole = new Vector3d(up).fma(0.6, outward).normalize();
        List<Vector3d> joints = LegKinematics.chain(hip, foot, be.knees(), length, pole);

        LegMesh.drawLeg(ps, buffers, level, pose, origin, joints, be.legConfig(), length,
                LegMaterial.below(level, pos), LegMaterial.above(level, pos), up, pole, outward, false, sole);
    }

    /** The leg reaches well outside its block. */
    @Override
    public AABB getRenderBoundingBox(BrainControllerBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(be.legLength() + 3);
    }

    // Not shouldRenderOffScreen: Sable keeps off-screen ("global") block entities of ships in a list it can leave
    // stale when a ship's render data is rebuilt, which drew legs of controllers that had been broken. The inflated
    // bounding box above keeps the leg from being culled while it's in view.

    @Override
    public int getViewDistance() {
        return 128;
    }
}
