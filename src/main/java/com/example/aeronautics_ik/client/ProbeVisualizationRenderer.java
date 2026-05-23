package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.network.BrainVisualPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * Renders the procedural IK debug overlay when the player holds a
 * Probe Mover with visualization enabled.
 *
 * Drawn elements:
 *  CYAN   boxes  — each linked bearing's world position
 *  YELLOW box    — probe origin (where raycast fires downward from)
 *  WHITE  box    — ideal foot position (raycast hit on ground)
 *  GREEN  box    — planted foot position (held while grounded)
 *  ORANGE box    — IK target (arc position during a step)
 *  CYAN   lines  — bearing chain from hip → knee → ikTarget
 *  YELLOW line   — probe down-ray from probePos to idealPos
 *  PURPLE dashed — step-range indicator circle around planted pos
 */
@EventBusSubscriber(modid = AeronauticsIK.MOD_ID, value = Dist.CLIENT)
public final class ProbeVisualizationRenderer {

    private record TimedPacket(BrainVisualPacket pkt, long receivedMs) {}

    // Latest data received per brain BlockPos, with receive timestamp for TTL
    private static final Map<BlockPos, TimedPacket> DATA = new HashMap<>();
    private static final long TTL_MS = 2000; // entries older than 2 s are dropped

    /** Called by BrainVisualPacket.handle() on the client thread. */
    public static void receive(BrainVisualPacket pkt) {
        DATA.put(pkt.brainPos(), new TimedPacket(pkt, System.currentTimeMillis()));
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        if (DATA.isEmpty()) return;

        // Evict stale entries (brain removed or viz disabled)
        long now = System.currentTimeMillis();
        DATA.entrySet().removeIf(e -> now - e.getValue().receivedMs > TTL_MS);

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 camPos = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();

        ps.pushPose();
        // Translate so world (0,0,0) = camera; draw geometry at world coords
        ps.translate(-camPos.x, -camPos.y, -camPos.z);

        MultiBufferSource.BufferSource buffers =
                mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        for (TimedPacket tp : DATA.values()) {
            drawBrainOverlay(ps, lines, tp.pkt());
        }

        buffers.endBatch(RenderType.lines());
        ps.popPose();
    }

    /** Maximum line length in blocks before we skip drawing (avoids "ray to infinity" artifacts). */
    private static final double MAX_LINE = 30.0;

    private static void drawBrainOverlay(PoseStack ps, VertexConsumer vc,
                                          BrainVisualPacket pkt) {
        Vec3 hip = pkt.bearingWorldPositions().isEmpty() ? pkt.probePos()
                 : pkt.bearingWorldPositions().get(0);

        // ── Bearing chain boxes (cyan) ────────────────────────────────────────
        for (Vec3 b : pkt.bearingWorldPositions()) {
            drawBox(ps, vc, b, 0.15, 0f, 1f, 1f, 0.8f);
        }

        // ── Lines along the bearing chain (cyan) ─────────────────────────────
        var bearings = pkt.bearingWorldPositions();
        for (int i = 0; i + 1 < bearings.size(); i++) {
            if (bearings.get(i).distanceTo(bearings.get(i + 1)) < MAX_LINE)
                drawLine(ps, vc, bearings.get(i), bearings.get(i + 1), 0f, 1f, 1f, 0.7f);
        }
        // Line from last bearing to IK target — skip if too far (missed raycast)
        if (!bearings.isEmpty()) {
            Vec3 last = bearings.get(bearings.size() - 1);
            if (last.distanceTo(pkt.ikTarget()) < MAX_LINE)
                drawLine(ps, vc, last, pkt.ikTarget(), 0f, 0.8f, 1f, 0.6f);
        }

        // ── IK-predicted knee skeleton (magenta) ──────────────────────────────
        // Shows where the IK solver says the knee joint SHOULD be, based on
        // hipAngle. The C-shape from mirrorKnee is visible here even before the
        // bearings physically reach their targets.
        Vec3 kneeIK = pkt.kneeIK();
        if (hip.distanceTo(kneeIK) < MAX_LINE) {
            drawLine(ps, vc, hip, kneeIK, 1f, 0.2f, 1f, 0.9f);            // hip → knee (magenta)
            drawBox(ps, vc, kneeIK, 0.12, 1f, 0.2f, 1f, 1f);              // knee dot (magenta)
            if (kneeIK.distanceTo(pkt.ikTarget()) < MAX_LINE)
                drawLine(ps, vc, kneeIK, pkt.ikTarget(), 1f, 0.2f, 1f, 0.6f); // knee → foot (dim magenta)
        }

        // ── Probe origin (yellow) — only draw if near the hip ────────────────
        if (hip.distanceTo(pkt.probePos()) < MAX_LINE) {
            drawBox(ps, vc, pkt.probePos(), 0.12, 1f, 1f, 0f, 1f);
            // Down-ray from probe to ideal
            drawLine(ps, vc, pkt.probePos(), pkt.idealPos(), 1f, 1f, 0f, 0.5f);
        }

        // ── Ideal foot position (white) ───────────────────────────────────────
        if (hip.distanceTo(pkt.idealPos()) < MAX_LINE)
            drawBox(ps, vc, pkt.idealPos(), 0.10, 1f, 1f, 1f, 0.9f);

        // ── Planted foot position (green or orange when stepping) ─────────────
        if (hip.distanceTo(pkt.plantedPos()) < MAX_LINE) {
            float pr = pkt.stepping() ? 1f : 0f;
            float pg = pkt.stepping() ? 0.5f : 1f;
            drawBox(ps, vc, pkt.plantedPos(), 0.18, pr, pg, 0f, 1f);
        }

        // ── IK target during step arc (orange cross) ──────────────────────────
        if (pkt.stepping() && hip.distanceTo(pkt.ikTarget()) < MAX_LINE) {
            drawBox(ps, vc, pkt.ikTarget(), 0.14, 1f, 0.4f, 0f, 1f);
            if (pkt.plantedPos().distanceTo(pkt.ikTarget()) < MAX_LINE)
                drawLine(ps, vc, pkt.plantedPos(), pkt.ikTarget(), 1f, 0.4f, 0f, 0.7f);
        }

        // ── Step range circle around planted foot (purple, XZ plane) ─────────
        drawCircleXZ(ps, vc, pkt.plantedPos(), 2.0, 0.7f, 0.0f, 1f, 0.5f);
    }

    // ── Primitive drawing helpers ─────────────────────────────────────────────

    private static void drawBox(PoseStack ps, VertexConsumer vc,
                                 Vec3 centre, double halfSize,
                                 float r, float g, float b, float a) {
        double h = halfSize;
        AABB box = new AABB(
                centre.x - h, centre.y - h, centre.z - h,
                centre.x + h, centre.y + h, centre.z + h);
        renderLineBox(ps, vc, box, r, g, b, a);
    }

    private static void drawCircleXZ(PoseStack ps, VertexConsumer vc,
                                      Vec3 centre, double radius,
                                      float r, float g, float b, float a) {
        int segments = 24;
        double y = centre.y + 0.05; // slight Y offset so it doesn't z-fight with ground
        for (int i = 0; i < segments; i++) {
            double a1 = 2 * Math.PI * i / segments;
            double a2 = 2 * Math.PI * (i + 1) / segments;
            drawLine(ps, vc,
                    new Vec3(centre.x + Math.cos(a1) * radius, y, centre.z + Math.sin(a1) * radius),
                    new Vec3(centre.x + Math.cos(a2) * radius, y, centre.z + Math.sin(a2) * radius),
                    r, g, b, a);
        }
    }

    private static void drawLine(PoseStack ps, VertexConsumer vc,
                                  Vec3 from, Vec3 to,
                                  float r, float g, float b, float a) {
        Matrix4f mat = ps.last().pose();
        // In MC 1.21.1, setNormal takes PoseStack.Pose (ps.last()), not Matrix3f.
        PoseStack.Pose pose = ps.last();
        Vec3 dir = to.subtract(from);
        double len = dir.length();
        if (len < 1e-6) return;
        float nx = (float)(dir.x / len);
        float ny = (float)(dir.y / len);
        float nz = (float)(dir.z / len);

        vc.addVertex(mat, (float)from.x, (float)from.y, (float)from.z)
          .setColor(r, g, b, a)
          .setNormal(pose, nx, ny, nz);
        vc.addVertex(mat, (float)to.x, (float)to.y, (float)to.z)
          .setColor(r, g, b, a)
          .setNormal(pose, nx, ny, nz);
    }

    /** Draws an axis-aligned wire box using 12 lines (same as Minecraft debug boxes). */
    private static void renderLineBox(PoseStack ps, VertexConsumer vc, AABB box,
                                       float r, float g, float b, float a) {
        double x0 = box.minX, y0 = box.minY, z0 = box.minZ;
        double x1 = box.maxX, y1 = box.maxY, z1 = box.maxZ;

        // Bottom face
        drawLine(ps,vc, v(x0,y0,z0), v(x1,y0,z0), r,g,b,a);
        drawLine(ps,vc, v(x1,y0,z0), v(x1,y0,z1), r,g,b,a);
        drawLine(ps,vc, v(x1,y0,z1), v(x0,y0,z1), r,g,b,a);
        drawLine(ps,vc, v(x0,y0,z1), v(x0,y0,z0), r,g,b,a);
        // Top face
        drawLine(ps,vc, v(x0,y1,z0), v(x1,y1,z0), r,g,b,a);
        drawLine(ps,vc, v(x1,y1,z0), v(x1,y1,z1), r,g,b,a);
        drawLine(ps,vc, v(x1,y1,z1), v(x0,y1,z1), r,g,b,a);
        drawLine(ps,vc, v(x0,y1,z1), v(x0,y1,z0), r,g,b,a);
        // Verticals
        drawLine(ps,vc, v(x0,y0,z0), v(x0,y1,z0), r,g,b,a);
        drawLine(ps,vc, v(x1,y0,z0), v(x1,y1,z0), r,g,b,a);
        drawLine(ps,vc, v(x1,y0,z1), v(x1,y1,z1), r,g,b,a);
        drawLine(ps,vc, v(x0,y0,z1), v(x0,y1,z1), r,g,b,a);
    }

    private static Vec3 v(double x, double y, double z) { return new Vec3(x, y, z); }
}
