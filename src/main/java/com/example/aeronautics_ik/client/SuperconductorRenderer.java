package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.SuperconductorBlockEntity;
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

public class SuperconductorRenderer
        implements BlockEntityRenderer<SuperconductorBlockEntity> {

    private static final int FULL_BRIGHT = 15 << 20 | 15 << 4;

    private static final ModelResourceLocation BASE_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/superconductor"), "standalone");
    private static final ModelResourceLocation GLOW_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/superconductor_glow"), "standalone");

    public SuperconductorRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(SuperconductorBlockEntity be, float partialTick,
                       PoseStack ps, MultiBufferSource buf,
                       int packedLight, int packedOverlay) {
        Minecraft mc = Minecraft.getInstance();
        Direction facing = be.getBlockState().getValue(BlockStateProperties.FACING);

        // Pass 1: base model at world lighting
        BakedModel baseModel = mc.getModelManager().getModel(BASE_MODEL);
        ps.pushPose();
        applyFacingRotation(ps, facing, 1.002f);
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), be.getBlockState(), baseModel,
                1f, 1f, 1f, packedLight, OverlayTexture.NO_OVERLAY);
        ps.popPose();

        // Pass 2: glow-only model at FULL_BRIGHT
        BakedModel glowModel = mc.getModelManager().getModel(GLOW_MODEL);
        ps.pushPose();
        applyFacingRotation(ps, facing, 1.002f);
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), be.getBlockState(), glowModel,
                1f, 1f, 1f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        ps.popPose();

        if (!ElectromagneticShaderManager.isReady() || mc.level == null) return;

        // intensity from arc packets — superconductor always sends speed=0 so we
        // read it but don't gate the ghost oscillation on it.
        float speed     = ElectricArcRenderer.getSpeed(be.getBlockPos());
        float intensity = (float) Math.min(1.0, Math.sqrt(speed / 10.0));

        // Pass 3: base EM on glow mesh (always visible)
        ps.pushPose();
        applyFacingRotation(ps, facing, 1.002f);
        ElectromagneticShaderManager.renderMesh(glowModel, be.getBlockState(), ps.last(), buf,
                255, 255, 255, ElectromagneticShaderManager.alpha(Math.max(0.40f, intensity)));
        ps.popPose();

        // Passes 4 & 5: outward-expanding ghost rings — always animated, independent of speed.
        // The superconductor never sends speed>0 in its packet, so we use raw game-time
        // for the oscillation.  Two rings pulsing at slightly different rates create a
        // breathing "energy field expanding from the surface" effect.
        float t1 = ((float) mc.level.getGameTime() + partialTick) * 0.040f;
        float t2 = t1 * 0.73f + 1.5f;

        // Ring 1: faster, cyan — scale 1.08 → 1.14 (outer rim wave)
        float scale1 = 1.08f + (float) Math.sin(t1) * 0.06f;
        ps.pushPose();
        applyFacingRotation(ps, facing, scale1);
        ElectromagneticShaderManager.renderMesh(glowModel, be.getBlockState(), ps.last(), buf,
                64, 210, 255, ElectromagneticShaderManager.alpha(0.38f));
        ps.popPose();

        // Ring 2: slower, magenta — scale 1.14 → 1.20 (trailing outer wave)
        float scale2 = 1.14f + (float) Math.sin(t2) * 0.06f;
        ps.pushPose();
        applyFacingRotation(ps, facing, scale2);
        ElectromagneticShaderManager.renderMesh(glowModel, be.getBlockState(), ps.last(), buf,
                210, 70, 200, ElectromagneticShaderManager.alpha(0.28f));
        ps.popPose();
    }

    /**
     * Applies facing rotation + centring for the superconductor OBJ.
     * Vertices: X[-0.5,0.5], Y[0,1], Z[-0.5,0.5] — centre at (0, 0.5, 0).
     * translate(0.5,0.5,0.5) brings the centre to the block mid-point for
     * rotation.  translate(0,-0.5,0) returns only Y; X/Z +0.5 shift stays so
     * the model sits centred in [0,1]³.
     * {@code scale} lets ghost passes expand the mesh outward (e.g. 1.10 = 10% bigger).
     */
    private static void applyFacingRotation(PoseStack ps, Direction facing, float scale) {
        int xRot = 0, yRot = 0;
        switch (facing) {
            case DOWN  -> xRot = 180;
            case NORTH -> xRot = -90;
            case SOUTH -> { xRot = -90; yRot = 180; }
            case WEST  -> { xRot = -90; yRot = 90;  }
            case EAST  -> { xRot = -90; yRot = -90; }
            default    -> { }
        }
        ps.translate(0.5, 0.5, 0.5);
        ps.scale(scale, scale, scale);
        if (yRot != 0) ps.mulPose(Axis.YP.rotationDegrees(yRot));
        if (xRot != 0) ps.mulPose(Axis.XP.rotationDegrees(xRot));
        ps.translate(0, -0.5, 0);
    }

    @Override public boolean shouldRenderOffScreen(SuperconductorBlockEntity be) { return true; }
    @Override public int getViewDistance() { return 64; }
}
