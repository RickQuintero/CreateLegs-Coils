package com.example.aeronautics_ik.turret;

import com.example.aeronautics_ik.registry.ModDamageTypes;
import dev.ryanhcode.sable.Sable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * A continuous beam along the barrel. It stops at the first solid block or the first entity the turret may shoot.
 * Incendiary mode sets what it touches alight; explosive mode sets off small blasts where it lands.
 */
public final class LaserWeapon implements TurretWeapon {

    private static final int TRACE_INTERVAL = 2;
    private static final int DAMAGE_INTERVAL = 5;
    private static final float DAMAGE = 3.0f;       // 12 health per second
    private static final int FIRE_INTERVAL = 10;
    private static final float BURN_SECONDS = 5;
    private static final int BLAST_INTERVAL = 15;
    /** A third of TNT's power of 4. */
    private static final float BLAST_POWER = 4.0f / 3.0f;
    /** No blasts this close to the muzzle: the turret shouldn't blow itself up on a neighbouring block. */
    private static final double BLAST_MIN_DISTANCE = 4.0;

    @Override
    public void fire(Shot s) {
        if (s.firing() % TRACE_INTERVAL != 0) return;
        ServerLevel level = s.level();
        Vec3 from = s.muzzle();
        Vec3 to = from.add(s.aim().scale(TurretType.LASER.range));

        // Ships are searched too; a hit on one comes back in ship coordinates.
        BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        boolean hitBlock = block.getType() != HitResult.Type.MISS;
        Vec3 end = hitBlock ? Sable.HELPER.projectOutOfSubLevel(level, block.getLocation()) : to;

        LivingEntity victim = firstEntity(s, from, end);
        if (victim != null) end = victim.getBoundingBox().inflate(0.3).clip(from, end).orElse(end);
        double length = from.distanceTo(end);
        s.turret().setBeamLength((float) length);

        boolean explosive = s.turret().laserExplosive();
        if (victim != null && s.firing() % DAMAGE_INTERVAL == 0) {
            victim.invulnerableTime = 0;
            victim.hurt(ModDamageTypes.laserBeam(level), DAMAGE);
            if (!explosive) victim.igniteForSeconds(BURN_SECONDS);
        }
        if (explosive) {
            if ((victim != null || hitBlock) && s.firing() % BLAST_INTERVAL == 0 && length >= BLAST_MIN_DISTANCE) {
                level.explode(null, ModDamageTypes.laserBeam(level), null, end.x, end.y, end.z, BLAST_POWER, false, Level.ExplosionInteraction.TNT);
            }
        } else if (victim == null && hitBlock && s.firing() % FIRE_INTERVAL == 0) {
            ignite(level, block);
        }
    }

    /** The nearest entity on the beam that the turret may shoot. */
    @Nullable
    private static LivingEntity firstEntity(Shot s, Vec3 from, Vec3 to) {
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        AABB beam = new AABB(from, to).inflate(1);
        for (LivingEntity e : TargetScanCache.around(s.level(), from)) {
            if (!beam.intersects(e.getBoundingBox()) || !s.turret().targeting().accepts(e)) continue;
            Optional<Vec3> hit = e.getBoundingBox().inflate(0.3).clip(from, to);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(from);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }

    /** Lights the block's surface, as a fire charge would. Also used by plasma bolts. */
    public static void ignite(ServerLevel level, BlockHitResult hit) {
        Direction side = hit.getDirection();
        BlockPos fire = hit.getBlockPos().relative(side);
        if (level.isEmptyBlock(fire) && BaseFireBlock.canBePlacedAt(level, fire, side.getOpposite())) {
            level.setBlockAndUpdate(fire, BaseFireBlock.getState(level, fire));
        }
    }
}
