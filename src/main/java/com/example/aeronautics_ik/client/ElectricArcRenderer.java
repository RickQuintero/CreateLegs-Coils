package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.block.HeavyElectroLiftBlock;
import com.example.aeronautics_ik.client.sound.BlockSoundManager;
import com.example.aeronautics_ik.network.ElectricArcStatePacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Renders fractal electric-arc structures for Superconductors, ElectroLiftCoils and the
 * Coil Weapon's beams ({@link CoilBeamEffects} supplies the beams; {@link #buildBolt} draws them
 * with the same {@code branch()} fractal and colour ramp as the coils).
 *
 * Proximity detection runs on the GAME THREAD in receive() — two targeted
 * raycasts (downward + facing direction) sample the nearest solid surface and
 * store the result in ArcState.nearestSurfaceDist.  The render thread reads
 * that cached distance to gate arm spawning with no level.clip() calls, which
 * avoids the Sable clip_overwrite NPE crash entirely.
 */
@EventBusSubscriber(modid = AeronauticsIK.MOD_ID,
                    bus   = EventBusSubscriber.Bus.GAME,
                    value = Dist.CLIENT)
public final class ElectricArcRenderer {

    private ElectricArcRenderer() {}

    // ── Density constants ────────────────────────────────────────────────────
    private static final double GROUND_SAMPLE_DIST = 30.0; // downward ray range
    private static final double FACING_SAMPLE_DIST = 20.0; // facing-direction ray range
    private static final double FULL_RATE_DIST     =  2.0; // ≤ 2 blocks → full density
    private static final double HALF_RATE_DIST     =  6.0; // ≤ 6 blocks → 50 % density
    private static final double SPARSE_RATE_DIST   = 15.0; // ≤ 15 blocks → very sparse
    private static final float  BASE_PROB          = 0.15f;

    // ── State ─────────────────────────────────────────────────────────────────

    /**
     * nearestSurfaceDist — pre-computed on the game thread in receive().
     * Float.MAX_VALUE means no surface found within SAMPLE_DIST (open air).
     */
    private record ArcState(Vec3 pos, Vec3 facing, int power, boolean isCoil,
                             float ringRadius, float nearestSurfaceDist, float speed, long ms) {}

    /** Returns the last received ship speed (m/s) for the given plot-space block pos. */
    public static float getSpeed(BlockPos key) {
        ArcState s = STATES.get(key);
        return s != null ? s.speed() : 0f;
    }

    /** Returns the current WORLD position (centre) of a block, whether static or on a ship. */
    public static Vec3 getWorldPos(BlockPos key) {
        ArcState s = STATES.get(key);
        return s != null ? s.pos() : null;
    }

    /** Returns the current facing direction (world-space unit vector) for a block. */
    public static Vec3 getWorldFacing(BlockPos key) {
        ArcState s = STATES.get(key);
        return s != null ? s.facing() : null;
    }

    /** All currently active electromagnetic block positions (static + contraption). */
    public static java.util.Set<BlockPos> getActiveKeys() {
        return java.util.Collections.unmodifiableSet(STATES.keySet());
    }

    private static final Map<BlockPos, ArcState> STATES  = new HashMap<>();
    private static final long TTL_MS = 2_000;

    // ── Entry point (game thread) ─────────────────────────────────────────────

    /**
     * A Superconductor arc chosen by {@link SuperconductorField}: drawn densely (as if a surface were near, since it
     * comes off an exposed face) with no raycasts. Refreshed every frame while it lives.
     */
    static void putAmbient(BlockPos key, Vec3 pos, Vec3 facing) {
        STATES.put(key, new ArcState(pos, facing, 15, false, 0.32f, (float) FULL_RATE_DIST, 0f, System.currentTimeMillis()));
    }

    static void removeAmbient(BlockPos key) {
        STATES.remove(key);
    }

    public static void receive(ElectricArcStatePacket pkt) {
        if (Math.abs(pkt.posX()) > 5_000_000 || Math.abs(pkt.posZ()) > 5_000_000) return;

        Minecraft mc = Minecraft.getInstance();

        float ringRadius = 0.45f;
        if (pkt.isCoil()) {
            try {
                if (mc.level != null) {
                    var bs = mc.level.getBlockState(pkt.key());
                    if (bs.getBlock() instanceof HeavyElectroLiftBlock) ringRadius = 1.4f;
                }
            } catch (Exception ignored) {}
        } else {
            ringRadius = 0.32f;
        }

        // Sample nearest surface: 6 axis-aligned raycasts on the game thread.
        // CollisionContext.empty() is safe here — Sable's mixin only intercepts
        // clips made from inside GameRenderer.renderLevel (the render thread).
        float nearestDist = Float.MAX_VALUE;
        if (mc.level != null) {
            nearestDist = sampleNearestSurface(
                    new Vec3(pkt.posX(), pkt.posY(), pkt.posZ()),
                    new Vec3(pkt.facingX(), pkt.facingY(), pkt.facingZ()),
                    mc.level);
        }

        STATES.put(pkt.key(), new ArcState(
                new Vec3(pkt.posX(), pkt.posY(), pkt.posZ()),
                new Vec3(pkt.facingX(), pkt.facingY(), pkt.facingZ()),
                pkt.power(), pkt.isCoil(), ringRadius, nearestDist,
                pkt.speed(), System.currentTimeMillis()));

        BlockSoundManager.receive(pkt);
    }

    /**
     * Samples the nearest solid surface using two targeted rays and returns
     * the minimum hit distance, or Float.MAX_VALUE if neither ray hits anything.
     * Runs on the game thread — safe to use CollisionContext.empty().
     *
     * Ray 1 — downward: starts 1.5 blocks below origin to skip the ship's own hull,
     * then casts GROUND_SAMPLE_DIST blocks down.  Gives altitude-based density.
     *
     * Ray 2 — facing direction: starts 0.6 blocks past the ring to clear the block
     * itself, then casts FACING_SAMPLE_DIST blocks out.  Gives density near walls
     * and ceilings in the thrust direction.
     */
    private static float sampleNearestSurface(Vec3 origin, Vec3 facing, ClientLevel level) {
        float min = Float.MAX_VALUE;

        // Ray 1: downward
        Vec3 downStart = new Vec3(origin.x, origin.y - 1.5, origin.z);
        Vec3 downEnd   = new Vec3(origin.x, origin.y - 1.5 - GROUND_SAMPLE_DIST, origin.z);
        try {
            BlockHitResult hit = level.clip(new ClipContext(
                    downStart, downEnd,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.BLOCK) {
                float dist = (float) origin.distanceTo(hit.getLocation());
                if (dist < min) min = dist;
            }
        } catch (Exception ignored) {}

        // Ray 2: facing direction
        Vec3 facingStart = origin.add(facing.scale(0.6));
        Vec3 facingEnd   = origin.add(facing.scale(0.6 + FACING_SAMPLE_DIST));
        try {
            BlockHitResult hit = level.clip(new ClipContext(
                    facingStart, facingEnd,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.BLOCK) {
                float dist = (float) origin.distanceTo(hit.getLocation());
                if (dist < min) min = dist;
            }
        } catch (Exception ignored) {}

        return min;
    }

    // ── Render hook ───────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        SuperconductorField.publish(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        boolean beams = CoilBeamEffects.hasBeams() || TurretEffects.hasBolts();
        if (STATES.isEmpty() && !beams) return;

        long now = System.currentTimeMillis();
        STATES.entrySet().removeIf(e -> now - e.getValue().ms() > TTL_MS);
        if (STATES.isEmpty() && !beams) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        long gameTime = mc.level.getGameTime();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);

        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buf.getBuffer(RenderType.lines());

        for (Map.Entry<BlockPos, ArcState> entry : STATES.entrySet()) {
            renderBlock(ps, vc, entry.getKey(), entry.getValue(), gameTime);
        }
        if (beams) {
            float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            List<float[]> beamSegs = new ArrayList<>(256);
            CoilBeamEffects.buildBeams(beamSegs, partialTick, gameTime);
            TurretEffects.buildBolts(beamSegs, partialTick, gameTime);
            drawSegments(ps, vc, beamSegs);
        }

        buf.endBatch(RenderType.lines());
        ps.popPose();
    }

    // ── Per-block arc generation ──────────────────────────────────────────────

    private static void renderBlock(PoseStack ps, VertexConsumer vc,
                                     BlockPos key, ArcState state, long gameTime) {
        int flickerTicks = 2 + Math.abs(key.hashCode()) % 3;
        long seed = ((gameTime / flickerTicks) * 0x9E3779B97F4A7C15L) ^ (long) key.hashCode();

        List<float[]> segs = new ArrayList<>(96);

        // level=null: no render-thread level.clip() calls (Sable crash prevention).
        // Proximity gating uses the pre-computed nearestSurfaceDist from receive().
        if (!state.isCoil()) {
            buildSuperconductorArcs(segs, state.pos(), state.facing(), seed,
                    state.nearestSurfaceDist(), state.ringRadius());
        } else {
            float pwr = state.power() / 15.0f;
            buildCoilArcs(segs, state.pos(), state.facing(), pwr, seed,
                    state.nearestSurfaceDist(), state.ringRadius());
        }

        drawSegments(ps, vc, segs);
    }

    /** Emits line segments {x0,y0,z0, x1,y1,z1, r,g,b,a} in world space (pose already camera-relative). */
    private static void drawSegments(PoseStack ps, VertexConsumer vc, List<float[]> segs) {
        Matrix4f mat = ps.last().pose();
        PoseStack.Pose pose = ps.last();

        for (float[] s : segs) {
            float dx = s[3]-s[0], dy = s[4]-s[1], dz = s[5]-s[2];
            float len = (float) Math.sqrt(dx*dx+dy*dy+dz*dz);
            if (len < 1e-6f || len > 30.0f) continue;
            float nx = dx/len, ny = dy/len, nz = dz/len;
            vc.addVertex(mat, s[0],s[1],s[2]).setColor(s[6],s[7],s[8],s[9]).setNormal(pose,nx,ny,nz);
            vc.addVertex(mat, s[3],s[4],s[5]).setColor(s[6],s[7],s[8],s[9]).setNormal(pose,nx,ny,nz);
        }
    }

    // ── Coil Weapon bolt: a jagged discharge from one point to another ───────

    /**
     * A lightning bolt from {@code from} to {@code to}: a jagged white-hot core (displaced most in the
     * middle, pinned at both ends), a blue sheath beside it, and short fractal side branches grown with the
     * same {@link #branch} recursion the coils use. {@code intensity} (0–1) scales alpha and branching.
     */
    public static void buildBolt(List<float[]> out, Vec3 from, Vec3 to, long seed, float intensity) {
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 0.05 || len > 30.0) return;
        Random rand = new Random(seed);
        Vec3 dir = d.scale(1.0 / len);
        Vec3 side1 = perp(dir, rand);
        Vec3 side2 = dir.cross(side1).normalize();

        int n = Math.max(4, (int) (len / 0.45));
        float[] core = depthColor(5), sheath = depthColor(3);
        Vec3 prev = from;
        for (int i = 1; i <= n; i++) {
            double t = (double) i / n;
            Vec3 p = from.add(d.scale(t));
            if (i < n) {
                double jag = Math.sin(Math.PI * t) * Math.min(0.45, 0.08 + len * 0.05);
                p = p.add(side1.scale((rand.nextDouble() - 0.5) * 2 * jag))
                     .add(side2.scale((rand.nextDouble() - 0.5) * 2 * jag));
            }
            out.add(seg(prev, p, core, intensity));
            Vec3 o = side1.scale(0.03).add(side2.scale(0.02));
            out.add(seg(prev.add(o), p.add(o), sheath, 0.65f * intensity));

            if (i < n && rand.nextFloat() < 0.32f * intensity) {
                Vec3 bp = perp(dir, rand).scale(rand.nextBoolean() ? 1 : -1).add(dir.scale(0.4)).normalize();
                branch(out, p.x, p.y, p.z, bp.x, bp.y, bp.z,
                        0.35 + rand.nextDouble() * 0.9, 3, 0.75f * intensity, rand, rand.nextBoolean());
            }
            prev = p;
        }
    }

    private static float[] seg(Vec3 a, Vec3 b, float[] col, float alpha) {
        return new float[]{(float) a.x, (float) a.y, (float) a.z,
                           (float) b.x, (float) b.y, (float) b.z, col[0], col[1], col[2], alpha};
    }

    // ── Proximity gate (uses pre-computed distance, no raycasts) ─────────────

    /**
     * Returns true if an arm should be allowed to spawn this tick.
     *
     * Uses the nearest-surface distance sampled on the game thread:
     *   ≤ 2 blocks  → BASE_PROB (0.12)       — dense near surfaces
     *   2–4 blocks  → 0.12 → 0.06            — half density
     *   4–8 blocks  → 0.06 → ~0.002          — very sparse
     *   no surface  → 1/400                  — casual ambient arc only
     */
    private static boolean proximityAllow(float nearestDist, Random rand) {
        if (nearestDist == Float.MAX_VALUE) {
            // Open air — just an occasional casual flicker
            return rand.nextFloat() < (1.0f / 400.0f);
        }
        float prob;
        if (nearestDist <= FULL_RATE_DIST) {
            prob = BASE_PROB;
        } else if (nearestDist <= HALF_RATE_DIST) {
            double t = (nearestDist - FULL_RATE_DIST) / (HALF_RATE_DIST - FULL_RATE_DIST);
            prob = (float)(BASE_PROB * (1.0 - t * 0.5));
        } else {
            double t = (nearestDist - HALF_RATE_DIST) / (SPARSE_RATE_DIST - HALF_RATE_DIST);
            prob = (float)(BASE_PROB * 0.5 * (1.0 - t * 0.97));
        }
        return rand.nextFloat() < Math.max(0.002f, prob);
    }

    // ── Superconductor arcs ───────────────────────────────────────────────────

    private static void buildSuperconductorArcs(List<float[]> out, Vec3 origin, Vec3 facing,
                                                  long seed, float nearestDist,
                                                  float ringRadius) {
        Random rand = new Random(seed);
        Vec3 ringRight = perp(facing, rand);
        Vec3 ringUp    = facing.cross(ringRight).normalize();

        int arms = 6 + rand.nextInt(3);
        for (int i = 0; i < arms; i++) {
            double phi   = rand.nextDouble() * 2 * Math.PI;
            double theta = Math.acos(2.0 * rand.nextDouble() - 1.0);
            double dx = Math.sin(theta) * Math.cos(phi);
            double dy = Math.cos(theta);
            double dz = Math.sin(theta) * Math.sin(phi);

            double ang = rand.nextDouble() * 2 * Math.PI;
            double ox = origin.x + Math.cos(ang)*ringRadius*ringRight.x + Math.sin(ang)*ringRadius*ringUp.x;
            double oy = origin.y + Math.cos(ang)*ringRadius*ringRight.y + Math.sin(ang)*ringRadius*ringUp.y;
            double oz = origin.z + Math.cos(ang)*ringRadius*ringRight.z + Math.sin(ang)*ringRadius*ringUp.z;

            if (!proximityAllow(nearestDist, rand)) continue;

            branch(out, ox, oy, oz, dx, dy, dz,
                    1.4 + rand.nextDouble() * 1.6,
                    4, 1.0f, rand, rand.nextBoolean());
        }

        if (rand.nextFloat() < 0.35f) {
            double phi   = rand.nextDouble() * 2 * Math.PI;
            double theta = Math.acos(2.0 * rand.nextDouble() - 1.0);
            double dx = Math.sin(theta)*Math.cos(phi);
            double dy = Math.cos(theta);
            double dz = Math.sin(theta)*Math.sin(phi);

            double ang = rand.nextDouble() * 2 * Math.PI;
            double ox = origin.x + Math.cos(ang)*ringRadius*ringRight.x + Math.sin(ang)*ringRadius*ringUp.x;
            double oy = origin.y + Math.cos(ang)*ringRadius*ringRight.y + Math.sin(ang)*ringRadius*ringUp.y;
            double oz = origin.z + Math.cos(ang)*ringRadius*ringRight.z + Math.sin(ang)*ringRadius*ringUp.z;

            if (!proximityAllow(nearestDist, rand)) return;
            branch(out, ox, oy, oz, dx, dy, dz,
                    3.0 + rand.nextDouble() * 2.0,
                    5, 1.0f, rand, rand.nextBoolean());
        }
    }

    // ── ElectroLiftCoil / HeavyLift directional arcs ──────────────────────────

    private static void buildCoilArcs(List<float[]> out, Vec3 origin, Vec3 facing,
                                       float power, long seed,
                                       float nearestDist, float ringRadius) {
        if (power <= 0.01f) return;
        Random rand = new Random(seed);

        double fx = facing.x, fy = facing.y, fz = facing.z;
        Vec3 ringRight = perp(facing, rand);
        Vec3 ringUp    = facing.cross(ringRight).normalize();

        int mainArms = 3 + (int)(power * 2.0f);
        for (int i = 0; i < mainArms; i++) {
            double ang = rand.nextDouble() * 2 * Math.PI;
            double ox = origin.x + Math.cos(ang)*ringRadius*ringRight.x + Math.sin(ang)*ringRadius*ringUp.x;
            double oy = origin.y + Math.cos(ang)*ringRadius*ringRight.y + Math.sin(ang)*ringRadius*ringUp.y;
            double oz = origin.z + Math.cos(ang)*ringRadius*ringRight.z + Math.sin(ang)*ringRadius*ringUp.z;

            double spread = 1.5 + (1.0 - power) * 0.5;
            double dx = fx + (rand.nextDouble() - 0.5) * spread;
            double dy = fy + (rand.nextDouble() - 0.5) * spread;
            double dz = fz + (rand.nextDouble() - 0.5) * spread;
            double nl = Math.sqrt(dx*dx+dy*dy+dz*dz);
            if (nl > 0.001) { dx/=nl; dy/=nl; dz/=nl; }

            if (!proximityAllow(nearestDist, rand)) continue;

            branch(out, ox, oy, oz, dx, dy, dz,
                    2.0 + power * 4.4,
                    4 + (power > 0.65f ? 1 : 0),
                    power, rand, rand.nextBoolean());
        }

        int fringe = (int)(power * 2.0f + 0.5f);
        for (int i = 0; i < fringe; i++) {
            double ang = rand.nextDouble() * 2 * Math.PI;
            double ox = origin.x + Math.cos(ang)*ringRadius*ringRight.x + Math.sin(ang)*ringRadius*ringUp.x;
            double oy = origin.y + Math.cos(ang)*ringRadius*ringRight.y + Math.sin(ang)*ringRadius*ringUp.y;
            double oz = origin.z + Math.cos(ang)*ringRadius*ringRight.z + Math.sin(ang)*ringRadius*ringUp.z;

            Vec3 perpVec = perp(facing, rand);
            double sign = rand.nextBoolean() ? 1.0 : -1.0;
            double bx = fx * 0.3 + perpVec.x * sign;
            double by = fy * 0.3 + perpVec.y * sign;
            double bz = fz * 0.3 + perpVec.z * sign;
            double bl = Math.sqrt(bx*bx+by*by+bz*bz);
            if (bl > 0.001) { bx/=bl; by/=bl; bz/=bl; }

            if (!proximityAllow(nearestDist, rand)) continue;

            branch(out, ox, oy, oz, bx, by, bz,
                    0.8 + power * 1.8,
                    3, power * 0.55f, rand, rand.nextBoolean());
        }

        if (power > 0.55f && rand.nextFloat() < 0.22f) {
            double ang = rand.nextDouble() * 2 * Math.PI;
            double ox = origin.x + Math.cos(ang)*ringRadius*ringRight.x + Math.sin(ang)*ringRadius*ringUp.x;
            double oy = origin.y + Math.cos(ang)*ringRadius*ringRight.y + Math.sin(ang)*ringRadius*ringUp.y;
            double oz = origin.z + Math.cos(ang)*ringRadius*ringRight.z + Math.sin(ang)*ringRadius*ringUp.z;

            double dx2 = fx + (rand.nextDouble()-0.5)*1.1;
            double dy2 = fy + (rand.nextDouble()-0.5)*1.1;
            double dz2 = fz + (rand.nextDouble()-0.5)*1.1;
            double nl2 = Math.sqrt(dx2*dx2+dy2*dy2+dz2*dz2);
            if (nl2 > 0.001) { dx2/=nl2; dy2/=nl2; dz2/=nl2; }

            if (!proximityAllow(nearestDist, rand)) return;
            branch(out, ox, oy, oz, dx2, dy2, dz2,
                    5.0 + power * 4.0,
                    5, 1.0f, rand, rand.nextBoolean());
        }
    }

    // ── Fractal branch recursion ──────────────────────────────────────────────
    // level removed — no render-thread clip calls (Sable crash prevention)

    private static void branch(List<float[]> out,
                                double x, double y, double z,
                                double dx, double dy, double dz,
                                double length, int depth, float alpha,
                                Random rand, boolean isCurved) {
        if (depth <= 0 || length < 0.10 || alpha < 0.03f) return;

        double dev = 0.35 + (4 - Math.min(depth, 4)) * 0.06;
        double ddx = dx + (rand.nextDouble() - 0.5) * dev;
        double ddy = dy + (rand.nextDouble() - 0.5) * dev;
        double ddz = dz + (rand.nextDouble() - 0.5) * dev;
        double nl = Math.sqrt(ddx*ddx+ddy*ddy+ddz*ddz);
        if (nl < 0.001) { ddx=dx; ddy=dy; ddz=dz; }
        else             { ddx/=nl; ddy/=nl; ddz/=nl; }

        double ex = x + ddx * length;
        double ey = y + ddy * length;
        double ez = z + ddz * length;

        float[] col = depthColor(depth);

        // ── Arc variant: quadratic Bézier for curved arms at top depth levels ─
        if (isCurved && depth >= 4 && length > 0.5) {
            Vec3 perpV = perp(new Vec3(ddx, ddy, ddz), rand);
            double bowMag = (rand.nextDouble() * 0.45 + 0.08) * length;
            double mpx = (x + ex) * 0.5 + perpV.x * bowMag;
            double mpy = (y + ey) * 0.5 + perpV.y * bowMag;
            double mpz = (z + ez) * 0.5 + perpV.z * bowMag;

            double px0 = x, py0 = y, pz0 = z;
            for (int i = 1; i <= 4; i++) {
                double t = i / 4.0, omt = 1.0 - t;
                double px1 = omt*omt*x + 2*omt*t*mpx + t*t*ex;
                double py1 = omt*omt*y + 2*omt*t*mpy + t*t*ey;
                double pz1 = omt*omt*z + 2*omt*t*mpz + t*t*ez;
                double sdx=px1-px0, sdy=py1-py0, sdz=pz1-pz0;
                double sl=Math.sqrt(sdx*sdx+sdy*sdy+sdz*sdz);
                if (sl < 1e-6 || sl > 30.0) { px0=px1; py0=py1; pz0=pz1; continue; }
                out.add(new float[]{(float)px0,(float)py0,(float)pz0,
                                    (float)px1,(float)py1,(float)pz1,
                                    col[0],col[1],col[2],alpha});
                px0=px1; py0=py1; pz0=pz1;
            }
        } else {
            out.add(new float[]{
                    (float)x,  (float)y,  (float)z,
                    (float)ex, (float)ey, (float)ez,
                    col[0], col[1], col[2], alpha});
        }

        branch(out, ex, ey, ez, ddx, ddy, ddz,
                length * 0.65, depth - 1, alpha * 0.80f, rand, isCurved);

        if (rand.nextFloat() < 0.38f) {
            Vec3 perpVec = perp(new Vec3(ddx, ddy, ddz), rand);
            double sign  = rand.nextBoolean() ? 1.0 : -1.0;
            double bx = ddx + perpVec.x * sign * (0.5 + rand.nextDouble() * 0.65);
            double by = ddy + perpVec.y * sign * (0.5 + rand.nextDouble() * 0.65);
            double bz = ddz + perpVec.z * sign * (0.5 + rand.nextDouble() * 0.65);
            double bl2 = Math.sqrt(bx*bx+by*by+bz*bz);
            if (bl2 > 0.001) { bx/=bl2; by/=bl2; bz/=bl2; }
            branch(out, ex, ey, ez, bx, by, bz,
                    length * 0.42, depth - 2, alpha * 0.52f, rand,
                    rand.nextFloat() < 0.50f);
        }
    }

    // ── Cleanup ───────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) STATES.clear();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static Vec3 perp(Vec3 v, Random rand) {
        Vec3 ref = (Math.abs(v.y) < 0.85) ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 p = v.cross(ref);
        double l = p.length();
        if (l < 1e-6) {
            ref = (Math.abs(v.x) < 0.85) ? new Vec3(1, 0, 0) : new Vec3(0, 0, 1);
            p = v.cross(ref);
            l = p.length();
        }
        if (l < 1e-6) return new Vec3(1, 0, 0);
        return p.scale(1.0 / l);
    }

    private static float[] depthColor(int depth) {
        return switch (depth) {
            case 5  -> new float[]{ 1.00f, 1.00f, 1.00f };
            case 4  -> new float[]{ 0.85f, 0.97f, 1.00f };
            case 3  -> new float[]{ 0.52f, 0.82f, 1.00f };
            case 2  -> new float[]{ 0.20f, 0.55f, 1.00f };
            case 1  -> new float[]{ 0.06f, 0.28f, 0.95f };
            default -> new float[]{ 0.02f, 0.10f, 0.80f };
        };
    }
}
