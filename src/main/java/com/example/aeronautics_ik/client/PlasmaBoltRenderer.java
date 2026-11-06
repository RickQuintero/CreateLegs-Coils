package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.entity.PlasmaBoltEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** A bolt is two crossed glowing quads along its flight, like a tracer: bright from every side, and cheap. */
public class PlasmaBoltRenderer extends EntityRenderer<PlasmaBoltEntity> {

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "textures/entity/plasma_bolt.png");
    private static final int FULL_BRIGHT = 15 << 20 | 15 << 4;
    private static final float LENGTH = 1.5f, HALF_WIDTH = 0.22f;

    public PlasmaBoltRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(PlasmaBoltEntity bolt, float yaw, float partialTick, PoseStack ps, MultiBufferSource buf, int light) {
        Vec3 v = bolt.getDeltaMovement();
        if (v.lengthSqr() < 1e-6) return;
        ps.pushPose();
        ps.translate(0, bolt.getBbHeight() / 2, 0);
        ps.mulPose(Axis.YP.rotation((float) Math.atan2(v.x, v.z)));
        ps.mulPose(Axis.XP.rotation((float) -Math.atan2(v.y, Math.sqrt(v.x * v.x + v.z * v.z))));
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        for (int i = 0; i < 2; i++) {
            quad(ps, vc);
            ps.mulPose(Axis.ZP.rotationDegrees(90));
        }
        ps.popPose();
        super.render(bolt, yaw, partialTick, ps, buf, light);
    }

    /** Both sides, so it never shows edge-on as nothing. */
    private static void quad(PoseStack ps, VertexConsumer vc) {
        float w = HALF_WIDTH, l = LENGTH;
        vertex(ps, vc, -w, -l, 0, 0);
        vertex(ps, vc, w, -l, 1, 0);
        vertex(ps, vc, w, 0, 1, 1);
        vertex(ps, vc, -w, 0, 0, 1);
        vertex(ps, vc, -w, 0, 0, 1);
        vertex(ps, vc, w, 0, 1, 1);
        vertex(ps, vc, w, -l, 1, 0);
        vertex(ps, vc, -w, -l, 0, 0);
    }

    private static void vertex(PoseStack ps, VertexConsumer vc, float x, float z, float u, float v) {
        vc.addVertex(ps.last(), x, 0, z).setColor(255, 255, 255, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(ps.last(), 0, 1, 0);
    }

    @Override
    public ResourceLocation getTextureLocation(PlasmaBoltEntity bolt) {
        return TEXTURE;
    }
}
