package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.leg.FootType;
import com.example.aeronautics_ik.leg.LegConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3d;

import java.util.List;

/**
 * Draws a procedural leg from its solved joints, for both leg controllers: segments (thickness from root to tip),
 * a hub at each knee and the foot on the last joint, the IK endpoint. Geometry only: the joints come from the
 * controller's own IK ({@code LegKinematics.chain} for insect legs, {@code StraightIK} for humanoid ones).
 *
 * <p>Ship-local block coordinates relative to the controller's block throughout. Each part is lit by the world where
 * it is, raised by its material's own glow ({@link LegMaterial#light}).
 */
public final class LegMesh {

    private LegMesh() {}

    /**
     * @param joints  hip, knees…, foot (the IK endpoint)
     * @param up      ship-local up
     * @param bend    the plane the knees bend in (pole): hubs are squared to it
     * @param forward which way the foot points (the leg's outward facing for insect legs, the robot's front for
     *                humanoid ones)
     * @param sole    true: the Cube foot is a sole pointing forward (humanoid); false: a square pad (insect)
     * @param footUp  ship-local way the foot's surface faces, or null to lie along {@code up}
     */
    public static void drawLeg(PoseStack ps, MultiBufferSource buffers, Level level, @Nullable Pose3dc pose, Vector3d origin,
                               List<Vector3d> joints, LegConfig cfg, double length, LegMaterial segments, LegMaterial knees,
                               Vector3d up, Vector3d bend, Vector3d forward, boolean sole, @Nullable Vector3d footUp) {
        VertexConsumer segVc = buffers.getBuffer(segments.renderType());
        int last = joints.size() - 1;
        for (int i = 0; i < last; i++) {
            double w = cfg.segmentThickness(i, last, length);
            Vector3d a = joints.get(i), b = joints.get(i + 1);
            strut(ps, segVc, segments, a, b, w, up, light(level, pose, origin, a, b));
        }
        VertexConsumer kneeVc = buffers.getBuffer(knees.renderType());
        for (int i = 1; i < last; i++) {
            double w = cfg.segmentThickness(i, last, length);
            Vector3d k = joints.get(i);
            Vector3d along = new Vector3d(joints.get(i + 1)).sub(joints.get(i - 1));
            // Each joint is a block-like hub squared to the bend plane.
            Vector3d axis = new Vector3d(along).cross(bend);
            if (axis.lengthSquared() < 1e-9) axis.set(Math.abs(up.x) < 0.9 ? 1 : 0, 0, Math.abs(up.x) < 0.9 ? 0 : 1);
            axis.normalize(w * 1.35 / 2);
            strut(ps, kneeVc, knees, new Vector3d(k).sub(axis), new Vector3d(k).add(axis), w * 1.35, along, light(level, pose, origin, k, k));
        }
        // Lit from just off the surface it's on: a foot on a ceiling isn't lit by the dark block above it.
        Vector3d tip = joints.get(last);
        Vector3d lit = footUp == null ? tip : new Vector3d(tip).fma(0.3, footUp);
        foot(ps, kneeVc, knees, cfg.foot(), tip, cfg.footScale(length), footUp == null ? up : footUp, forward, sole, light(level, pose, origin, lit, lit));
    }

    /** The foot on the IK endpoint {@code tip}, resting on the ground below it. */
    private static void foot(PoseStack ps, VertexConsumer vc, LegMaterial mat, FootType type, Vector3d tip, double base,
                             Vector3d up, Vector3d forward, boolean sole, int light) {
        Vector3d fwd = new Vector3d(forward).fma(-forward.dot(up), up);
        if (fwd.lengthSquared() < 1e-9) fwd = Math.abs(up.x) < 0.9 ? new Vector3d(1, 0, 0).cross(up) : new Vector3d(0, 0, 1).cross(up);
        fwd.normalize();
        switch (type) {
            case NONE -> { }
            case CUBE -> {
                if (sole) {
                    // A human-like sole: longer than wide, heel just behind the ankle, toes forward.
                    double h = base * 0.6;
                    Vector3d lift = new Vector3d(up).mul(h / 2);
                    box(ps, vc, mat, new Vector3d(tip).fma(-base * 0.6, fwd).add(lift), new Vector3d(tip).fma(base * 2.0, fwd).add(lift),
                            base * 1.4, h, up, light);
                } else {
                    // The original square pad.
                    strut(ps, vc, mat, tip, new Vector3d(tip).fma(base * 0.6, up), base * 2.2, fwd, light);
                }
            }
            case GRIP -> {
                // A palm on the ankle, and four talons arching out from it and biting into the surface.
                strut(ps, vc, mat, tip, new Vector3d(tip).fma(base * 0.55, up), base * 1.5, fwd, light);
                Vector3d right = new Vector3d(fwd).cross(up).normalize();
                for (int i = 0; i < 4; i++) {
                    Vector3d d = new Vector3d(fwd).mul(i < 2 ? 1 : -1).fma(i % 2 == 0 ? 1 : -1, right).normalize();
                    Vector3d root = new Vector3d(tip).fma(base * 0.5, d).fma(base * 0.4, up);
                    Vector3d knuckle = new Vector3d(tip).fma(base * 1.5, d).fma(base * 0.75, up);
                    Vector3d point = new Vector3d(tip).fma(base * 2.1, d).fma(-base * 0.2, up);
                    box(ps, vc, mat, root, knuckle, base * 0.5, base * 0.5, up, light);
                    box(ps, vc, mat, knuckle, point, base * 0.32, base * 0.32, up, light);
                }
            }
            case CLAW -> {
                // Two long bars crossed in an X, flat on the ground, centred on the ankle.
                double len = base * 3.0, w = base * 0.55, h = base * 0.5;
                Vector3d lift = new Vector3d(up).mul(h / 2);
                Vector3d right = new Vector3d(fwd).cross(up).normalize();
                for (int s = -1; s <= 1; s += 2) {
                    Vector3d d = new Vector3d(fwd).add(new Vector3d(right).mul(s)).normalize();
                    box(ps, vc, mat, new Vector3d(tip).fma(-len / 2, d).add(lift), new Vector3d(tip).fma(len / 2, d).add(lift), w, h, up, light);
                }
            }
        }
    }

    /** A square strut from a to b, {@code width} across, its sides squared to {@code side}. */
    public static void strut(PoseStack ps, VertexConsumer vc, LegMaterial mat, Vector3d a, Vector3d b, double width,
                             Vector3d side, int light) {
        box(ps, vc, mat, a, b, width, width, side, light);
    }

    /**
     * A box from a to b, {@code height} thick along {@code side} (projected square to the axis) and {@code width}
     * across the other way, textured like a column of the material's block: texture at block scale along it (a new
     * tile every block, not one stretched texture), the middle of the texture across it, the block's top texture on
     * the ends.
     */
    public static void box(PoseStack ps, VertexConsumer vc, LegMaterial mat, Vector3d a, Vector3d b, double width, double height,
                           Vector3d side, int light) {
        Vector3d axis = new Vector3d(b).sub(a);
        double len = axis.length();
        if (len < 1e-6) return;
        axis.div(len);
        Vector3d u = new Vector3d(side).fma(-side.dot(axis), axis);
        if (u.lengthSquared() < 1e-6) u = Math.abs(axis.y) < 0.9 ? new Vector3d(0, 1, 0).cross(axis) : new Vector3d(1, 0, 0).cross(axis);
        u.normalize();
        Vector3d v = new Vector3d(axis).cross(u).normalize();
        double hu = height / 2, hv = width / 2;   // half extent along u (toward `side`) and along v
        // The world's light here, raised as the source block would raise it (glowing blocks make glowing parts).
        int sideLight = mat.light(light, false), endLight = mat.light(light, true);

        // Four sides, each split into block-long tiles. {normal, tangent, half extent along the normal, along the tangent}
        Object[][] sides = {
                {u, v, hu, hv}, {new Vector3d(v), new Vector3d(u).negate(), hv, hu},
                {new Vector3d(u).negate(), new Vector3d(v).negate(), hu, hv}, {new Vector3d(v).negate(), u, hv, hu}};
        for (Object[] f : sides) {
            Vector3d normal = (Vector3d) f[0], tangent = (Vector3d) f[1];
            double out = (double) f[2], across = (double) f[3];
            float t0u = (float) Math.max(0, 0.5 - across), t1u = (float) Math.min(1, 0.5 + across);
            Vector3d c0 = new Vector3d(normal).mul(out).fma(-across, tangent), c1 = new Vector3d(normal).mul(out).fma(across, tangent);
            for (double s0 = 0; s0 < len - 1e-6; s0 += 1) {
                double s1 = Math.min(len, s0 + 1);
                float t0 = 0, t1 = (float) (s1 - s0);
                quad(ps, vc, mat, mat.side(), normal, sideLight,
                        new Vector3d(a).fma(s0, axis).add(c0), t0u, t0,
                        new Vector3d(a).fma(s0, axis).add(c1), t1u, t0,
                        new Vector3d(a).fma(s1, axis).add(c1), t1u, t1,
                        new Vector3d(a).fma(s1, axis).add(c0), t0u, t1);
            }
        }
        // End caps.
        float u0 = (float) Math.max(0, 0.5 - hu), u1 = (float) Math.min(1, 0.5 + hu);
        float v0 = (float) Math.max(0, 0.5 - hv), v1 = (float) Math.min(1, 0.5 + hv);
        for (int end = 0; end < 2; end++) {
            Vector3d centre = end == 0 ? a : b;
            Vector3d normal = end == 0 ? new Vector3d(axis).negate() : new Vector3d(axis);
            quad(ps, vc, mat, mat.end(), normal, endLight,
                    new Vector3d(centre).fma(-hu, u).fma(-hv, v), u0, v0,
                    new Vector3d(centre).fma(hu, u).fma(-hv, v), u1, v0,
                    new Vector3d(centre).fma(hu, u).fma(hv, v), u1, v1,
                    new Vector3d(centre).fma(-hu, u).fma(hv, v), u0, v1);
        }
    }

    /**
     * One textured quad, wound counter-clockwise as seen from the side its normal points to, so back-face culling
     * keeps the outside and drops the inside. UVs are fractions (0..1) of the sprite.
     */
    private static void quad(PoseStack ps, VertexConsumer vc, LegMaterial mat, TextureAtlasSprite sprite,
                             Vector3d normal, int light,
                             Vector3d p0, float u0, float v0, Vector3d p1, float u1, float v1,
                             Vector3d p2, float u2, float v2, Vector3d p3, float u3, float v3) {
        Vector3d[] p = {p0, p1, p2, p3};
        float[][] uv = {{u0, v0}, {u1, v1}, {u2, v2}, {u3, v3}};
        Vector3d winding = new Vector3d(p1).sub(p0).cross(new Vector3d(p2).sub(p0));
        boolean flip = winding.dot(normal) < 0;
        PoseStack.Pose last = ps.last();
        Matrix4f m = last.pose();
        for (int k = 0; k < 4; k++) {
            int i = flip ? 3 - k : k;
            vc.addVertex(m, (float) p[i].x, (float) p[i].y, (float) p[i].z).setColor(mat.color())
                    .setUv(sprite.getU(uv[i][0]), sprite.getV(uv[i][1]))
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(last, (float) normal.x, (float) normal.y, (float) normal.z);
        }
    }

    /**
     * World light at the middle of a segment (legs reach far from their block). A point inside an opaque block (a
     * foot resting on or sunk into the ground, a buried knee) would read that block's own light, zero, and the part
     * would flash black whenever the point dipped below the surface; the light is taken from the first open space
     * above it instead (up to two blocks).
     */
    public static int light(Level level, @Nullable Pose3dc pose, Vector3d origin, Vector3d a, Vector3d b) {
        Vector3d mid = new Vector3d(a).add(b).mul(0.5).add(origin);
        if (pose != null) pose.transformPosition(mid);
        BlockPos.MutableBlockPos p = BlockPos.containing(mid.x, mid.y, mid.z).mutable();
        for (int i = 0; i < 2 && level.getBlockState(p).isSolidRender(level, p); i++) p.move(0, 1, 0);
        return LevelRenderer.getLightColor(level, p);
    }

    /** The interpolated pose of the ship this block is on, or null if it isn't on one. */
    @Nullable
    public static Pose3dc renderPose(Level level, BlockPos pos, float partialTick) {
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !container.inBounds(pos)) return null;
        LevelPlot plot = container.getPlot(new ChunkPos(pos));
        SubLevel sub = plot == null ? null : plot.getSubLevel();
        return sub instanceof ClientSubLevel client ? client.renderPose(partialTick) : null;
    }
}
