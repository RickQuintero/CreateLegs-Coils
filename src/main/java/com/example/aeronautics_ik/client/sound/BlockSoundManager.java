package com.example.aeronautics_ik.client.sound;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.network.ElectricArcStatePacket;
import com.example.aeronautics_ik.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Client-side manager for all block ambient and event sounds.
 *
 * ElectroLiftCoil : spark crackles + plasma discharge one-shots only.
 *                   The hum has been removed — it dominated all other audio.
 *
 * Superconductor  : looping hum started once on first packet, with orphan
 *                   detection so it recovers if the engine silently drops
 *                   the play request.  Stopped only on level unload.
 */
@EventBusSubscriber(modid = AeronauticsIK.MOD_ID,
                    bus   = EventBusSubscriber.Bus.GAME,
                    value = Dist.CLIENT)
public final class BlockSoundManager {

    private BlockSoundManager() {}

    private static final Map<BlockPos, SuperconductorSoundInstance> SUPER_HUM = new HashMap<>();
    private static final Random RNG = new Random();

    // ── Entry point ───────────────────────────────────────────────────────────

    public static void receive(ElectricArcStatePacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getSoundManager() == null) return;

        Vec3     pos = new Vec3(pkt.posX(), pkt.posY(), pkt.posZ());
        BlockPos key = pkt.key();

        if (pkt.isCoil()) {
            handleCoil(mc, pos, pkt.power());
        } else {
            handleSuperconductor(mc, key, pos);
        }
    }

    // ── ElectroLiftCoil: spark + discharge only (hum removed) ────────────────

    private static final float COIL_FALLOFF_RADIUS = 15f;

    private static float coilFalloff(Minecraft mc, Vec3 pos) {
        if (mc.player == null) return 0f;
        double dist = mc.player.position().distanceTo(pos);
        return Math.max(0f, 1f - (float)(dist / COIL_FALLOFF_RADIUS));
    }

    private static void handleCoil(Minecraft mc, Vec3 pos, int power) {
        if (power <= 0) return;

        float falloff = coilFalloff(mc, pos);
        if (falloff < 0.01f) return;

        float t = power / 15.0f;

        float sparkChance = (float) Math.pow(t, 1.5f) * 0.03f;
        if (RNG.nextFloat() < sparkChance) {
            float vol   = (0.02f + t * 0.05f) * falloff;
            float pitch = 0.80f + t * 0.35f + (RNG.nextFloat() - 0.5f) * 0.25f;
            mc.getSoundManager().play(new SimpleSoundInstance(
                    ModSounds.COIL_SPARK.get(), SoundSource.BLOCKS,
                    vol, pitch, SoundInstance.createUnseededRandom(),
                    pos.x, pos.y, pos.z));
        }

        if (power >= 10) {
            float excess = (power - 10) / 5.0f;
            float dischargeChance = excess * excess * 0.006f;
            if (RNG.nextFloat() < dischargeChance) {
                float vol   = (0.03f + t * 0.05f) * falloff;
                float pitch = 0.70f + t * 0.30f + (RNG.nextFloat() - 0.5f) * 0.10f;
                mc.getSoundManager().play(new SimpleSoundInstance(
                        ModSounds.COIL_DISCHARGE.get(), SoundSource.BLOCKS,
                        vol, pitch, SoundInstance.createUnseededRandom(),
                        pos.x, pos.y, pos.z));
            }
        }
    }

    // ── Superconductor: reliable looping hum ──────────────────────────────────

    private static void handleSuperconductor(Minecraft mc, BlockPos key, Vec3 pos) {
        SuperconductorSoundInstance inst = SUPER_HUM.get(key);

        // (Re)start if: never started, self-stopped, OR orphaned (engine dropped it)
        if (inst == null || inst.isStopped() || inst.isOrphaned()) {
            inst = new SuperconductorSoundInstance(key, pos);
            SUPER_HUM.put(key, inst);
            mc.getSoundManager().play(inst);
        }

        inst.update(pos);

        // Soft buzz accent — barely-there electrical texture
        if (RNG.nextFloat() < 0.04f) {
            float vol   = 0.02f + RNG.nextFloat() * 0.03f;
            float pitch = 0.90f + RNG.nextFloat() * 0.20f;
            mc.getSoundManager().play(new SimpleSoundInstance(
                    ModSounds.SUPER_BUZZ.get(), SoundSource.BLOCKS,
                    vol, pitch,
                    SoundInstance.createUnseededRandom(),
                    pos.x, pos.y, pos.z));
        }
    }

    // ── Cleanup ───────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            SUPER_HUM.clear();
        }
    }
}
