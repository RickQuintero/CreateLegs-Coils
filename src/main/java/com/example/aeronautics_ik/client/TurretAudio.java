package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.TurretBlockEntity;
import com.example.aeronautics_ik.client.sound.TurretAudioMix;
import com.example.aeronautics_ik.client.sound.TurretAudioMix.ShotMeter;
import com.example.aeronautics_ik.client.sound.TurretAudioMix.Stages;
import com.example.aeronautics_ik.client.sound.TurretLoopSound;
import com.example.aeronautics_ik.entity.PlasmaBoltEntity;
import com.example.aeronautics_ik.registry.ModSounds;
import com.example.aeronautics_ik.turret.TurretType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Everything the Laser and Plasma Turrets sound like. Purely client side: it listens to the state packets and the
 * bolts that already exist, and changes nothing about how the weapons work.
 *
 * Laser: a surge when the beam comes on, a loop for as long as it runs, a burst when it lands on something with a burn
 * loop at that point, and a power-down when it stops. Plasma: a shot per bolt over a reactor loop that they blend into,
 * a charge as it opens up, then impacts where bolts land and a whoosh when one passes the listener.
 *
 * What keeps a ship full of turrets cheap and listenable: loops are started once per run and only faded after that; only
 * the nearest few turrets get a loop; at most a couple of shots start per tick, nearest first; and gains drop as the
 * number of voices rises, so the total stays level. Distances come from sounds.json, as for any Minecraft sound.
 */
@EventBusSubscriber(modid = AeronauticsIK.MOD_ID, value = Dist.CLIENT)
public final class TurretAudio {

    /** A run counts as over if no state arrives for this long (the server sends one at least every 4 ticks). */
    private static final long TTL_MS = 500;

    private static final int MAX_LASER_LOOPS = 4, MAX_PLASMA_LOOPS = 3;
    private static final double LASER_HEARD = 52, PLASMA_LOOP_HEARD = 40, SHOT_HEARD = 68, IMPACT_HEARD = 44;

    private static final float LASER_LOOP = 0.25f, BURN_LOOP = 0.18f, LASER_START = 0.35f, LASER_STOP = 0.3f, LASER_IMPACT = 0.275f;
    /** Ticks after the surge begins before the loop starts to come in under it. */
    private static final int LASER_LOOP_DELAY = 4;
    /** A jump this far means the beam has landed on something new. */
    private static final float NEW_CONTACT = 3f;

    private static final float PLASMA_LOOP = 0.12f, PLASMA_CHARGE = 0.25f, PLASMA_SHOT = 0.5f, PLASMA_IMPACT = 0.6f, PLASMA_FLYBY = 0.45f;
    private static final int SHOTS_PER_TICK = 2, IMPACTS_PER_TICK = 1;
    /** Shots beyond a tick's budget may wait this many ticks; a salvo fired together comes out slightly staggered. */
    private static final int MAX_WAIT = 2;
    /** Shots started in this window count towards ducking; two at once is what a single turret overlaps with itself. */
    private static final int METER_TICKS = 8;
    private static final double OWN_OVERLAP = 2.0;
    /** A bolt's first ticks are its own turret's muzzle: only further out does it count as passing you. */
    private static final int FLYBY_MIN_AGE = 3, FLYBY_GAP = 8;
    private static final double FLYBY_RANGE = 5.0;

    private static final class Voice {
        final BlockPos pos;
        final TurretType type;
        final float pitch;
        final Stages stages = new Stages();
        boolean firing, hitting;
        long lastState;
        float beam;
        Vec3 block = Vec3.ZERO, world = Vec3.ZERO, impact = Vec3.ZERO;
        double distSqr;
        TurretLoopSound loop, burn;

        Voice(BlockPos pos, TurretType type) {
            this.pos = pos;
            this.type = type;
            // Each turret a hair apart, so two beams side by side don't lock into one tone.
            this.pitch = 1f + (Math.floorMod(pos.hashCode(), 7) - 3) * 0.008f;
        }
    }

    private static final class Shot {
        final Vec3 at;
        final double distSqr;
        int waited;

        Shot(Vec3 at, double distSqr) {
            this.at = at;
            this.distSqr = distSqr;
        }
    }

    private static final Map<BlockPos, Voice> VOICES = new HashMap<>();
    private static final List<Shot> SHOTS = new ArrayList<>(), IMPACTS = new ArrayList<>();
    private static final ShotMeter METER = new ShotMeter(METER_TICKS);
    private static final Random RNG = new Random();
    private static int sinceFlyby = FLYBY_GAP;

    // For the test bench: how many sounds were actually started.
    public static int loopsStarted, oneShotsStarted, shotsStarted, shotsDropped;

    private TurretAudio() {}

    // ── From the game ───────────────────────────────────────────────────────

    /** A state packet for a turret. Coil Turrets keep the Coil Weapon's sounds. */
    public static void state(TurretBlockEntity be, boolean firing) {
        if (be.type() == TurretType.COIL) return;
        Voice v = VOICES.get(be.getBlockPos());
        if (v != null && v.type != be.type()) {       // a different turret now stands here
            silence(v);
            VOICES.remove(v.pos);
            v = null;
        }
        if (v == null) {
            if (!firing) return;
            v = new Voice(be.getBlockPos().immutable(), be.type());
            VOICES.put(v.pos, v);
        }
        v.firing = firing;
        v.lastState = System.currentTimeMillis();
    }

    private static void silence(Voice v) {
        if (v.loop != null) v.loop.release(v.pitch);
        if (v.burn != null) v.burn.release(v.pitch);
    }

    /** Each client tick of each bolt. */
    public static void boltTick(PlasmaBoltEntity bolt) {
        Vec3 ear = ear();
        if (ear == null) return;
        Vec3 at = bolt.position();
        if (bolt.tickCount == 1) {
            queue(SHOTS, at, ear, SHOT_HEARD);
        } else if (bolt.tickCount >= FLYBY_MIN_AGE && sinceFlyby >= FLYBY_GAP) {
            // Does it pass closest to the listener during this tick's step, and close enough?
            Vec3 step = bolt.getDeltaMovement();
            double along = ear.subtract(at).dot(step) / step.lengthSqr();
            if (along >= 0 && along < 1 && at.add(step.scale(along)).distanceTo(ear) <= FLYBY_RANGE) {
                sinceFlyby = 0;
                play(ModSounds.PLASMA_FLYBY.get(), at.add(step.scale(along)), PLASMA_FLYBY, 0.92f + RNG.nextFloat() * 0.16f);
            }
        }
    }

    /** The server said this bolt hit something, somewhere along its next step. */
    public static void boltImpact(PlasmaBoltEntity bolt) {
        Vec3 ear = ear();
        if (ear != null) queue(IMPACTS, bolt.position().add(bolt.getDeltaMovement().scale(0.5)), ear, IMPACT_HEARD);
    }

    private static void queue(List<Shot> list, Vec3 at, Vec3 ear, double heard) {
        double d = at.distanceToSqr(ear);
        if (d <= heard * heard) list.add(new Shot(at, d));
    }

    private static Vec3 ear() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? null : mc.gameRenderer.getMainCamera().getPosition();
    }

    // ── Each tick ───────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) return;
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        sinceFlyby++;
        METER.advance();
        if (!VOICES.isEmpty()) tickVoices(mc, level, ear);
        flushShots();
        flushImpacts();
    }

    private static void tickVoices(Minecraft mc, ClientLevel level, Vec3 ear) {
        long now = System.currentTimeMillis();
        List<Voice> lasers = new ArrayList<>(), plasmas = new ArrayList<>();
        for (Voice v : VOICES.values()) {
            boolean firing = false, newContact = false;
            if (level.getBlockEntity(v.pos) instanceof TurretBlockEntity be) {
                firing = v.firing && now - v.lastState < TTL_MS;
                v.block = TurretEffects.muzzleInBlockFrame(be, 1f);
                v.world = TurretEffects.muzzle(level, be, 1f);
                if (v.type == TurretType.LASER) {
                    v.hitting = firing && be.clientBeam < v.type.range - 0.5f;
                    v.impact = v.world.add(TurretEffects.aim(level, be).scale(be.clientBeam));
                    newContact = Math.abs(be.clientBeam - v.beam) > NEW_CONTACT;
                    v.beam = be.clientBeam;
                }
            }
            v.distSqr = v.world.distanceToSqr(ear);
            int events = v.stages.tick(firing, v.hitting && !newContact);
            if (v.type == TurretType.LASER) laserEvents(v, events);
            else plasmaEvents(v, events);
            if (v.stages.on()) (v.type == TurretType.LASER ? lasers : plasmas).add(v);
        }
        assignLoops(mc, TurretType.LASER, lasers, MAX_LASER_LOOPS, LASER_HEARD);
        assignLoops(mc, TurretType.PLASMA, plasmas, MAX_PLASMA_LOOPS, PLASMA_LOOP_HEARD);
        VOICES.values().removeIf(v -> v.stages.finished() && !v.firing && v.loop == null && v.burn == null);
    }

    private static void laserEvents(Voice v, int events) {
        if (v.distSqr > LASER_HEARD * LASER_HEARD) return;
        if ((events & Stages.START) != 0) oneShot(ModSounds.LASER_START.get(), v.block, LASER_START, v.pitch);
        if ((events & Stages.STOP) != 0) oneShot(ModSounds.LASER_STOP.get(), v.block, LASER_STOP, v.pitch);
        if ((events & Stages.IMPACT) != 0) oneShot(ModSounds.LASER_IMPACT.get(), v.impact, LASER_IMPACT, 0.92f + RNG.nextFloat() * 0.16f);
    }

    private static void plasmaEvents(Voice v, int events) {
        if ((events & Stages.START) != 0 && v.distSqr <= PLASMA_LOOP_HEARD * PLASMA_LOOP_HEARD) {
            oneShot(ModSounds.PLASMA_CHARGE.get(), v.block, PLASMA_CHARGE, v.pitch);
        }
    }

    /** The nearest few running turrets hold a loop; the rest, and any turret that has stopped, let theirs go. */
    private static void assignLoops(Minecraft mc, TurretType type, List<Voice> running, int max, double heard) {
        List<Voice> kept = new ArrayList<>();
        double[] dist = running.stream().mapToDouble(v -> v.distSqr).toArray();
        for (int i : TurretAudioMix.nearest(dist, max)) {
            if (dist[i] <= heard * heard) kept.add(running.get(i));
        }
        for (Voice v : VOICES.values()) {
            if (v.type != type) continue;
            if (v.loop != null && !kept.contains(v)) {
                v.loop.release(v.stages.on() ? v.pitch : v.pitch * 0.72f);
                v.loop = null;
            }
            if (v.burn != null && !kept.contains(v)) {
                v.burn.release(v.pitch);
                v.burn = null;
            }
        }
        float gain = TurretAudioMix.duck(kept.size());
        for (Voice v : kept) {
            boolean laser = v.type == TurretType.LASER;
            if (v.loop == null) {
                v.loop = start(mc, laser ? ModSounds.LASER_LOOP.get() : ModSounds.PLASMA_LOOP.get(), v.block, v.pitch, laser ? 0.035f : 0.025f, laser ? 0.1f : 0.025f);
            }
            v.loop.move(v.block.x, v.block.y, v.block.z);
            boolean up = !laser || v.stages.onFor() >= LASER_LOOP_DELAY;
            v.loop.target(up ? (laser ? LASER_LOOP : PLASMA_LOOP) * gain : 0, v.pitch);
            if (laser) {
                // Started at the first contact, then kept: it only fades while the beam hits nothing.
                if (v.burn == null && v.hitting) v.burn = start(mc, ModSounds.LASER_BURN.get(), v.impact, v.pitch, 0.05f, 0.04f);
                if (v.burn != null) {
                    v.burn.move(v.impact.x, v.impact.y, v.impact.z);
                    v.burn.target(v.hitting ? BURN_LOOP * gain : 0, v.pitch);
                }
            }
        }
    }

    /** The nearest shots of this tick, at a gain that follows how many have just played. */
    private static void flushShots() {
        if (SHOTS.isEmpty()) return;
        SHOTS.sort((a, b) -> Double.compare(a.distSqr, b.distSqr));
        int played = Math.min(SHOTS.size(), SHOTS_PER_TICK);
        for (int i = 0; i < played; i++) {
            float gain = TurretAudioMix.duck(METER.recent() / OWN_OVERLAP);
            play(ModSounds.PLASMA_FIRE.get(), SHOTS.get(i).at, PLASMA_SHOT * gain * (0.9f + RNG.nextFloat() * 0.1f), 0.94f + RNG.nextFloat() * 0.12f);
            METER.add();
            shotsStarted++;
        }
        SHOTS.subList(0, played).clear();
        SHOTS.removeIf(s -> {
            boolean dropped = ++s.waited > MAX_WAIT;
            if (dropped) shotsDropped++;
            return dropped;
        });
    }

    private static void flushImpacts() {
        if (IMPACTS.isEmpty()) return;
        IMPACTS.sort((a, b) -> Double.compare(a.distSqr, b.distSqr));
        for (int i = 0; i < Math.min(IMPACTS.size(), IMPACTS_PER_TICK); i++) {
            play(ModSounds.PLASMA_IMPACT.get(), IMPACTS.get(i).at, PLASMA_IMPACT * TurretAudioMix.duck(METER.recent() / OWN_OVERLAP), 0.9f + RNG.nextFloat() * 0.2f);
        }
        IMPACTS.clear();
    }

    private static TurretLoopSound start(Minecraft mc, SoundEvent sound, Vec3 at, float pitch, float rise, float fall) {
        TurretLoopSound s = new TurretLoopSound(sound, at.x, at.y, at.z, pitch, rise, fall);
        mc.getSoundManager().play(s);
        loopsStarted++;
        return s;
    }

    private static void oneShot(SoundEvent sound, Vec3 at, float volume, float pitch) {
        oneShotsStarted++;
        play(sound, at, volume, pitch);
    }

    /** At ship coordinates Sable carries the sound along with the ship. */
    private static void play(SoundEvent sound, Vec3 at, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.BLOCKS, volume, pitch,
                SoundInstance.createUnseededRandom(), at.x, at.y, at.z));
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            VOICES.clear();
            SHOTS.clear();
            IMPACTS.clear();
        }
    }
}
