package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.TurretBlockEntity;
import com.example.aeronautics_ik.turret.TurretType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Draws a turret's moving head. The base is a plain block model; this adds the yoke (turns with yaw) and the barrel
 * (turns with yaw and pitch), both in the turret's own frame, so the mount rotation is applied once at the top. It also
 * draws the underside of the disc beyond the block, the one part of the base a block model can't light.
 *
 * Inside a block entity renderer the pose is already the ship's when the block is on one. The laser's beam is drawn
 * here too, along the barrel, with vanilla's beacon beam renderer, so it moves with the ship and the head for free.
 */
public class TurretRenderer implements BlockEntityRenderer<TurretBlockEntity> {

    private static final ModelResourceLocation YOKE = model("turret_yoke");
    /** The overhanging part of the disc's bottom: drawn here because in the block model it would get no light (see gen_turret_models.py). */
    private static final ModelResourceLocation UNDERSIDE = model("turret_underside");
    private static final Map<TurretType, ModelResourceLocation> BARRELS = new EnumMap<>(TurretType.class);
    public static final List<ModelResourceLocation> MODELS = new ArrayList<>(List.of(YOKE, UNDERSIDE));

    static {
        for (TurretType t : TurretType.values()) {
            BARRELS.put(t, model("turret_barrel_" + t.id));
            MODELS.add(BARRELS.get(t));
        }
    }

    /** The head pivots here, in block model space. */
    private static final float PIVOT_Y = 10f / 16f;
    private static final int BEAM_COLOUR = 0xFFFFFFFF;    // an unstained beacon's
    private static final float BEAM_RADIUS = 0.11f, GLOW_RADIUS = 0.16f;

    private static ModelResourceLocation model(String name) {
        return new ModelResourceLocation(ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/" + name), "standalone");
    }

    public TurretRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(TurretBlockEntity be, float partialTick, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        if (RenderGuards.stale(be)) return;
        Minecraft mc = Minecraft.getInstance();
        float yaw = Mth.rotLerp(partialTick, be.yawO, be.yaw);
        float pitch = Mth.lerp(partialTick, be.pitchO, be.pitch);
        VertexConsumer solid = buf.getBuffer(RenderType.solid());

        ps.pushPose();
        ps.translate(0.5, 0.5, 0.5);
        ps.mulPose(be.frame().rotation());
        ps.translate(0, PIVOT_Y - 0.5, 0);
        draw(mc, be, ps, solid, UNDERSIDE, light);
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        draw(mc, be, ps, solid, YOKE, light);
        ps.mulPose(Axis.XP.rotationDegrees(pitch));
        draw(mc, be, ps, solid, BARRELS.get(be.type()), light);

        if (be.type() == TurretType.LASER && be.clientFiring && be.clientBeam > 0.1f) beam(be, partialTick, ps, buf);
        ps.popPose();
    }

    /** Models are in block space; here the origin is the pivot. */
    private static void draw(Minecraft mc, TurretBlockEntity be, PoseStack ps, VertexConsumer vc, ModelResourceLocation model, int light) {
        ps.pushPose();
        ps.translate(-0.5, -PIVOT_Y, -0.5);
        mc.getBlockRenderer().getModelRenderer().renderModel(ps.last(), vc, be.getBlockState(), mc.getModelManager().getModel(model),
                1f, 1f, 1f, light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    /** The vanilla beam rises along +Y from a block corner; this stands it on the muzzle, pointing down the barrel. */
    private static void beam(TurretBlockEntity be, float partialTick, PoseStack ps, MultiBufferSource buf) {
        int height = Math.max(1, Mth.ceil(be.clientBeam));
        ps.pushPose();
        ps.translate(0, 0, -be.type().muzzle);
        ps.mulPose(Axis.XP.rotationDegrees(-90));
        ps.scale(1, be.clientBeam / height, 1);        // the renderer only draws whole blocks; fit it to the real length
        ps.translate(-0.5, 0, -0.5);
        BeaconRenderer.renderBeaconBeam(ps, buf, BeaconRenderer.BEAM_LOCATION, partialTick, 1f, be.getLevel().getGameTime(),
                0, height, BEAM_COLOUR, BEAM_RADIUS, GLOW_RADIUS);
        ps.popPose();
    }

    /** Includes the beam's reach while it's on, or a laser would vanish when its block leaves the screen. */
    @Override
    public AABB getRenderBoundingBox(TurretBlockEntity be) {
        double reach = be.clientFiring && be.type() == TurretType.LASER ? be.type().range + 2 : 3;
        return new AABB(be.getBlockPos()).inflate(reach);
    }

    /** Visible as far as the ship it's on. 3 blocks reaches the base and the barrel however the head has turned. */
    @Override
    public boolean shouldRender(TurretBlockEntity be, Vec3 camera) {
        boolean beam = be.clientFiring && be.type() == TurretType.LASER;
        return RenderReach.shouldRender(be, camera, beam ? be.type().range + 2 : 3);
    }

    @Override
    public int getViewDistance() {
        return RenderReach.viewDistance();
    }
}
