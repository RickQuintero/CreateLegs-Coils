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

/**
 * Three-mesh pipeline — solid / emission / shader.
 * All oscillation is exclusively in the shader mesh layer.
 * Solid and emission meshes are static (no displacement).
 *
 * All three meshes are centred at X=0, Z=0 in Blender, so
 * applyFacingRotation uses translate(0,-0.5,0) at end (not -0.5,-0.5,-0.5).
 */
public class SuperconductorRenderer
        implements BlockEntityRenderer<SuperconductorBlockEntity> {

    private static final int FULL_BRIGHT = 15 << 20 | 15 << 4;

    private static final ModelResourceLocation BASE_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/superconductor"), "standalone");
    private static final ModelResourceLocation GLOW_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/superconductor_glow"), "standalone");
    private static final ModelResourceLocation SHADER_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/superconductor_shader"), "standalone");

    public SuperconductorRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(SuperconductorBlockEntity be, float partialTick,
                       PoseStack ps, MultiBufferSource buf,
                       int packedLight, int packedOverlay) {
        Minecraft mc = Minecraft.getInstance();
        Direction facing = be.getBlockState().getValue(BlockStateProperties.FACING);

        // ── Pass 1: solid mesh at world lighting ──────────────────────────────
        BakedModel baseModel = mc.getModelManager().getModel(BASE_MODEL);
        ps.pushPose();
        applyFacingRotation(ps, facing, 1.002f);
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), be.getBlockState(), baseModel,
                1f, 1f, 1f, packedLight, OverlayTexture.NO_OVERLAY);
        ps.popPose();

        // ── Pass 2: emission mesh, static, FULL_BRIGHT ────────────────────────
        BakedModel glowModel = mc.getModelManager().getModel(GLOW_MODEL);
        ps.pushPose();
        applyFacingRotation(ps, facing, 1.002f);
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.translucent()), be.getBlockState(), glowModel,
                1f, 1f, 1f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        ps.popPose();

        // ── Passes 3+: shader mesh — SCALE-BASED pulsing (drumming inside-out) ──
        // Three concentric shells of the shader mesh, each 120° phase-shifted,
        // creating a ripple that radiates outward from the block centre.
        // No translation — the mesh breathes/expands symmetrically in all axes.
        if (mc.level == null) return;
        BakedModel shaderModel = mc.getModelManager().getModel(SHADER_MODEL);

        float PI2_3 = (float)(Math.PI * 2.0 / 3.0);
        float t     = ((float) mc.level.getGameTime() + partialTick) * 0.040f;

        // Shell 1: inner (phase 0)      — white,  scale 0.97→1.05
        float s1 = 1.01f + (float)Math.sin(t)           * 0.04f;
        // Shell 2: middle (phase 120°)  — cyan,   scale 1.04→1.12
        float s2 = 1.08f + (float)Math.sin(t + PI2_3)   * 0.04f;
        // Shell 3: outer (phase 240°)   — magenta, scale 1.11→1.19
        float s3 = 1.15f + (float)Math.sin(t + PI2_3*2) * 0.04f;

        if (ElectromagneticShaderManager.isIrisActive()) {
            ps.pushPose();
            applyFacingRotation(ps, facing, s1);
            mc.getBlockRenderer().getModelRenderer().renderModel(
                    ps.last(), buf.getBuffer(RenderType.translucent()), be.getBlockState(), shaderModel,
                    1f, 1f, 1f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            ps.popPose();

            ps.pushPose();
            applyFacingRotation(ps, facing, s2);
            mc.getBlockRenderer().getModelRenderer().renderModel(
                    ps.last(), buf.getBuffer(RenderType.translucent()), be.getBlockState(), shaderModel,
                    0.30f, 0.65f, 1.00f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            ps.popPose();

            ps.pushPose();
            applyFacingRotation(ps, facing, s3);
            mc.getBlockRenderer().getModelRenderer().renderModel(
                    ps.last(), buf.getBuffer(RenderType.translucent()), be.getBlockState(), shaderModel,
                    0.70f, 0.15f, 0.70f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            ps.popPose();
            return;
        }

        if (!ElectromagneticShaderManager.isReady()) return;

        // EM shader path — same 3-shell scale pattern
        ps.pushPose();
        applyFacingRotation(ps, facing, s1);
        ElectromagneticShaderManager.renderMesh(shaderModel, be.getBlockState(), ps.last(), buf,
                255, 255, 255, ElectromagneticShaderManager.alpha(0.40f));
        ps.popPose();

        ps.pushPose();
        applyFacingRotation(ps, facing, s2);
        ElectromagneticShaderManager.renderMesh(shaderModel, be.getBlockState(), ps.last(), buf,
                64, 210, 255, ElectromagneticShaderManager.alpha(0.32f));
        ps.popPose();

        ps.pushPose();
        applyFacingRotation(ps, facing, s3);
        ElectromagneticShaderManager.renderMesh(shaderModel, be.getBlockState(), ps.last(), buf,
                210, 70, 200, ElectromagneticShaderManager.alpha(0.22f));
        ps.popPose();
    }

    /** Centring for X[-0.5,0.5] / Y[0,1] / Z[-0.5,0.5] meshes. */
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
        ps.translate(0, -0.5, 0);  // Y only — X/Z stay shifted +0.5
    }

    @Override public boolean shouldRenderOffScreen(SuperconductorBlockEntity be) { return true; }
    @Override public int getViewDistance() { return 64; }
}
