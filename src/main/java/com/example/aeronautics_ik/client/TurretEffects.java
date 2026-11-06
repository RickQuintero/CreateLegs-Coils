package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.TurretBlockEntity;
import com.example.aeronautics_ik.client.sound.CoilWeaponSoundInstance;
import com.example.aeronautics_ik.network.TurretStatePacket;
import com.example.aeronautics_ik.registry.ModSounds;
import com.example.aeronautics_ik.turret.TurretAim;
import com.example.aeronautics_ik.turret.TurretFrame;
import com.example.aeronautics_ik.turret.TurretMount;
import com.example.aeronautics_ik.turret.TurretType;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Client side of the turrets: turning state packets into the head's aim, and the sound and sparks of a running weapon.
 *
 * The Laser and Plasma Turrets' sounds are in {@link TurretAudio}.
 *
 * Coil Turrets use the Coil Weapon's own pieces ({@link CoilBeamEffects#drawBolts}, its sparks, sounds and hum) drawn in
 * the same pass; only the muzzle differs, here the end of the barrel. The laser's beam is drawn by {@link TurretRenderer}.
 * World raycasts stay in the client tick, never on the render thread, for the reason {@link ElectricArcRenderer} gives.
 */
@EventBusSubscriber(modid = AeronauticsIK.MOD_ID, value = Dist.CLIENT)
public final class TurretEffects {

    /** A weapon stops if no update arrives for this long (the server sends one at least every 4 ticks). */
    private static final long TTL_MS = 500;
    private static final Random RNG = new Random();

    private static final class Active {
        int[] targets = new int[0];
        long lastUpdate;
        Vec3 sputterEnd;
        CoilWeaponSoundInstance hum;
    }

    private static final Map<BlockPos, Active> ACTIVE = new HashMap<>();

    private TurretEffects() {}

    public static void receive(TurretStatePacket pkt) {
        ClientLevel level = Minecraft.getInstance().level;
        if (!(level.getBlockEntity(pkt.pos()) instanceof TurretBlockEntity be)) return;
        be.clientState(pkt.yaw(), pkt.pitch(), pkt.firing(), pkt.beam());
        TurretAudio.state(be, pkt.firing());
        if (!pkt.firing()) {
            stop(ACTIVE.remove(pkt.pos()));
            return;
        }
        if (be.type() == TurretType.PLASMA) return;   // a bolt carries its own sound and light
        Active a = ACTIVE.computeIfAbsent(pkt.pos().immutable(), p -> new Active());
        a.targets = pkt.arcTargets();
        a.lastUpdate = System.currentTimeMillis();
    }

    private static void stop(Active a) {
        if (a != null && a.hum != null) a.hum.fadeOut();
    }

    public static boolean hasBolts() {
        return !ACTIVE.isEmpty();
    }

    /** Where the barrel ends right now, in the world, as drawn. */
    static Vec3 muzzle(ClientLevel level, TurretBlockEntity be, float partialTick) {
        Vec3 block = muzzleInBlockFrame(be, partialTick);
        Vector3d p = new Vector3d(block.x, block.y, block.z);
        Pose3dc pose = LegMesh.renderPose(level, be.getBlockPos(), partialTick);
        if (pose != null) pose.transformPosition(p);
        return new Vec3(p.x, p.y, p.z);
    }

    /** The same point in the block's own coordinates: the world on the ground, the ship's plot on a ship. */
    static Vec3 muzzleInBlockFrame(TurretBlockEntity be, float partialTick) {
        TurretFrame frame = be.frame();
        double yaw = Mth.rotLerp(partialTick, be.yawO, be.yaw), pitch = Mth.lerp(partialTick, be.pitchO, be.pitch);
        Vector3d local = TurretAim.direction(yaw, pitch).mul(be.type().muzzle).add(0, TurretMount.PIVOT_LIFT, 0);
        BlockPos pos = be.getBlockPos();
        Vector3d p = frame.toBlock(local).add(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        return new Vec3(p.x, p.y, p.z);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        long now = System.currentTimeMillis();
        ACTIVE.entrySet().removeIf(e -> {
            boolean dead = level == null || now - e.getValue().lastUpdate > TTL_MS
                    || !(level.getBlockEntity(e.getKey()) instanceof TurretBlockEntity);
            if (dead) stop(e.getValue());
            return dead;
        });
        if (level == null) return;

        for (Map.Entry<BlockPos, Active> e : ACTIVE.entrySet()) {
            if (!(level.getBlockEntity(e.getKey()) instanceof TurretBlockEntity be)) continue;
            Active a = e.getValue();
            Vec3 muzzle = muzzle(level, be, 1f);
            if (be.type() == TurretType.COIL) {
                if (a.hum == null || a.hum.isStopped()) {
                    BlockPos key = e.getKey();
                    a.hum = new CoilWeaponSoundInstance(() -> muzzle(level, be, 1f), () -> ACTIVE.containsKey(key));
                    mc.getSoundManager().play(a.hum);
                }
                coilTick(level, be, a, muzzle);
            } else {
                laserTick(level, be, muzzle);
            }
        }
    }

    /** The Coil Weapon's tick, with the barrel in place of the player's look. */
    private static void coilTick(ClientLevel level, TurretBlockEntity be, Active a, Vec3 muzzle) {
        Vec3 ahead = muzzle.add(aim(level, be).scale(CoilBeamEffects.SPUTTER_RANGE));
        BlockHitResult hit = level.clip(new ClipContext(muzzle, ahead, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        a.sputterEnd = hit.getType() == HitResult.Type.BLOCK ? dev.ryanhcode.sable.Sable.HELPER.projectOutOfSubLevel(level, hit.getLocation()) : ahead;

        CoilBeamEffects.sparks(level, muzzle, 1);
        Vec3 struck = null;
        for (int id : a.targets) {
            if (level.getEntity(id) instanceof LivingEntity t && t.isAlive()) {
                struck = t.getBoundingBox().getCenter();
                CoilBeamEffects.sparks(level, struck, 3);
            }
        }
        if (struck == null && hit.getType() == HitResult.Type.BLOCK) CoilBeamEffects.sparks(level, a.sputterEnd, 2);
        if (RNG.nextFloat() < (struck != null ? 0.35f : 0.15f)) {
            CoilBeamEffects.playAt(struck != null ? struck : a.sputterEnd, ModSounds.COIL_SPARK.get(),
                    0.25f + RNG.nextFloat() * 0.15f, 0.9f + RNG.nextFloat() * 0.4f);
        }
    }

    /** Sparks where the beam lands. */
    private static void laserTick(ClientLevel level, TurretBlockEntity be, Vec3 muzzle) {
        if (be.clientBeam < be.type().range - 0.5) {
            CoilBeamEffects.sparks(level, muzzle.add(aim(level, be).scale(be.clientBeam)), 2);
        }
    }

    static Vec3 aim(ClientLevel level, TurretBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        Vector3d dir = be.frame().toBlock(TurretAim.direction(be.yaw, be.pitch));
        Pose3dc pose = LegMesh.renderPose(level, pos, 1f);
        if (pose != null) pose.orientation().transform(dir);
        return new Vec3(dir.x, dir.y, dir.z);
    }

    /** This frame's bolts for every Coil Turret; called from {@link ElectricArcRenderer}'s pass. */
    public static void buildBolts(List<float[]> out, float partialTick, long gameTime) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        for (Map.Entry<BlockPos, Active> e : ACTIVE.entrySet()) {
            if (!(level.getBlockEntity(e.getKey()) instanceof TurretBlockEntity be) || be.type() != TurretType.COIL) continue;
            CoilBeamEffects.drawBolts(out, muzzle(level, be, partialTick), e.getValue().targets, e.getValue().sputterEnd,
                    e.getKey().hashCode(), partialTick, gameTime);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) ACTIVE.clear();
    }
}
