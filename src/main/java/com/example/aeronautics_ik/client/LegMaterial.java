package com.example.aeronautics_ik.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How a leg part looks, borrowed from a block: the textures Minecraft itself uses to draw that block (its baked
 * model's faces, so any block works, modded ones included, with no texture list of our own), its tint (grass,
 * leaves), whether it's see-through (glass, ice), and how it's lit ({@link PartLight}): a block that glows (Sea
 * Lantern, Glowstone, Magma, a modded block with glowing faces) makes the part glow the same way, from the block's
 * own properties rather than a list of glowing blocks.
 *
 * <p>The block below a Brain Controller dresses its leg segments, the block above its knees and foot. Air, or a block
 * with no ordinary model (chests, signs, other block entities), falls back to the default: iron segments, polished
 * blackstone joints.
 *
 * <p>The parts that only depend on the block state (sprites, render type, baked face light) are worked out once per
 * state and kept until the block models are reloaded; each frame only reads the cheap, position-dependent bits (tint,
 * light emission).
 *
 * @param side       texture for the long faces (the block's side)
 * @param end        texture for the end faces (the block's top)
 * @param emission   the block's light emission, 0..15
 * @param fullBright whether the block renders full bright
 * @param sideBaked  light baked into the side face (packed), 0 if none
 * @param endBaked   light baked into the top face (packed), 0 if none
 */
public record LegMaterial(TextureAtlasSprite side, TextureAtlasSprite end, int color, RenderType renderType,
                          int emission, boolean fullBright, int sideBaked, int endBaked) {

    public static final BlockState DEFAULT_SEGMENTS = Blocks.IRON_BLOCK.defaultBlockState();
    public static final BlockState DEFAULT_JOINTS = Blocks.POLISHED_BLACKSTONE.defaultBlockState();

    /** Per block state: what the baked model gives. Render thread only. */
    private static final Map<BlockState, Look> LOOKS = new HashMap<>();

    private record Look(BakedModel model, TextureAtlasSprite side, TextureAtlasSprite end, int tintIndex,
                        RenderType renderType, int sideBaked, int endBaked) {}

    public static LegMaterial below(Level level, BlockPos controller) {
        return of(level, controller.below(), DEFAULT_SEGMENTS);
    }

    public static LegMaterial above(Level level, BlockPos controller) {
        return of(level, controller.above(), DEFAULT_JOINTS);
    }

    /** The light to draw a side (or end) face with, given the world light where the part is. */
    public int light(int world, boolean endFace) {
        return PartLight.of(world, emission, endFace ? endBaked : sideBaked, fullBright);
    }

    /** The look of the block at {@code pos}, or {@code fallback}'s when there's no usable block there. */
    public static LegMaterial of(Level level, BlockPos pos, BlockState fallback) {
        BlockState state = level.getBlockState(pos);
        if (!usable(state)) state = fallback;
        Look look = look(state);
        int color = 0xFFFFFFFF;
        if (look.tintIndex >= 0) color = 0xFF000000 | Minecraft.getInstance().getBlockColors().getColor(state, level, pos, look.tintIndex);
        return new LegMaterial(look.side, look.end, color, look.renderType,
                state.getLightEmission(level, pos), state.emissiveRendering(level, pos), look.sideBaked, look.endBaked);
    }

    /** A block that's drawn as an ordinary model (not air, not a block-entity-only render like a chest). */
    private static boolean usable(BlockState state) {
        return !state.isAir() && state.getRenderShape() == RenderShape.MODEL;
    }

    private static Look look(BlockState state) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        Look cached = LOOKS.get(state);
        if (cached != null && cached.model == model) return cached;   // a resource reload bakes new models
        Look look = bake(state, model);
        LOOKS.put(state, look);
        return look;
    }

    private static Look bake(BlockState state, BakedModel model) {
        BakedQuad side = firstQuad(model, state, Direction.NORTH);
        BakedQuad end = firstQuad(model, state, Direction.UP);
        if (side == null) side = end;
        if (end == null) end = side;
        TextureAtlasSprite particle = model.getParticleIcon(ModelData.EMPTY);
        TextureAtlasSprite sideSprite = side != null ? side.getSprite() : particle;
        TextureAtlasSprite endSprite = end != null ? end.getSprite() : particle;

        BakedQuad tinted = side != null && side.isTinted() ? side : end != null && end.isTinted() ? end : null;
        int tintIndex = tinted != null ? tinted.getTintIndex() : -1;

        ChunkRenderTypeSet layers = model.getRenderTypes(state, RandomSource.create(42L), ModelData.EMPTY);
        RenderType type;
        if (layers.contains(RenderType.translucent())) type = RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS);
        else if (layers.contains(RenderType.cutout()) || layers.contains(RenderType.cutoutMipped())) type = RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS);
        else type = RenderType.entitySolid(TextureAtlas.LOCATION_BLOCKS);
        return new Look(model, sideSprite, endSprite, tintIndex, type, bakedLight(side), bakedLight(end));
    }

    /** Light NeoForge baked into a face's lightmap slot (per-face {@code neoforge_data} emissivity); 0 for most. */
    private static int bakedLight(BakedQuad quad) {
        return quad == null ? 0 : quad.getVertices()[IQuadTransformer.UV2];
    }

    /** The first quad facing {@code face}, else any quad of the model (blocks like stairs keep theirs unculled). */
    private static BakedQuad firstQuad(BakedModel model, BlockState state, Direction face) {
        RandomSource random = RandomSource.create(42L);
        List<BakedQuad> quads = model.getQuads(state, face, random);
        if (!quads.isEmpty()) return quads.get(0);
        for (BakedQuad q : model.getQuads(state, null, random)) {
            if (q.getDirection() == face) return q;
        }
        return null;
    }
}
