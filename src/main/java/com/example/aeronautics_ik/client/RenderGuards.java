package com.example.aeronautics_ik.client;

import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Block entity renderers can be handed a block entity that no longer exists: a renderer list (vanilla's or Sable's
 * for ships) that missed the removal still holds it. Such a reference must draw nothing, or it shows as a ghost of a
 * block that was broken.
 */
public final class RenderGuards {

    private RenderGuards() {}

    /** True if this block entity was removed or replaced in its level. */
    public static boolean stale(BlockEntity be) {
        return be.isRemoved() || be.getLevel() == null || be.getLevel().getBlockEntity(be.getBlockPos()) != be;
    }
}
