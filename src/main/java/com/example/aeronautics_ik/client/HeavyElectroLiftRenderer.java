package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.HeavyElectroLiftBlockEntity;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public class HeavyElectroLiftRenderer
        implements BlockEntityRenderer<HeavyElectroLiftBlockEntity> {

    private static final int FULL_BRIGHT = 15 << 20 | 15 << 4;

    private static final ModelResourceLocation GLOW_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/heavy_electro_lift_glow"), "standalone");

    public HeavyElectroLiftRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(HeavyElectroLiftBlockEntity be, float partialTick,
                       PoseStack ps, MultiBufferSource buf,
                       int packedLight, int packedOverlay) {
        Minecraft mc = Minecraft.getInstance();

        // Pass 1: full model at world lighting
        BakedModel onModel = mc.getModelManager().getBlockModelShaper()
                .getBlockModel(be.getBlockState());
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), be.getBlockState(), onModel,
                1f, 1f, 1f, packedLight, OverlayTexture.NO_OVERLAY);

        // Pass 2: glow-only model at FULL_BRIGHT
        BakedModel glowModel = mc.getModelManager().getModel(GLOW_MODEL);
        ps.pushPose();
        applyFacingRotation(ps, be.getBlockState().getValue(BlockStateProperties.FACING));
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), be.getBlockState(), glowModel,
                1f, 1f, 1f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        ps.popPose();

        // Passes 3 & 4: wobbling phantom ghost layers (existing Java-based oscillation)
        if (mc.level != null) {
            renderGhostLayers(mc, ps, buf, be.getBlockState(), glowModel, partialTick, be.getBlockPos());
        }

        // EM shader passes on the actual glow mesh
        if (!ElectromagneticShaderManager.isReady() || mc.level == null) return;
        Direction facing    = be.getBlockState().getValue(BlockStateProperties.FACING);
        float     speed     = ElectricArcRenderer.getSpeed(be.getBlockPos());
        float     intensity = (float) Math.min(1.0, Math.sqrt(speed / 10.0));

        int baseA = ElectromagneticShaderManager.alpha(Math.max(0.40f, intensity));
        ps.pushPose();
        applyFacingRotation(ps, facing);
        ElectromagneticShaderManager.renderMesh(glowModel, be.getBlockState(), ps.last(), buf,
                255, 255, 255, baseA);
        ps.popPose();

        if (intensity > 0.01f) {
            float sf   = intensity;
            float freq = 0.06f + sf * 0.16f;
            double amp = 0.07 + sf * 0.12;
            float t    = ((float) mc.level.getGameTime() + partialTick) * freq;
            double wave = Math.sin(t) * amp + Math.sin(t * 1.618f + 1.1f) * amp * 0.51;
            int nx = facing.getStepX(), ny = facing.getStepY(), nz = facing.getStepZ();

            ps.pushPose();
            ps.translate(nx * wave, ny * wave, nz * wave);
            applyFacingRotation(ps, facing);
            ElectromagneticShaderManager.renderMesh(glowModel, be.getBlockState(), ps.last(), buf,
                    64, 204, 255, ElectromagneticShaderManager.alpha(intensity * 0.50f));
            ps.popPose();

            double lag = -wave * 0.55;
            ps.pushPose();
            ps.translate(nx * lag, ny * lag, nz * lag);
            applyFacingRotation(ps, facing);
            ElectromagneticShaderManager.renderMesh(glowModel, be.getBlockState(), ps.last(), buf,
                    217, 64, 191, ElectromagneticShaderManager.alpha(intensity * 0.38f));
            ps.popPose();
        }
    }

    private static void renderGhostLayers(Minecraft mc, PoseStack ps, MultiBufferSource buf,
                                           BlockState state, BakedModel glowModel,
                                           float partialTick, BlockPos blockPos) {
        Direction facing = state.getValue(BlockStateProperties.FACING);
        double nx = facing.getStepX();
        double ny = facing.getStepY();
        double nz = facing.getStepZ();

        float speed = ElectricArcRenderer.getSpeed(blockPos);
        float sf = (float) Math.min(1.0, Math.sqrt(speed / 10.0));

        float freq = 0.06f + sf * 0.16f;
        double amp1 = 0.045 + sf * 0.095;
        double amp2 = amp1 * 0.51;

        float t = (mc.level.getGameTime() + partialTick) * freq;
        double offset = Math.sin(t) * amp1 + Math.sin(t * 1.618 + 1.1) * amp2;

        // Ghost 1: forward phase, blue/cyan tint
        ps.pushPose();
        ps.translate(nx * offset, ny * offset, nz * offset);
        applyFacingRotation(ps, facing);
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), state, glowModel,
                0.40f, 0.70f, 1.00f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        ps.popPose();

        // Ghost 2: lagging, magenta/pink tint
        double lag = -offset * 0.55;
        ps.pushPose();
        ps.translate(nx * lag, ny * lag, nz * lag);
        applyFacingRotation(ps, facing);
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), state, glowModel,
                0.85f, 0.38f, 0.65f, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    private static void applyFacingRotation(PoseStack ps, Direction facing) {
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

    @Override
    public boolean shouldRenderOffScreen(HeavyElectroLiftBlockEntity be) { return true; }

    @Override
    public int getViewDistance() { return 64; }
}
