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
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Three-mesh pipeline — solid / emission / shader.
 * Solid and emission are static.  All oscillation is in the shader mesh.
 *
 * Solid/emission: [0,1]³ — translate(-0.5,-0.5,-0.5) pivot.
 * Shader mesh:    X[-1.34,1.34] (extends beyond block), Y[0.68,1.19], Z[-1.34,1.34]
 *                 centred at X=Z=0 — translate(0,-0.5,0) pivot.
 */
public class HeavyElectroLiftRenderer
        implements BlockEntityRenderer<HeavyElectroLiftBlockEntity> {

    private static final int FULL_BRIGHT = 15 << 20 | 15 << 4;

    private static final ModelResourceLocation GLOW_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/heavy_electro_lift_glow"), "standalone");
    private static final ModelResourceLocation SHADER_MODEL = new ModelResourceLocation(
            ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/heavy_electro_lift_shader"), "standalone");

    public HeavyElectroLiftRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(HeavyElectroLiftBlockEntity be, float partialTick,
                       PoseStack ps, MultiBufferSource buf,
                       int packedLight, int packedOverlay) {
        if (RenderGuards.stale(be)) return;   // a stale reference: the block is gone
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

        float speed = ElectricArcRenderer.getSpeed(be.getBlockPos());
        float sf    = (float) Math.min(1.0, Math.sqrt(speed / 10.0));
        float freq  = 0.06f + sf * 0.16f;
        double amp  = 0.045 + sf * 0.095;
        float t     = ((float) mc.level.getGameTime() + partialTick) * freq;
        double wave = Math.sin(t) * amp + Math.sin(t * 1.618 + 1.1) * amp * 0.51;
        double lag  = -wave * 0.55;
        int    nx   = facing.getStepX(), ny = facing.getStepY(), nz = facing.getStepZ();

        if (ElectromagneticShaderManager.isIrisActive()) {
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

    /** Solid/emission models in [0,1]³. */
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

    /** Shader model centred at X=0, Z=0. */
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

    // Not shouldRenderOffScreen: Sable can leave off-screen block entities of ships in a stale list when it
    // rebuilds a ship's render data, which drew ghosts of broken blocks.
    /** The machine spans 3×3 blocks around its own. */
    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(HeavyElectroLiftBlockEntity be) {
        return new net.minecraft.world.phys.AABB(be.getBlockPos()).inflate(1.5);
    }
    /** Visible as far as the ship it's on. The disc reaches 1.5 blocks from the block's centre on any facing, plus its wave. */
    @Override public boolean shouldRender(HeavyElectroLiftBlockEntity be, net.minecraft.world.phys.Vec3 camera) {
        return RenderReach.shouldRender(be, camera, 2.5);
    }
    @Override public int getViewDistance() { return RenderReach.viewDistance(); }
}
