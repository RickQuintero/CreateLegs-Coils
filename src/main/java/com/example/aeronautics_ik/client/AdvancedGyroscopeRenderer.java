package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.block.AdvancedGyroscopeBlock;
import com.example.aeronautics_ik.blockentity.AdvancedGyroscopeBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;

/**
 * The Advanced Gyroscope, drawn in four parts (meshes from tools/gen_machine_models.py, centred on X = Z = 0 with
 * Y in [0, 1], all sharing one pivot at the gimbal centre):
 * <ul>
 *   <li>frame: base and the two pylons, turned to the block's facing;</li>
 *   <li>outer gimbal ring, on the pylons' pivot (its X axis);</li>
 *   <li>inner gimbal ring, inside it on the perpendicular pivot (Z);</li>
 *   <li>rotor: a flywheel with a white-hot core, spinning on Y.</li>
 * </ul>
 * Powered, the gimbals tumble slowly and the rotor spins fast and glows at full brightness; unpowered, everything
 * rests square and the core is dim. The blockstate model is empty: this renderer owns the look.
 */
public class AdvancedGyroscopeRenderer implements BlockEntityRenderer<AdvancedGyroscopeBlockEntity> {

    private static final int FULL_BRIGHT = 15 << 20 | 15 << 4;
    /** Gimbal centre height, as in the meshes (8.4 px). */
    private static final float PIVOT_Y = 8.4f / 16f;
    private static final float OUTER_DEG_PER_TICK = 0.9f;
    private static final float INNER_DEG_PER_TICK = 1.6f;
    private static final float ROTOR_DEG_PER_TICK = 14f;

    public static final ModelResourceLocation FRAME = model("advanced_gyroscope_frame");
    public static final ModelResourceLocation OUTER = model("advanced_gyroscope_outer");
    public static final ModelResourceLocation INNER = model("advanced_gyroscope_inner");
    public static final ModelResourceLocation CORE = model("advanced_gyroscope_core");
    public static final ModelResourceLocation CORE_ACTIVE = model("advanced_gyroscope_core_active");
    public static final List<ModelResourceLocation> MODELS = List.of(FRAME, OUTER, INNER, CORE, CORE_ACTIVE);

    private static ModelResourceLocation model(String name) {
        return new ModelResourceLocation(ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/" + name), "standalone");
    }

    public AdvancedGyroscopeRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(AdvancedGyroscopeBlockEntity be, float partialTick, PoseStack ps, MultiBufferSource buf,
                       int packedLight, int packedOverlay) {
        if (RenderGuards.stale(be)) return;   // a stale reference: the block is gone
        Minecraft mc = Minecraft.getInstance();
        BlockState state = be.getBlockState();
        boolean powered = state.getValue(AdvancedGyroscopeBlock.POWERED);
        Direction facing = state.getValue(BlockStateProperties.FACING);
        float t = mc.level == null ? 0 : mc.level.getGameTime() + partialTick;
        VertexConsumer vc = buf.getBuffer(RenderType.solid());

        ps.pushPose();
        applyFacingRotation(ps, facing);
        draw(mc, ps, vc, state, FRAME, packedLight);

        // Outer gimbal on X, through the pivot.
        ps.translate(0, PIVOT_Y, 0);
        if (powered) ps.mulPose(Axis.XP.rotationDegrees(t * OUTER_DEG_PER_TICK % 360f));
        ps.translate(0, -PIVOT_Y, 0);
        draw(mc, ps, vc, state, OUTER, packedLight);

        // Inner gimbal on Z, inside the outer one.
        ps.translate(0, PIVOT_Y, 0);
        if (powered) ps.mulPose(Axis.ZP.rotationDegrees(t * INNER_DEG_PER_TICK % 360f));
        ps.translate(0, -PIVOT_Y, 0);
        draw(mc, ps, vc, state, INNER, packedLight);

        // Rotor on Y.
        ps.translate(0, PIVOT_Y, 0);
        if (powered) ps.mulPose(Axis.YP.rotationDegrees(t * ROTOR_DEG_PER_TICK % 360f));
        ps.translate(0, -PIVOT_Y, 0);
        draw(mc, ps, vc, state, powered ? CORE_ACTIVE : CORE, powered ? FULL_BRIGHT : packedLight);
        ps.popPose();
    }

    private static void draw(Minecraft mc, PoseStack ps, VertexConsumer vc, BlockState state, ModelResourceLocation id, int light) {
        BakedModel model = mc.getModelManager().getModel(id);
        mc.getBlockRenderer().getModelRenderer().renderModel(ps.last(), vc, state, model, 1f, 1f, 1f, light, OverlayTexture.NO_OVERLAY);
    }

    /** Meshes are centred at X = Z = 0 with Y in [0, 1]: stand them on the face the block was placed against. */
    private static void applyFacingRotation(PoseStack ps, Direction facing) {
        int xRot = 0, yRot = 0;
        switch (facing) {
            case DOWN -> xRot = 180;
            case NORTH -> xRot = -90;
            case SOUTH -> { xRot = -90; yRot = 180; }
            case WEST -> { xRot = -90; yRot = -90; }
            case EAST -> { xRot = -90; yRot = 90; }
            default -> { }
        }
        ps.translate(0.5, 0.5, 0.5);
        if (yRot != 0) ps.mulPose(Axis.YP.rotationDegrees(yRot));
        if (xRot != 0) ps.mulPose(Axis.XP.rotationDegrees(xRot));
        ps.translate(0, -0.5, 0);
    }

    // Not shouldRenderOffScreen: Sable can leave off-screen block entities of ships in a stale list when it
    // rebuilds a ship's render data, which drew ghosts of broken gyroscopes.

    @Override public int getViewDistance() { return 64; }
}
