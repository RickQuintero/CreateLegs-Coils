package com.example.aeronautics_ik.entity;

import com.example.aeronautics_ik.client.ClientPacketHandlers;
import com.example.aeronautics_ik.registry.ModDamageTypes;
import com.example.aeronautics_ik.registry.ModEntityTypes;
import com.example.aeronautics_ik.registry.ModParticles;
import com.example.aeronautics_ik.turret.LaserWeapon;
import com.example.aeronautics_ik.turret.TurretTargeting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * A Plasma Turret's bolt: flies straight at a constant speed, no gravity and no drag, burning out at the end of its
 * range. It burns what it hits and sets fire where it lands. It passes through anything its turret isn't set to shoot,
 * so bolts don't hit the crew on the way to a target. Never saved: a bolt only lives for a moment.
 */
public class PlasmaBoltEntity extends Projectile {

    /** Blocks per tick. */
    public static final double SPEED = 3.0;
    private static final float DAMAGE = 3.0f;       // five bolts a second: 15 health per second, plus burning
    private static final float BURN_SECONDS = 4;
    private static final byte IMPACT_EVENT = 3;

    private int life;
    private int categories;
    @Nullable private UUID turretOwner;

    public PlasmaBoltEntity(EntityType<? extends PlasmaBoltEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public static void shoot(ServerLevel level, Vec3 muzzle, Vec3 aim, double range, TurretTargeting rules) {
        PlasmaBoltEntity bolt = new PlasmaBoltEntity(ModEntityTypes.PLASMA_BOLT.get(), level);
        bolt.setPos(muzzle);
        bolt.setDeltaMovement(aim.scale(SPEED));
        bolt.life = (int) Math.ceil(range / SPEED);
        bolt.categories = rules.categories();
        bolt.turretOwner = rules.owner();
        level.addFreshEntity(bolt);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void tick() {
        super.tick();
        Level level = level();
        if (level.isClientSide) {
            ClientPacketHandlers.plasmaBoltTick(this);
            if (tickCount % 2 == 0) level.addParticle(ModParticles.ELECTRIC_ARC.get(), getX(), getY(), getZ(), 0, 0, 0);
        } else {
            HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
            if (hit.getType() != HitResult.Type.MISS) {
                onHit(hit);
                level.broadcastEntityEvent(this, IMPACT_EVENT);     // for the sound: clients don't work out hits
                discard();
                return;
            }
            if (--life <= 0 || !((ServerLevel) level).isPositionEntityTicking(BlockPos.containing(position().add(getDeltaMovement())))) {
                discard();      // past the ticking world a bolt would freeze there, and pile up with the ones behind it
                return;
            }
        }
        setPos(position().add(getDeltaMovement()));
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        return e instanceof LivingEntity living && TurretTargeting.accepts(living, categories, turretOwner);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (level() instanceof ServerLevel level && result.getEntity() instanceof LivingEntity victim) {
            victim.invulnerableTime = 0;     // rapid fire: every bolt counts
            victim.hurt(ModDamageTypes.plasmaBolt(level, this), DAMAGE);
            victim.igniteForSeconds(BURN_SECONDS);
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (level() instanceof ServerLevel level) LaserWeapon.ignite(level, result);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == IMPACT_EVENT) ClientPacketHandlers.plasmaBoltImpact(this);
        else super.handleEntityEvent(id);
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256 * 256;
    }
}
