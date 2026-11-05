package com.example.aeronautics_ik.client.sound;

import com.example.aeronautics_ik.network.ElectricArcStatePacket;
import com.example.aeronautics_ik.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/**
 * Client-side one-shot sounds for Electro Lift Coils: spark crackles and plasma discharges (their hum was removed,
 * it drowned everything else out).
 *
 * <p>Superconductors no longer come through here: their hum is one per ship, in
 * {@link com.example.aeronautics_ik.client.SuperconductorField}.
 */
public final class BlockSoundManager {

    private BlockSoundManager() {}

    private static final Random RNG = new Random();
    private static final float COIL_FALLOFF_RADIUS = 15f;

    public static void receive(ElectricArcStatePacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getSoundManager() == null || !pkt.isCoil()) return;
        handleCoil(mc, new Vec3(pkt.posX(), pkt.posY(), pkt.posZ()), pkt.power());
    }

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
}
