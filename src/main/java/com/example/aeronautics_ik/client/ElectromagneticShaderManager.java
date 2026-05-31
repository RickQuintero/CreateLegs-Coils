package com.example.aeronautics_ik.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

/**
 * Provides the electromagnetic shader RenderType and a helper to render any
 * BakedModel (OBJ glow mesh) through it.
 *
 * Rendering happens directly inside each block entity renderer so the pose
 * stack — which already includes the Sable contraption world-transform — is
 * correct for both static and ship-mounted blocks.  No manual world-position
 * math is required here.
 */
public final class ElectromagneticShaderManager {

    private static ShaderInstance shader;
    private static RenderType    renderType;

    // ── Iris/Oculus shader-pack detection ─────────────────────────────────────
    // When Iris has a shader pack active it replaces *all* shader programs.
    // Our custom RenderType renders through an Iris-owned G-buffer program it
    // doesn't recognise, producing white/overblown geometry instead of invisible.
    //
    // Strategy (fail-safe):
    //   1. Cache whether Iris/Oculus is even installed (permanent — mod list
    //      never changes at runtime).
    //   2. If installed, attempt `IrisApi.getInstance().isShaderPackInUse()` via
    //      reflection every second.
    //   3. If the reflection call throws for any reason (class renamed, different
    //      build, API version mismatch) we fall back to TRUE — Iris is installed
    //      so we assume a pack might be active.  This is the safe default.
    private static Boolean irisInstalled   = null;   // null = not yet checked
    private static boolean cachedIrisActive = false;
    private static long    lastIrisCheck    = 0L;

    private static boolean isIrisShadersActive() {
        // Step 1: is Iris/Oculus in the mod list? (checked once, cached forever)
        if (irisInstalled == null) {
            irisInstalled =
                net.neoforged.fml.ModList.get().isLoaded("iris") ||
                net.neoforged.fml.ModList.get().isLoaded("oculus");
        }
        if (!irisInstalled) return false;   // not installed → our shader is fine

        // Step 2: Iris IS installed — try to learn whether a pack is active.
        long now = System.currentTimeMillis();
        if (now - lastIrisCheck > 1_000) {
            lastIrisCheck = now;
            try {
                Class<?> api      = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Object   instance = api.getMethod("getInstance").invoke(null);
                cachedIrisActive  = (boolean) instance.getClass()
                        .getMethod("isShaderPackInUse").invoke(instance);
            } catch (Exception ignored) {
                // Reflection failed (class renamed, etc.) — assume pack IS active.
                // Better to suppress the EM effect than render corrupt white blobs.
                cachedIrisActive = true;
            }
        }
        return cachedIrisActive;
    }

    private ElectromagneticShaderManager() {}

    // ── Initialisation ────────────────────────────────────────────────────────

    public static void setShader(ShaderInstance s) {
        shader = s;
        renderType = RenderType.create(
                "aeronautics_ik_electromagnetic",
                DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS,
                4096, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(
                                ElectromagneticShaderManager::getShader))
                        .setTransparencyState(new RenderStateShard.TransparencyStateShard(
                                "em_additive",
                                () -> {
                                    RenderSystem.enableBlend();
                                    RenderSystem.blendFunc(
                                            GlStateManager.SourceFactor.SRC_ALPHA,
                                            GlStateManager.DestFactor.ONE);
                                },
                                () -> {
                                    RenderSystem.disableBlend();
                                    RenderSystem.defaultBlendFunc();
                                }))
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .setCullState(RenderStateShard.NO_CULL)
                        .createCompositeState(false));
    }

    public static ShaderInstance getShader()  { return shader;     }
    public static RenderType    getRenderType() { return renderType; }
    /** True when our custom shader can be used (compiled + no Iris shader pack active). */
    public static boolean isReady()      { return shader != null && renderType != null && !isIrisShadersActive(); }
    /** True when Iris is installed AND a shader pack is currently active. */
    public static boolean isIrisActive() { return isIrisShadersActive(); }

    // ── Per-frame uniform update + buffer flush ───────────────────────────────

    /**
     * Must be called once per frame (from AFTER_BLOCK_ENTITIES) AFTER all
     * block entity renderers have submitted their vertices.  Updates GameTime
     * and flushes the EM render type so the GPU actually draws everything.
     */
    public static void flushFrame(float gameTime) {
        if (!isReady()) return;
        shader.safeGetUniform("GameTime").set(gameTime);
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch(renderType);
    }

    // ── Mesh rendering helper ─────────────────────────────────────────────────

    /**
     * Renders every quad of {@code model} through the electromagnetic RenderType
     * using the supplied RGBA colour.  The caller is responsible for pushing /
     * popping the correct pose (facing rotation + any displacement offset).
     *
     * Vertices are extracted from the baked-quad data (BLOCK format, 8 ints
     * per vertex) by reading just the position floats at indices 0-2.  They
     * are re-emitted as POSITION_COLOR vertices so the EM fragment shader can
     * apply the noise/pulse effect.
     */
    public static void renderMesh(BakedModel model, @Nullable BlockState state,
                                   PoseStack.Pose pose,
                                   MultiBufferSource buf,
                                   int r, int g, int b, int a) {
        if (!isReady()) return;
        VertexConsumer vc = buf.getBuffer(renderType);
        RandomSource rng  = RandomSource.create(42L);
        // Emit quads for each culling direction + un-culled
        for (Direction dir : Direction.values()) {
            for (var quad : model.getQuads(state, dir, rng, ModelData.EMPTY, null)) {
                emitQuad(vc, pose, quad.getVertices(), r, g, b, a);
            }
        }
        for (var quad : model.getQuads(state, null, rng, ModelData.EMPTY, null)) {
            emitQuad(vc, pose, quad.getVertices(), r, g, b, a);
        }
    }

    /** Extract XYZ from a BLOCK-format vertex array (8 ints per vertex). */
    private static void emitQuad(VertexConsumer vc, PoseStack.Pose pose,
                                  int[] verts, int r, int g, int b, int a) {
        for (int i = 0; i < 4; i++) {
            float x = Float.intBitsToFloat(verts[i * 8]);
            float y = Float.intBitsToFloat(verts[i * 8 + 1]);
            float z = Float.intBitsToFloat(verts[i * 8 + 2]);
            vc.addVertex(pose, x, y, z).setColor(r, g, b, a);
        }
    }

    // ── Colour helpers ────────────────────────────────────────────────────────

    public static int alpha(float f) { return clamp(f); }
    private static int clamp(float v) { return Math.min(255, Math.max(0, (int)(v * 255))); }
}
