package com.example.aeronautics_ik.item;

import com.example.aeronautics_ik.network.CoilBeamPacket;
import com.example.aeronautics_ik.registry.ModDamageTypes;
import com.example.aeronautics_ik.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Coil Weapon — the Electro Lift Coil's electromagnetic discharge turned into a short-range weapon.
 *
 * Hold right-click to fire. Every living thing in a cone in front of the player, within {@link #RANGE} blocks
 * and in line of sight (up to {@link #MAX_TARGETS}, nearest first), is arced and takes heavy electrical damage
 * for as long as it stays in range. Damage pulses every {@link #PULSE_TICKS} ticks, matching vanilla's
 * invulnerability window so no hit is wasted, and falls to half at the edge of range. The damage type causes no
 * knockback, so targets aren't pushed out of reach.
 *
 * The server picks the targets and deals damage; it tells nearby clients who is firing at whom
 * ({@link CoilBeamPacket}). Clients draw the bolts with the Electro Lift Coil's arc renderer, throw the same
 * spark particles and play the coil's sounds ({@code client/CoilBeamEffects}).
 */
public class CoilWeaponItem extends Item {

    /** Maximum reach in blocks. Short on purpose: this is not a sniper. */
    public static final double RANGE = 10.0;
    /** Full damage up to this distance, then it falls linearly to half at {@link #RANGE}. */
    public static final double FULL_DAMAGE_RANGE = 5.0;
    public static final int MAX_TARGETS = 4;
    /** Damage per pulse at close range (4.5 hearts). Two pulses a second → 18 health per second per target. */
    public static final float PULSE_DAMAGE = 9.0f;
    public static final int PULSE_TICKS = 10;
    /** Half-angle of the firing cone. */
    private static final double CONE_COS = Math.cos(Math.toRadians(28));
    private static final int SYNC_TICKS = 2;

    public CoilWeaponItem(Properties properties) {
        super(properties);
    }

    // ── Using ───────────────────────────────────────────────────────────────

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        if (!level.isClientSide) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    ModSounds.COIL_DISCHARGE.get(), SoundSource.PLAYERS, 0.7f, 1.15f);
        }
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remainingTicks) {
        if (!(level instanceof ServerLevel server) || !(user instanceof Player player)) return;
        int firing = getUseDuration(stack, user) - remainingTicks;

        List<LivingEntity> targets = findTargets(player);
        if (firing % PULSE_TICKS == 0) {
            for (LivingEntity target : targets) {
                double dist = player.getEyePosition().distanceTo(target.getBoundingBox().getCenter());
                float falloff = dist <= FULL_DAMAGE_RANGE ? 1f
                        : (float) (1.0 - 0.5 * (dist - FULL_DAMAGE_RANGE) / (RANGE - FULL_DAMAGE_RANGE));
                target.hurt(ModDamageTypes.coilDischarge(player), PULSE_DAMAGE * falloff);
            }
            if (!targets.isEmpty()) {
                LivingEntity first = targets.get(0);
                server.playSound(null, first.getX(), first.getY() + first.getBbHeight() * 0.5, first.getZ(),
                        ModSounds.COIL_DISCHARGE.get(), SoundSource.PLAYERS, 0.45f,
                        0.9f + server.random.nextFloat() * 0.25f);
            }
        }
        if (firing % SYNC_TICKS == 0) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
                    new CoilBeamPacket(player.getId(), true, targets.stream().mapToInt(LivingEntity::getId).toArray()));
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remainingTicks) {
        stopBeam(level, user);
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity user, int remainingTicks) {
        stopBeam(user.level(), user);
    }

    private static void stopBeam(Level level, LivingEntity user) {
        if (!level.isClientSide) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(user, new CoilBeamPacket(user.getId(), false, new int[0]));
        }
    }

    // ── Targeting ───────────────────────────────────────────────────────────

    /**
     * Living things in the firing cone, within range and line of sight, nearest first. The cone is tested
     * against the point of each target's hitbox closest to the aim line, so big mobs are easy to hit.
     */
    public static List<LivingEntity> findTargets(Player player) {
        Level level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        AABB search = player.getBoundingBox().expandTowards(look.scale(RANGE)).inflate(3.0);

        List<LivingEntity> hits = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, search, e -> canTarget(player, e))) {
            AABB box = e.getBoundingBox();
            Vec3 centre = box.getCenter();
            double along = centre.subtract(eye).dot(look);
            if (along <= 0) continue;
            Vec3 onLine = eye.add(look.scale(along));
            Vec3 closest = new Vec3(clamp(onLine.x, box.minX, box.maxX), clamp(onLine.y, box.minY, box.maxY),
                    clamp(onLine.z, box.minZ, box.maxZ));
            Vec3 to = closest.subtract(eye);
            double dist = to.length();
            if (dist > RANGE) continue;
            if (dist > 0.5 && to.scale(1.0 / dist).dot(look) < CONE_COS) continue;
            if (!clearPath(level, player, eye, closest)) continue;
            hits.add(e);
        }
        hits.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
        return hits.size() > MAX_TARGETS ? hits.subList(0, MAX_TARGETS) : hits;
    }

    private static boolean canTarget(Player player, LivingEntity e) {
        if (e == player || !e.isAlive() || e.isSpectator() || e.isInvulnerable()) return false;
        if (player.isAlliedTo(e) || e.isPassengerOfSameVehicle(player)) return false;
        if (e instanceof Player other && (other.isCreative() || !player.canHarmPlayer(other))) return false;
        return !(e instanceof OwnableEntity pet && player.equals(pet.getOwner()));
    }

    private static boolean clearPath(Level level, Player player, Vec3 from, Vec3 to) {
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(from) >= from.distanceTo(to) - 0.3;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ── Tooltip ─────────────────────────────────────────────────────────────

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.aeronautics_ik.coil_weapon.tooltip.use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.aeronautics_ik.coil_weapon.tooltip.range").withStyle(ChatFormatting.DARK_AQUA));
    }
}
