package com.example.aeronautics_ik.client;

/**
 * The light a leg part is drawn with: the world's light where the part is, raised the same ways Minecraft raises it
 * for the block the part copies. Packed lightmap coordinates throughout (block light in the low 16 bits, sky light in
 * the high 16, each level times 16), as {@code LevelRenderer.getLightColor} and {@code LightTexture.pack} produce.
 *
 * <ul>
 *   <li>A block that gives off light (Sea Lantern, Glowstone: {@code getLightEmission} 15) lifts block light to its
 *       level, exactly as vanilla does for the faces of that block in the world. Sky light stays the world's, so it
 *       still follows day and night where the block's own light is weaker.</li>
 *   <li>A block drawn full bright ({@code emissiveRendering}, the Magma Block) is full bright.</li>
 *   <li>Light baked into a face of the block's model (NeoForge {@code neoforge_data} block/sky light: glowing
 *       overlays on modded blocks) is the minimum for that face, as NeoForge's {@code applyBakedLighting} does.</li>
 * </ul>
 * Anything else (Iron, stone) keeps the world's light unchanged.
 */
public final class PartLight {

    public static final int FULL_BRIGHT = 15 << 20 | 15 << 4;

    private PartLight() {}

    /**
     * @param world      packed light of the world where the part is
     * @param emission   the source block's light emission, 0..15
     * @param baked      packed light baked into the source face, 0 if none
     * @param fullBright whether the source block renders full bright
     */
    public static int of(int world, int emission, int baked, boolean fullBright) {
        if (fullBright) return FULL_BRIGHT;
        int e = Math.max(0, Math.min(15, emission)) << 4;
        int block = Math.max(world & 0xFFFF, Math.max(e, baked & 0xFFFF));
        int sky = Math.max(world >>> 16, baked >>> 16);
        return block | sky << 16;
    }
}
