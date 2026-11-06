package com.example.aeronautics_ik.turret;

import com.example.aeronautics_ik.turret.TargetFilter.Kind;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Finding a target and turning the head onto it: the one component all three turrets share.
 *
 * Everything is worked out in the turret's own frame ({@link TurretMount}), so a turret on a wall, a ceiling or a
 * rolling ship behaves exactly like one on the ground. Scans run every {@link #SCAN_INTERVAL} ticks, staggered between
 * turrets, from a shared cache ({@link TargetScanCache}); between scans a tick is only some vector maths. An unpowered
 * turret does no scanning at all. A target is kept for as long as it stays valid, so turrets don't flick between mobs.
 */
public final class TurretTargeting {

    public static final int SCAN_INTERVAL = TargetScanCache.MAX_AGE;
    /** The barrel must be this close to its aim before the weapon may fire. */
    private static final double FIRE_TOLERANCE = 5.0;
    /** A target is dropped a little further out than it's picked up, so one at the edge doesn't flicker. */
    private static final double KEEP_MARGIN = 1.15;
    /** Line-of-sight raycasts per scan: the nearest few candidates, not everything in range. */
    private static final int MAX_SIGHT_CHECKS = 4;

    // Settings (saved)
    private int categories = TargetFilter.DEFAULT;
    private float restYaw, restPitch;
    @Nullable private UUID owner;

    // State
    private float yaw, pitch;
    @Nullable private LivingEntity target;
    private Vec3 targetLast = Vec3.ZERO;
    private Vec3 targetVelocity = Vec3.ZERO;
    private boolean aligned;

    // ── Each tick ───────────────────────────────────────────────────────────

    /**
     * @param shotSpeed speed of the weapon's shots in blocks per tick, for leading a moving target; 0 for instant hits
     * @return true if the head moved
     */
    public boolean tick(ServerLevel level, TurretMount mount, TurretType type, boolean powered, int scanSlot, double shotSpeed) {
        float oldYaw = yaw, oldPitch = pitch;
        if (!powered) {
            target = null;
            aligned = false;
            turnTowards(restYaw, restPitch, type.turnSpeed * 0.5);
            return yaw != oldYaw || pitch != oldPitch;
        }

        if (target != null && (!keeps(target, mount, type) || !level.isPositionEntityTicking(target.blockPosition()))) target = null;
        if (TargetFilter.scanDue(level.getGameTime(), scanSlot, SCAN_INTERVAL)) {
            if (target != null && !hasClearShot(level, mount, type, target)) target = null;
            if (target == null) acquire(level, mount, type);
        }

        double aimYaw = restYaw, aimPitch = restPitch;
        if (target != null) {
            Vec3 now = target.getBoundingBox().getCenter();
            targetVelocity = targetLast == Vec3.ZERO ? Vec3.ZERO : targetVelocity.scale(0.6).add(now.subtract(targetLast).scale(0.4));
            targetLast = now;
            Vector3d local = mount.toLocal(aimPoint(mount, now, shotSpeed).subtract(mount.pivot()));
            aimYaw = TurretAim.yawOf(local);
            aimPitch = TurretAim.clampPitch(TurretAim.pitchOf(local));
        }
        turnTowards(aimYaw, aimPitch, type.turnSpeed);
        aligned = TurretAim.separation(yaw, pitch, aimYaw, aimPitch) <= FIRE_TOLERANCE;
        return yaw != oldYaw || pitch != oldPitch;
    }

    private void turnTowards(double aimYaw, double aimPitch, double speed) {
        yaw = (float) TurretAim.stepYaw(yaw, aimYaw, speed);
        pitch = (float) TurretAim.stepPitch(pitch, aimPitch, speed);
    }

    /** Where to point so a shot at {@code shotSpeed} meets the target. */
    private Vec3 aimPoint(TurretMount mount, Vec3 now, double shotSpeed) {
        if (shotSpeed <= 0) return now;
        Vec3 rel = now.subtract(mount.pivot());
        double t = TurretAim.interceptTime(new Vector3d(rel.x, rel.y, rel.z),
                new Vector3d(targetVelocity.x, targetVelocity.y, targetVelocity.z), shotSpeed);
        return t > 0 ? now.add(targetVelocity.scale(t)) : now;
    }

    // ── Choosing a target ───────────────────────────────────────────────────

    private void acquire(ServerLevel level, TurretMount mount, TurretType type) {
        Vec3 pivot = mount.pivot();
        double rangeSqr = type.range * type.range;
        List<LivingEntity> candidates = new ArrayList<>();
        for (LivingEntity e : TargetScanCache.around(level, pivot)) {
            if (accepts(e) && pivot.distanceToSqr(e.getBoundingBox().getCenter()) <= rangeSqr && inArc(mount, e)
                    && level.isPositionEntityTicking(e.blockPosition())) candidates.add(e);     // shots can't reach a frozen edge of the world
        }
        if (candidates.isEmpty()) return;
        candidates.sort(Comparator.comparingDouble(e -> pivot.distanceToSqr(e.getBoundingBox().getCenter())));
        for (int i = 0; i < Math.min(MAX_SIGHT_CHECKS, candidates.size()); i++) {
            LivingEntity e = candidates.get(i);
            if (hasClearShot(level, mount, type, e)) {
                target = e;
                targetLast = Vec3.ZERO;
                targetVelocity = Vec3.ZERO;
                return;
            }
        }
    }

    private boolean keeps(LivingEntity e, TurretMount mount, TurretType type) {
        double keep = type.range * KEEP_MARGIN;
        return accepts(e) && mount.pivot().distanceToSqr(e.getBoundingBox().getCenter()) <= keep * keep && inArc(mount, e);
    }

    private static boolean inArc(TurretMount mount, LivingEntity e) {
        return TurretAim.inArc(mount.toLocal(e.getBoundingBox().getCenter().subtract(mount.pivot())));
    }

    /** Sight from the end of the barrel. Sable's raycast sees ships too, the turret's own hull included. */
    private boolean hasClearShot(ServerLevel level, TurretMount mount, TurretType type, LivingEntity e) {
        Vec3 centre = e.getBoundingBox().getCenter();
        Vec3 from = mount.pivot().add(centre.subtract(mount.pivot()).normalize().scale(type.muzzle));
        return clearPath(level, from, centre);
    }

    /** True if nothing solid lies between two world points. */
    public static boolean clearPath(ServerLevel level, Vec3 from, Vec3 to) {
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS;
    }

    /** May this turret shoot that entity? Also decides what its shots hit on the way, so friends are safe. */
    public boolean accepts(LivingEntity e) {
        return accepts(e, categories, owner);
    }

    public static boolean accepts(LivingEntity e, int categories, @Nullable UUID owner) {
        if (!e.isAlive() || e.isSpectator() || e.isInvulnerable()) return false;
        if (!TargetFilter.accepts(categories, kindOf(e))) return false;
        if (e instanceof Player p && (p.isCreative() || p.getUUID().equals(owner))) return false;
        return !(e instanceof OwnableEntity pet && owner != null && owner.equals(pet.getOwnerUUID()));
    }

    /** The one place that sorts entities into the target categories. Sentinels and other flyers are all {@link Enemy}. */
    public static Kind kindOf(LivingEntity e) {
        if (e instanceof Player) return Kind.PLAYER;
        if (e instanceof Enemy) return Kind.HOSTILE;
        if (e instanceof Animal || e instanceof WaterAnimal || e instanceof AmbientCreature) return Kind.ANIMAL;
        return Kind.OTHER;
    }

    // ── Settings and state ──────────────────────────────────────────────────

    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
    @Nullable public LivingEntity target() { return target; }
    public boolean aligned() { return aligned; }
    public int categories() { return categories; }
    public float restYaw() { return restYaw; }
    public float restPitch() { return restPitch; }
    @Nullable public UUID owner() { return owner; }

    public boolean atRest() {
        return Math.abs(TurretAim.wrap(yaw - restYaw)) < 0.01 && Math.abs(pitch - restPitch) < 0.01;
    }

    public void configure(int categories, float restYaw, float restPitch) {
        this.categories = TargetFilter.sanitize(categories);
        this.restYaw = (float) TurretAim.wrap(restYaw);
        this.restPitch = (float) TurretAim.clampPitch(restPitch);
        target = null;
    }

    /** New turrets look where they were placed looking. */
    public void place(@Nullable UUID owner, float restYaw) {
        this.owner = owner;
        this.restYaw = yaw = (float) TurretAim.wrap(restYaw);
    }

    public void save(CompoundTag tag) {
        tag.putInt("Categories", categories);
        tag.putFloat("RestYaw", restYaw);
        tag.putFloat("RestPitch", restPitch);
        tag.putFloat("Yaw", yaw);
        tag.putFloat("Pitch", pitch);
        if (owner != null) tag.putUUID("Owner", owner);
    }

    public void load(CompoundTag tag) {
        if (tag.contains("Categories")) categories = TargetFilter.sanitize(tag.getInt("Categories"));
        restYaw = tag.getFloat("RestYaw");
        restPitch = tag.getFloat("RestPitch");
        yaw = tag.getFloat("Yaw");
        pitch = tag.getFloat("Pitch");
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
    }
}
