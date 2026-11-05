package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity;
import com.example.aeronautics_ik.blockentity.HumanoidBrainControllerBlockEntity;
import com.example.aeronautics_ik.entity.LegProxyEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3d;

/**
 * Draws a ship-mounted leg for its {@link LegProxyEntity}, with the controller's own leg drawing
 * ({@link BrainControllerRenderer#drawLeg}, {@link HumanoidBrainControllerRenderer#drawLeg}), so it's the same leg,
 * now in the shader pack's shadow pass too.
 *
 * <p>The pose stack arrives at the entity (camera relative); the leg drawing expects the controller block's frame on
 * the ship. The ship transform is worked out in doubles relative to the entity (ship plots sit at coordinates around
 * 20 million, far past float precision), from Sable's render pose, the same one Sable draws the ship with.
 */
public class LegProxyRenderer extends EntityRenderer<LegProxyEntity> {

    public LegProxyRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0;
    }

    @Override
    public void render(LegProxyEntity entity, float yaw, float partialTick, PoseStack ps, MultiBufferSource buffers, int light) {
        Level level = entity.level();
        BlockPos anchor = entity.anchor;
        BlockEntity be = level.getBlockEntity(anchor);
        Pose3dc pose = LegMesh.renderPose(level, anchor, partialTick);
        if (pose == null || be == null || be.isRemoved()) return;

        // The block's frame in world space: origin and axes (rotation and scale), relative to where the entity is drawn.
        Vec3 base = entity.getPosition(partialTick);
        Vector3d o = pose.transformPosition(new Vector3d(anchor.getX(), anchor.getY(), anchor.getZ()));
        Vector3d ex = pose.transformPosition(new Vector3d(anchor.getX() + 1, anchor.getY(), anchor.getZ())).sub(o);
        Vector3d ey = pose.transformPosition(new Vector3d(anchor.getX(), anchor.getY() + 1, anchor.getZ())).sub(o);
        Vector3d ez = pose.transformPosition(new Vector3d(anchor.getX(), anchor.getY(), anchor.getZ() + 1)).sub(o);
        Matrix4f frame = new Matrix4f(
                (float) ex.x, (float) ex.y, (float) ex.z, 0,
                (float) ey.x, (float) ey.y, (float) ey.z, 0,
                (float) ez.x, (float) ez.y, (float) ez.z, 0,
                (float) (o.x - base.x), (float) (o.y - base.y), (float) (o.z - base.z), 1);

        ps.pushPose();
        ps.mulPose(frame);
        if (be instanceof BrainControllerBlockEntity b) BrainControllerRenderer.drawLeg(b, ps, buffers, partialTick, pose);
        else if (be instanceof HumanoidBrainControllerBlockEntity h) HumanoidBrainControllerRenderer.drawLeg(h, ps, buffers, partialTick, pose);
        ps.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(LegProxyEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
