package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.block.AdvancedGyroscopeBlock;
import com.example.aeronautics_ik.blockentity.AdvancedGyroscopeBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Renders the floating inner cube of the Advanced Gyroscope.
 *
 * The outer cage is drawn by the block model.  This renderer adds the inner
 * cube: a 6×6-voxel cube (half-size 0.1875 blocks) centred in the block.
 *
 * When powered  : continuous Y-axis spin at 30°/s, rotor_on texture, fullbright.
 * When unpowered: no rotation, rotor (off) texture, normal ambient light.
 *
 * The spin is always around world Y regardless of the block's FACING — the
 * gyroscope inner cube stays level with the horizon just like the physics does.
 * This works automatically because the BER PoseStack is never pre-rotated by
 * the blockstate model transform.
 */
public class AdvancedGyroscopeRenderer
        implements BlockEntityRenderer<AdvancedGyroscopeBlockEntity> {

    // Texture paths (without .png; engine adds textures/ prefix and .png suffix)
    // entitySolid() needs the full file path: textures/ prefix + .png suffix
    private static final ResourceLocation TEX_OFF =
            ResourceLocation.fromNamespaceAndPath("aeronautics_ik",
                    "textures/block/advanced_gyroscope_rotor.png");
    private static final ResourceLocation TEX_ON  =
            ResourceLocation.fromNamespaceAndPath("aeronautics_ik",
                    "textures/block/advanced_gyroscope_rotor_on.png");

    // Half-size in block space: inner cube occupies [5..11] of 16 voxels
    // → centred at 0.5, half-side = 3/16 = 0.1875
    private static final float S = 0.1875f;

    // Spin rate: 30°/tick (1.5°/tick × 20 ticks/s = 30°/s)
    private static final float DEG_PER_TICK = 1.5f;

    public AdvancedGyroscopeRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(AdvancedGyroscopeBlockEntity be, float partialTick,
                       PoseStack ps, MultiBufferSource buf,
                       int packedLight, int packedOverlay) {

        boolean powered = be.getBlockState().getValue(AdvancedGyroscopeBlock.POWERED);

        float angle = 0f;
        if (powered && be.getLevel() != null) {
            long gt = be.getLevel().getGameTime();
            angle = ((gt + partialTick) * DEG_PER_TICK) % 360f;
        }

        ResourceLocation tex  = powered ? TEX_ON  : TEX_OFF;
        // Fullbright when powered (packed sky=15, block=15 → 0x00F000F0)
        int light = powered ? (15 << 20 | 15 << 4) : packedLight;

        VertexConsumer vc = buf.getBuffer(RenderType.entitySolid(tex));

        ps.pushPose();
        ps.translate(0.5, 0.5, 0.5);                // move to block centre
        ps.mulPose(Axis.YP.rotationDegrees(angle)); // spin around world Y

        PoseStack.Pose pose = ps.last();
        Matrix4f mat = pose.pose();

        // +Y (top)
        quad(vc, mat, pose,  S, S,-S,  -S, S,-S,  -S, S, S,   S, S, S,   0, 1, 0, light);
        // -Y (bottom)
        quad(vc, mat, pose,  S,-S, S,  -S,-S, S,  -S,-S,-S,   S,-S,-S,   0,-1, 0, light);
        // -Z (north)
        quad(vc, mat, pose,  S, S,-S,   S,-S,-S,  -S,-S,-S,  -S, S,-S,   0, 0,-1, light);
        // +Z (south)
        quad(vc, mat, pose, -S, S, S,  -S,-S, S,   S,-S, S,   S, S, S,   0, 0, 1, light);
        // -X (west)
        quad(vc, mat, pose, -S, S,-S,  -S,-S,-S,  -S,-S, S,  -S, S, S,  -1, 0, 0, light);
        // +X (east)
        quad(vc, mat, pose,  S, S, S,   S,-S, S,   S,-S,-S,   S, S,-S,   1, 0, 0, light);

        ps.popPose();
    }

    private static void quad(VertexConsumer vc, Matrix4f mat, PoseStack.Pose pose,
                              float x0, float y0, float z0,
                              float x1, float y1, float z1,
                              float x2, float y2, float z2,
                              float x3, float y3, float z3,
                              float nx, float ny, float nz,
                              int light) {
        int ol = OverlayTexture.NO_OVERLAY;
        vc.addVertex(mat,x0,y0,z0).setColor(255,255,255,255).setUv(0f,0f).setOverlay(ol).setLight(light).setNormal(pose,nx,ny,nz);
        vc.addVertex(mat,x1,y1,z1).setColor(255,255,255,255).setUv(0f,1f).setOverlay(ol).setLight(light).setNormal(pose,nx,ny,nz);
        vc.addVertex(mat,x2,y2,z2).setColor(255,255,255,255).setUv(1f,1f).setOverlay(ol).setLight(light).setNormal(pose,nx,ny,nz);
        vc.addVertex(mat,x3,y3,z3).setColor(255,255,255,255).setUv(1f,0f).setOverlay(ol).setLight(light).setNormal(pose,nx,ny,nz);
    }
}
