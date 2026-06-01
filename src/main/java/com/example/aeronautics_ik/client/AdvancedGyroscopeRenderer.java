package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.block.AdvancedGyroscopeBlock;
import com.example.aeronautics_ik.blockentity.AdvancedGyroscopeBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Two-pass OBJ renderer for the Advanced Gyroscope.
 *
 * Pass 1: outer shell (advanced_gyroscope.obj) — static, facing-rotated, world lighting.
 *         The blockstate is intentionally empty; the BER owns all rendering.
 * Pass 2: central rotor (advanced_gyroscope_glow.obj) — spins on world Y at 30 deg/s,
 *         FULL_BRIGHT emissive, only when POWERED=true.
 *
 * Both OBJs are centred at X=0, Z=0, Y=[0,1] — same pivot convention as Superconductor.
 * The rotor stays world-aligned (no facing rotation), identical to the old inner cube.
 */
public class AdvancedGyroscopeRenderer
        implements BlockEntityRenderer<AdvancedGyroscopeBlockEntity> {

    private static final int FULL_BRIGHT = 15 << 20 | 15 << 4;
    private static final float DEG_PER_TICK = 1.5f;

    private static final ModelResourceLocation SHELL_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/advanced_gyroscope"), "standalone");
    private static final ModelResourceLocation GLOW_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/advanced_gyroscope_glow"), "standalone");

    public AdvancedGyroscopeRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(AdvancedGyroscopeBlockEntity be, float partialTick,
                       PoseStack ps, MultiBufferSource buf,
                       int packedLight, int packedOverlay) {
        Minecraft mc = Minecraft.getInstance();
        boolean powered = be.getBlockState().getValue(AdvancedGyroscopeBlock.POWERED);
        Direction facing = be.getBlockState().getValue(BlockStateProperties.FACING);

        // Pass 1: outer shell — static, facing-rotated, always visible, world lighting.
        BakedModel shellModel = mc.getModelManager().getModel(SHELL_MODEL);
        ps.pushPose();
        applyFacingRotation(ps, facing, 1.002f);
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), be.getBlockState(), shellModel,
                1f, 1f, 1f, packedLight, OverlayTexture.NO_OVERLAY);
        ps.popPose();

        // Pass 2: spinning rotor — only when powered, world-Y spin, FULL_BRIGHT.
        if (!powered || mc.level == null) return;

        float angle = ((float) mc.level.getGameTime() + partialTick) * DEG_PER_TICK % 360f;

        BakedModel glowModel = mc.getModelManager().getModel(GLOW_MODEL);
        ps.pushPose();
        ps.translate(0.5, 0.5, 0.5);               // pivot to block centre
        ps.mulPose(Axis.YP.rotationDegrees(angle)); // world-Y spin — stays level regardless of facing
        ps.translate(0, -0.5, 0);                   // restore so OBJ Y[0,1] fills block height
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), be.getBlockState(), glowModel,
                1f, 1f, 1f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    /** Same pivot/rotation convention as SuperconductorRenderer — meshes centred at X=0, Z=0, Y=[0,1]. */
    private static void applyFacingRotation(PoseStack ps, Direction facing, float scale) {
        int xRot = 0, yRot = 0;
        switch (facing) {
            case DOWN  -> xRot = 180;
            case NORTH -> xRot = -90;
            case SOUTH -> { xRot = -90; yRot = 180; }
            case WEST  -> { xRot = -90; yRot = -90; }
            case EAST  -> { xRot = -90; yRot = 90;  }
            default    -> { }
        }
        ps.translate(0.5, 0.5, 0.5);
        ps.scale(scale, scale, scale);
        if (yRot != 0) ps.mulPose(Axis.YP.rotationDegrees(yRot));
        if (xRot != 0) ps.mulPose(Axis.XP.rotationDegrees(xRot));
        ps.translate(0, -0.5, 0);
    }

    @Override public boolean shouldRenderOffScreen(AdvancedGyroscopeBlockEntity be) { return true; }
    @Override public int getViewDistance() { return 64; }
}
