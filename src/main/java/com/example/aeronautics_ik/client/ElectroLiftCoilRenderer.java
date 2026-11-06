package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.ElectroLiftCoilBlockEntity;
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
 * Solid and emission are static.  All oscillation is in the shader mesh.
 *
 * Solid model:  [0,1]³ — uses translate(-0.5,-0.5,-0.5) pivot.
 * Emission model: [0,1]³ — same pivot.
 * Shader model:  X[-0.44,0.44], Y[0.35,0.47], Z[-0.44,0.44]  (centred at X=Z=0)
 *                — uses translate(0,-0.5,0) pivot (same as superconductor).
 */
public class ElectroLiftCoilRenderer
        implements BlockEntityRenderer<ElectroLiftCoilBlockEntity> {

    private static final int FULL_BRIGHT = 15 << 20 | 15 << 4;

    private static final ModelResourceLocation GLOW_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/electro_lift_coil_glow"), "standalone");
    private static final ModelResourceLocation SHADER_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/electro_lift_coil_shader"), "standalone");

    public ElectroLiftCoilRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(ElectroLiftCoilBlockEntity be, float partialTick,
                       PoseStack ps, MultiBufferSource buf,
                       int packedLight, int packedOverlay) {
        Minecraft mc = Minecraft.getInstance();
        Direction facing = be.getBlockState().getValue(BlockStateProperties.FACING);

        // ── Pass 1: solid mesh via blockstates (vertices in [0,1]) ────────────
        BakedModel onModel = mc.getModelManager().getBlockModelShaper()
                .getBlockModel(be.getBlockState());
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), be.getBlockState(), onModel,
                1f, 1f, 1f, packedLight, OverlayTexture.NO_OVERLAY);

        // ── Pass 2: emission mesh, static, FULL_BRIGHT ────────────────────────
        BakedModel glowModel = mc.getModelManager().getModel(GLOW_MODEL);
        ps.pushPose();
        applySolidFacingRotation(ps, facing);
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.translucent()), be.getBlockState(), glowModel,
                1f, 1f, 1f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        ps.popPose();

        // ── Passes 3+: shader mesh, oscillates along facing direction ─────────
        if (mc.level == null) return;
        BakedModel shaderModel = mc.getModelManager().getModel(SHADER_MODEL);

        float speed     = ElectricArcRenderer.getSpeed(be.getBlockPos());
        float sf        = (float) Math.min(1.0, Math.sqrt(speed / 10.0));
        float freq      = 0.06f + sf * 0.16f;
        double amp      = 0.045 + sf * 0.095;
        float t         = ((float) mc.level.getGameTime() + partialTick) * freq;
        double wave     = Math.sin(t) * amp + Math.sin(t * 1.618 + 1.1) * amp * 0.51;
        double lag      = -wave * 0.55;
        int    nx       = facing.getStepX(), ny = facing.getStepY(), nz = facing.getStepZ();

        if (ElectromagneticShaderManager.isIrisActive()) {
            // Iris fallback: translucent renderModel
            ps.pushPose();
            applyShaderFacingRotation(ps, facing);
            mc.getBlockRenderer().getModelRenderer().renderModel(
                    ps.last(), buf.getBuffer(RenderType.translucent()), be.getBlockState(), shaderModel,
                    1f, 1f, 1f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            ps.popPose();

            if (sf > 0.01f && RenderReach.near()) {
                ps.pushPose();
                ps.translate(nx * wave, ny * wave, nz * wave);
                applyShaderFacingRotation(ps, facing);
                mc.getBlockRenderer().getModelRenderer().renderModel(
                        ps.last(), buf.getBuffer(RenderType.translucent()), be.getBlockState(), shaderModel,
                        0.35f, 0.65f, 1.00f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                ps.popPose();

                ps.pushPose();
                ps.translate(nx * lag, ny * lag, nz * lag);
                applyShaderFacingRotation(ps, facing);
                mc.getBlockRenderer().getModelRenderer().renderModel(
                        ps.last(), buf.getBuffer(RenderType.translucent()), be.getBlockState(), shaderModel,
                        0.80f, 0.20f, 0.70f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                ps.popPose();
            }
            return;
        }

        if (!ElectromagneticShaderManager.isReady()) return;

        // EM shader path
        ps.pushPose();
        applyShaderFacingRotation(ps, facing);
        ElectromagneticShaderManager.renderMesh(shaderModel, be.getBlockState(), ps.last(), buf,
                255, 255, 255, ElectromagneticShaderManager.alpha(0.40f));
        ps.popPose();

        if (sf > 0.01f && RenderReach.near()) {
            ps.pushPose();
            ps.translate(nx * wave, ny * wave, nz * wave);
            applyShaderFacingRotation(ps, facing);
            ElectromagneticShaderManager.renderMesh(shaderModel, be.getBlockState(), ps.last(), buf,
                    64, 204, 255, ElectromagneticShaderManager.alpha(sf * 0.50f));
            ps.popPose();

            ps.pushPose();
            ps.translate(nx * lag, ny * lag, nz * lag);
            applyShaderFacingRotation(ps, facing);
            ElectromagneticShaderManager.renderMesh(shaderModel, be.getBlockState(), ps.last(), buf,
                    217, 64, 191, ElectromagneticShaderManager.alpha(sf * 0.38f));
            ps.popPose();
        }
    }

    /** Solid/emission models are in [0,1]³ — standard pivot. */
    private static void applySolidFacingRotation(PoseStack ps, Direction facing) {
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
        ps.scale(1.002f, 1.002f, 1.002f);
        if (yRot != 0) ps.mulPose(Axis.YP.rotationDegrees(yRot));
        if (xRot != 0) ps.mulPose(Axis.XP.rotationDegrees(xRot));
        ps.translate(-0.5, -0.5, -0.5);
    }

    /** Shader model centred at X=0, Z=0 — shift +0.5 in X/Z only. */
    private static void applyShaderFacingRotation(PoseStack ps, Direction facing) {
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
        ps.scale(1.002f, 1.002f, 1.002f);
        if (yRot != 0) ps.mulPose(Axis.YP.rotationDegrees(yRot));
        if (xRot != 0) ps.mulPose(Axis.XP.rotationDegrees(xRot));
        ps.translate(0, -0.5, 0);  // Y only
    }

    // Visible as far as the ship it's on; the whole model fits inside its block.
    @Override public boolean shouldRender(ElectroLiftCoilBlockEntity be, net.minecraft.world.phys.Vec3 camera) {
        return RenderReach.shouldRender(be, camera, 1.0);
    }
    @Override public int getViewDistance() { return RenderReach.viewDistance(); }
}
