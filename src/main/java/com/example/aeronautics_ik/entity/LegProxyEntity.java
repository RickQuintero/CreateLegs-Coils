package com.example.aeronautics_ik.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * A client-only stand-in for a leg on a Sable ship: it exists only so the leg is drawn as an entity.
 *
 * <p>Why: shader packs (Iris) draw a shadow pass with the world's terrain, entities and the block entities of world
 * chunks, but not the block entities of Sable ships. A leg drawn by its controller's block entity renderer therefore
 * cast no shadow on a ship (it does in the world). Drawn by an entity it goes through the same pipeline as any mob:
 * main pass and shadow pass, lit and shaded by the pack. No custom shadow system.
 *
 * <p>Spawned and moved by {@code LegProxies} on the client only (never on the server, never saved, no physics, no
 * collisions); drawn by {@code LegProxyRenderer}, which calls the controller's own leg drawing.
 */
public class LegProxyEntity extends Entity {

    /** The leg controller this stands in for (its block position, in the ship's plot). */
    public BlockPos anchor = BlockPos.ZERO;
    /** What the leg can reach, world space: the entity is culled (main and shadow pass) against this. */
    public AABB reach = new AABB(0, 0, 0, 0, 0, 0);

    public LegProxyEntity(EntityType<? extends LegProxyEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}

    /** Moved by its manager each tick; nothing of its own to do. */
    @Override public void tick() {}

    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean displayFireAnimation() { return false; }
    @Override public boolean isAttackable() { return false; }

    @Override
    public AABB getBoundingBoxForCulling() {
        return reach;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128 * 128;
    }
}
