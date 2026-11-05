package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.locomotion.SupportPolygon;
import com.example.aeronautics_ik.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;

/**
 * The walking debug picture, shown while holding a Probe Mover, drawn once per ship (by its lowest leg anchor, of
 * either controller): each leg's home spot (yellow) and foothold (green), feet (white planted, orange stepping, grey
 * not carrying weight), step urgency (bar over the hip, red when it wants to step), the support polygon (cyan),
 * centre of mass (green → yellow → red as balancing gets harder) and weight shift target (magenta).
 */
public final class LegDebugOverlay {

    private LegDebugOverlay() {}

    /** Draws the ship's picture if this anchor is the one that draws it and a Probe Mover is in hand. */
    public static void drawIfProbing(PoseStack ps, MultiBufferSource buffers, BlockPos anchor, Pose3dc pose, Vector3d origin, float pt) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (pose == null || player == null || !(player.getMainHandItem().is(ModItems.PROBE_MOVER.get())
                || player.getOffhandItem().is(ModItems.PROBE_MOVER.get()))) return;
        ClientLegs.ShipView ship = ClientLegs.ship(anchor);
        if (ship != null) draw(ps, buffers.getBuffer(RenderType.lines()), ship, pose, origin, pt);
    }

    private static void draw(PoseStack ps, VertexConsumer lines, ClientLegs.ShipView ship, Pose3dc pose, Vector3d origin, float pt) {
        Vector3d worldUp = new Vector3d(0, 1, 0);
        List<Vector3d> supporting = new ArrayList<>();
        double ground = 0;
        int grounded = 0;
        for (BlockPos anchor : ship.anchors()) {
            ClientLegs.LegView leg = ClientLegs.leg(anchor);
            if (leg == null) continue;
            Vector3d hipWorld = pose.transformPosition(new Vector3d(anchor.getX() + 0.5, anchor.getY() + 0.5, anchor.getZ() + 0.5));
            if (leg.home() != null) {
                line(ps, lines, pose, origin, hipWorld, leg.home(), 1f, 0.9f, 0.2f);
                cross(ps, lines, pose, origin, leg.home(), 0.25, 1f, 0.9f, 0.2f);
            }
            if (leg.foothold() != null) cross(ps, lines, pose, origin, leg.foothold(), 0.35, 0.2f, 1f, 0.3f);
            Vector3d foot = leg.foot(pt);
            if (foot != null) {
                float r = leg.stepping() ? 1f : leg.supporting() ? 1f : 0.5f;
                float g = leg.stepping() ? 0.55f : leg.supporting() ? 1f : 0.5f;
                float b = leg.stepping() ? 0.1f : leg.supporting() ? 1f : 0.5f;
                cross(ps, lines, pose, origin, foot, 0.3, r, g, b);
                if (leg.supporting()) {
                    supporting.add(foot);
                    ground += foot.y;
                    grounded++;
                }
            }
            // Step urgency: a bar over the hip, full at need 1 (red: wants to step).
            double need = Math.min(2, leg.need());
            Vector3d top = new Vector3d(hipWorld).fma(0.6 + need, worldUp);
            boolean wants = need >= 1;
            line(ps, lines, pose, origin, new Vector3d(hipWorld).fma(0.6, worldUp), top, wants ? 1f : 0.6f, wants ? 0.2f : 0.6f, wants ? 0.2f : 0.6f);
        }
        double groundY = grounded > 0 ? ground / grounded : ship.com().y - 3;
        Vector3d comGround = new Vector3d(ship.com().x, groundY, ship.com().z);
        // Balance strain: green while easy, yellow as it gets hard, red when the legs can't hold it (walking stops).
        float strain = Math.min(1f, ship.strain());
        float sr = Math.min(1f, strain * 2), sg = Math.min(1f, 2 - strain * 2);
        cross(ps, lines, pose, origin, ship.com(), 0.4, sr, sg, 0.2f);
        line(ps, lines, pose, origin, ship.com(), comGround, sr, sg, 0.2f);
        cross(ps, lines, pose, origin, comGround, 0.3, sr, sg, 0.2f);
        if (supporting.size() >= 2) {
            List<Vector3d> hull = SupportPolygon.of(supporting, worldUp).corners(comGround, worldUp);
            for (int i = 0; i < hull.size(); i++) {
                line(ps, lines, pose, origin, hull.get(i), hull.get((i + 1) % hull.size()), 0.2f, 0.9f, 1f);
            }
        }
        if (ship.balancePoint() != null) {
            Vector3d target = new Vector3d(ship.balancePoint().x, groundY, ship.balancePoint().z);
            line(ps, lines, pose, origin, comGround, target, 1f, 0.3f, 1f);
            cross(ps, lines, pose, origin, target, 0.3, 1f, 0.3f, 1f);
        }
    }

    private static void cross(PoseStack ps, VertexConsumer lines, Pose3dc pose, Vector3d origin, Vector3dc at, double r, float red, float green, float blue) {
        for (Vector3d axis : new Vector3d[]{new Vector3d(r, 0, 0), new Vector3d(0, r, 0), new Vector3d(0, 0, r)}) {
            line(ps, lines, pose, origin, new Vector3d(at).sub(axis), new Vector3d(at).add(axis), red, green, blue);
        }
    }

    /** A line between two world points, drawn in the ship's frame. */
    private static void line(PoseStack ps, VertexConsumer lines, Pose3dc pose, Vector3d origin, Vector3dc aWorld, Vector3dc bWorld,
                             float r, float g, float b) {
        Vector3d a = pose.transformPositionInverse(new Vector3d(aWorld)).sub(origin);
        Vector3d c = pose.transformPositionInverse(new Vector3d(bWorld)).sub(origin);
        Vector3d n = new Vector3d(c).sub(a);
        if (n.lengthSquared() < 1e-12) return;
        n.normalize();
        PoseStack.Pose last = ps.last();
        lines.addVertex(last, (float) a.x, (float) a.y, (float) a.z).setColor(r, g, b, 1f).setNormal(last, (float) n.x, (float) n.y, (float) n.z);
        lines.addVertex(last, (float) c.x, (float) c.y, (float) c.z).setColor(r, g, b, 1f).setNormal(last, (float) n.x, (float) n.y, (float) n.z);
    }
}
