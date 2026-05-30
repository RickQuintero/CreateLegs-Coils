package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.block.VelocityInterfaceBlock;
import com.example.aeronautics_ik.blockentity.VelocityInterfaceBlockEntity;
import com.example.aeronautics_ik.network.VelocityDataPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * BER for the Velocity Interface block (ENTITYBLOCK_ANIMATED).
 *
 * ENTITYBLOCK_ANIMATED is required so Sable's sub-level renderer dispatches
 * this BER — with MODEL shape, Sable may skip BER dispatch entirely for
 * sub-level block entities.
 *
 * Two render passes:
 *   Pass 1 — block model at world lighting (same as coil/lift pattern).
 *   Pass 2 — velocity text at FULL_BRIGHT on the screen face.
 *
 * Velocity data arrives via VelocityDataPacket every ~3 ticks and is cached
 * here by plot-space BlockPos.  Default "0 km/h" when no packet is received
 * (ship idle or not assembled).
 */
public final class VelocityInterfaceRenderer
        implements BlockEntityRenderer<VelocityInterfaceBlockEntity> {

    // ── Velocity cache ────────────────────────────────────────────────────────
    private static final Map<BlockPos, long[]> VEL_CACHE = new HashMap<>();
    private static final long TTL_MS = 3_000;

    /** Called from VelocityDataPacket.handle() on the game thread. */
    public static void receive(VelocityDataPacket pkt) {
        VEL_CACHE.put(pkt.key(), new long[]{
                Float.floatToRawIntBits(pkt.vx()),
                Float.floatToRawIntBits(pkt.vy()),
                Float.floatToRawIntBits(pkt.vz()),
                System.currentTimeMillis()
        });
    }

    // ── Colours ───────────────────────────────────────────────────────────────
    private static final int   GREEN      = 0xFF00FF41;
    private static final int   GREEN_DIM  = 0xFF005512;
    private static final int   FULL_BRIGHT = 15 << 20 | 15 << 4;
    private static final float SCALE      = 1f / 60f;

    public VelocityInterfaceRenderer(BlockEntityRendererProvider.Context ctx) {}

    // ── BER render ────────────────────────────────────────────────────────────

    @Override
    public void render(VelocityInterfaceBlockEntity be, float partialTick,
                       PoseStack ps, MultiBufferSource buf,
                       int packedLight, int packedOverlay) {
        Minecraft mc = Minecraft.getInstance();

        // ── Pass 1: block model at world lighting ─────────────────────────────
        BakedModel model = mc.getModelManager().getBlockModelShaper()
                .getBlockModel(be.getBlockState());
        mc.getBlockRenderer().getModelRenderer().renderModel(
                ps.last(), buf.getBuffer(RenderType.solid()), be.getBlockState(), model,
                1f, 1f, 1f, packedLight, OverlayTexture.NO_OVERLAY);

        // ── Velocity from cache; default 0 km/h ───────────────────────────────
        long now = System.currentTimeMillis();
        VEL_CACHE.entrySet().removeIf(e -> now - e.getValue()[3] > TTL_MS);

        float vx = 0, vy = 0, vz = 0;
        long[] v = VEL_CACHE.get(be.getBlockPos());
        if (v != null) {
            vx = Float.intBitsToFloat((int) v[0]);
            vy = Float.intBitsToFloat((int) v[1]);
            vz = Float.intBitsToFloat((int) v[2]);
        }
        int spdKmh = Math.round((float) Math.sqrt(vx*vx + vy*vy + vz*vz));

        // ── Pass 2: velocity text on the screen face ──────────────────────────
        // Rotate the text plane to the block's screen face using block-local
        // facing.  The BER PoseStack is already positioned by Sable's renderer.
        Direction facing = be.getBlockState().getValue(VelocityInterfaceBlock.FACING);
        Vector3f southVec  = new Vector3f(0, 0, 1);
        Vector3f facingVec = new Vector3f(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Quaternionf q = new Quaternionf();
        if (southVec.dot(facingVec) < -0.9999f) {
            q.set(0, 1, 0, 0); // antiparallel (NORTH): 180° around Y
        } else {
            q.rotationTo(southVec, facingVec);
        }

        ps.pushPose();
        // Screen element after −4 Z shift: x=[2,14], y=[5,15], z=[10,10.2].
        // Screen face (south face of element) is at z=10.2/16 = 0.6375 block coords.
        // Screen Y centre = (5+15)/2 = 10 model = 0.625 block.
        // Translate to screen centre, then rotate to facing, then step 0.002 past face.
        ps.translate(0.5, 0.625, 0.5);   // X=block centre, Y=screen centre, Z=block centre
        ps.mulPose(q);                    // align to facing direction
        ps.translate(0, 0, 0.1376);      // depth to screen face (0.6375−0.5 = 0.1375) + ε
        ps.scale(SCALE, -SCALE, SCALE);  // font-pixel → block units, flip Y for text

        Font font = mc.font;
        Matrix4f mat = ps.last().pose();

        // Speed line: "28 km/h"
        String spdLine = spdKmh + " km/h";
        float sx = -font.width(spdLine) / 2f;
        font.drawInBatch(spdLine, sx, -font.lineHeight / 2f,
                GREEN, false, mat, buf, Font.DisplayMode.POLYGON_OFFSET, 0, FULL_BRIGHT);

        // Small "SPEED" label above when moving
        if (spdKmh > 0) {
            String label = "SPEED";
            float lx = -font.width(label) / 2f;
            float ly = -font.lineHeight / 2f - font.lineHeight - 1;
            font.drawInBatch(label, lx, ly, GREEN_DIM, false, mat, buf,
                    Font.DisplayMode.POLYGON_OFFSET, 0, FULL_BRIGHT);
        }

        ps.popPose();
    }
}
