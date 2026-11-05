package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.client.sound.SuperconductorSoundInstance;
import com.example.aeronautics_ik.registry.ModSounds;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The electromagnetic ambience of Superconductors on ships (arcs and hum), at a fixed cost however many there are.
 *
 * <p>Each Superconductor used to send a packet every 3 ticks, run two raycasts on arrival, keep its own looping
 * sound and draw its own arcs every frame. Ships can carry thousands, so all of that is now shared:
 * <ul>
 *   <li><b>No network traffic.</b> The client knows where its Superconductors are (their block entities register here
 *       on load) and where each ship is (Sable's poses).</li>
 *   <li><b>Arcs:</b> at most {@link #MAX_ARCS} at once in total, crackling off the exposed faces of Superconductors
 *       within {@link #ARC_RANGE} blocks of the camera. A few random picks per tick find them; blocks buried inside
 *       a mass never arc.</li>
 *   <li><b>Hum:</b> one per ship, coming from the nearest point of its Superconductors, louder the more it carries,
 *       pitched by the ship's speed.</li>
 * </ul>
 * Superconductors placed in the world (not on a ship) are quiet, as before: they only hum and arc while flying.
 */
@EventBusSubscriber(modid = AeronauticsIK.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class SuperconductorField {

    /** Arcs alive at once, across every ship. */
    public static final int MAX_ARCS = 12;
    /** Arcs only start near the camera (blocks). */
    public static final double ARC_RANGE = 32;
    /** Random picks per tick when looking for a new arc. */
    private static final int PICKS_PER_TICK = 6;
    /** Pending Superconductors matched to their ship per tick. */
    private static final int RESOLVE_PER_TICK = 4096;
    private static final int HUM_INTERVAL = 3;

    private SuperconductorField() {}

    /** Loaded but not yet matched to a ship (its sub-level may still be arriving). */
    private static final Set<BlockPos> PENDING = new LinkedHashSet<>();
    private static final Map<BlockPos, Group> OWNER = new HashMap<>();
    private static final Map<ClientSubLevel, Group> GROUPS = new IdentityHashMap<>();
    private static final List<Arc> ARCS = new ArrayList<>();
    private static final Random RNG = new Random();
    private static ClientLevel lastLevel;
    private static int ticks;

    // ── Registration (from SuperconductorBlockEntity on the client) ─────────────

    public static void add(BlockPos pos) {
        BlockPos p = pos.immutable();
        if (!OWNER.containsKey(p)) PENDING.add(p);
    }

    public static void remove(BlockPos pos) {
        PENDING.remove(pos);
        Group g = OWNER.remove(pos);
        if (g != null) g.remove(pos);
    }

    /** Superconductors known on ships right now (for tests and the debug screen). */
    public static int tracked() {
        return OWNER.size();
    }

    /** Arcs alive right now. */
    public static int arcs() {
        return ARCS.size();
    }

    /** Ships carrying Superconductors right now. */
    public static int ships() {
        return GROUPS.size();
    }

    /** Where each ship's Superconductors are centred now (world), for the benchmark's drift check. */
    public static List<Vec3> shipCentres() {
        List<Vec3> out = new ArrayList<>();
        for (Group g : GROUPS.values()) {
            g.fixBounds();
            Vector3d c = g.ship.renderPose(1f).transformPosition(new Vector3d(
                    (g.minX + g.maxX + 1) * 0.5, (g.minY + g.maxY + 1) * 0.5, (g.minZ + g.maxZ + 1) * 0.5));
            out.add(new Vec3(c.x, c.y, c.z));
        }
        return out;
    }

    // ── Per ship ────────────────────────────────────────────────────────────────

    private static final class Group {
        final ClientSubLevel ship;
        final List<BlockPos> blocks = new ArrayList<>();
        final Map<BlockPos, Integer> index = new HashMap<>();
        int minX, minY, minZ, maxX, maxY, maxZ;
        boolean boundsDirty;
        SuperconductorSoundInstance hum;
        Vec3 lastCentre;

        Group(ClientSubLevel ship) {
            this.ship = ship;
        }

        void add(BlockPos p) {
            index.put(p, blocks.size());
            blocks.add(p);
            if (blocks.size() == 1) {
                minX = maxX = p.getX();
                minY = maxY = p.getY();
                minZ = maxZ = p.getZ();
            } else if (!boundsDirty) {
                minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
                minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
                minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
            }
        }

        void remove(BlockPos p) {
            Integer i = index.remove(p);
            if (i == null) return;
            BlockPos last = blocks.remove(blocks.size() - 1);
            if (i < blocks.size()) {
                blocks.set(i, last);
                index.put(last, i);
            }
            boundsDirty = true;   // shrinking bounds needs a rescan; done lazily, once, when next needed
        }

        void fixBounds() {
            if (!boundsDirty || blocks.isEmpty()) return;
            boundsDirty = false;
            BlockPos f = blocks.get(0);
            minX = maxX = f.getX(); minY = maxY = f.getY(); minZ = maxZ = f.getZ();
            for (BlockPos p : blocks) {
                minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
                minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
                minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
            }
        }

        void stopHum() {
            if (hum != null) Minecraft.getInstance().getSoundManager().stop(hum);
            hum = null;
        }
    }

    private static final class Arc {
        final BlockPos key;
        final Group group;
        final Direction face;
        int life;

        Arc(BlockPos key, Group group, Direction face, int life) {
            this.key = key;
            this.group = group;
            this.face = face;
            this.life = life;
        }
    }

    // ── Tick ────────────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != lastLevel) {
            // Keep PENDING: the new level's Superconductors may have registered before this tick.
            clear(false);
            lastLevel = level;
        }
        if (level == null || mc.player == null || mc.isPaused()) return;
        resolvePending(level);
        if (GROUPS.isEmpty()) return;
        ticks++;

        Iterator<Group> it = GROUPS.values().iterator();
        while (it.hasNext()) {
            Group g = it.next();
            if (g.blocks.isEmpty() || g.ship.isRemoved()) {
                g.stopHum();
                for (BlockPos p : g.blocks) OWNER.remove(p);
                it.remove();
            }
        }
        if (ticks % HUM_INTERVAL == 0) {
            for (Group g : GROUPS.values()) hum(mc, g);
        }
        tickArcs(mc, level);
    }

    private static void resolvePending(ClientLevel level) {
        if (PENDING.isEmpty()) return;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        int budget = RESOLVE_PER_TICK;
        Iterator<BlockPos> it = PENDING.iterator();
        while (it.hasNext() && budget-- > 0) {
            BlockPos p = it.next();
            if (container == null || !container.inBounds(p)) {
                it.remove();   // in the world, not on a ship: no ambience
                continue;
            }
            LevelPlot plot = container.getPlot(new ChunkPos(p));
            SubLevel sub = plot == null ? null : plot.getSubLevel();
            if (!(sub instanceof ClientSubLevel ship)) continue;   // the ship isn't here yet: try again next tick
            it.remove();
            Group g = GROUPS.computeIfAbsent(ship, Group::new);
            g.add(p);
            OWNER.put(p, g);
        }
    }

    // ── Hum: one per ship ───────────────────────────────────────────────────────

    private static void hum(Minecraft mc, Group g) {
        Pose3dc pose = g.ship.renderPose(1f);
        g.fixBounds();
        // The point of the ship's Superconductors nearest the listener: the hum comes from the mass, however big.
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        Vector3d local = pose.transformPositionInverse(new Vector3d(ear.x, ear.y, ear.z));
        local.set(clamp(local.x, g.minX, g.maxX + 1), clamp(local.y, g.minY, g.maxY + 1), clamp(local.z, g.minZ, g.maxZ + 1));
        pose.transformPosition(local);
        Vec3 at = new Vec3(local.x, local.y, local.z);

        Vector3d c = pose.transformPosition(new Vector3d((g.minX + g.maxX + 1) * 0.5, (g.minY + g.maxY + 1) * 0.5, (g.minZ + g.maxZ + 1) * 0.5));
        Vec3 centre = new Vec3(c.x, c.y, c.z);
        double moved = g.lastCentre == null ? 0 : centre.distanceTo(g.lastCentre);   // the ship's own motion
        g.lastCentre = centre;

        if (g.hum == null || g.hum.isStopped() || g.hum.isOrphaned()) {
            g.hum = new SuperconductorSoundInstance(g.blocks.get(0), at);
            mc.getSoundManager().play(g.hum);
        }
        // Louder with more Superconductors: 1 block 0.6, 10 about 1, 100 about 1.3, 1000+ about 1.6 (capped at 2).
        g.hum.setLoudness((float) Math.min(2.0, 0.6 + 0.35 * Math.log10(g.blocks.size())));
        g.hum.update(at, (float) moved);

        // An occasional soft buzz, a little more often on bigger ships.
        if (RNG.nextFloat() < Math.min(0.25f, 0.04f * (float) Math.sqrt(g.blocks.size()))) {
            mc.getSoundManager().play(new SimpleSoundInstance(ModSounds.SUPER_BUZZ.get(), SoundSource.BLOCKS,
                    0.02f + RNG.nextFloat() * 0.03f, 0.90f + RNG.nextFloat() * 0.20f,
                    SoundInstance.createUnseededRandom(), at.x, at.y, at.z));
        }
    }

    // ── Arcs: a fixed budget across all ships ───────────────────────────────────

    private static void tickArcs(Minecraft mc, ClientLevel level) {
        Iterator<Arc> it = ARCS.iterator();
        while (it.hasNext()) {
            Arc a = it.next();
            if (--a.life <= 0 || OWNER.get(a.key) != a.group) {
                ElectricArcRenderer.removeAmbient(a.key);
                it.remove();
            }
        }
        if (ARCS.size() >= MAX_ARCS || OWNER.isEmpty()) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (int pick = 0; pick < PICKS_PER_TICK && ARCS.size() < MAX_ARCS; pick++) {
            Group g = randomGroup();
            if (g == null || g.blocks.isEmpty()) continue;
            BlockPos p = g.blocks.get(RNG.nextInt(g.blocks.size()));
            if (arcing(p)) continue;
            Vector3d w = g.ship.renderPose(1f).transformPosition(new Vector3d(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5));
            if (cam.distanceToSqr(w.x, w.y, w.z) > ARC_RANGE * ARC_RANGE) continue;
            Direction face = exposedFace(level, p);
            if (face == null) continue;   // buried inside the mass: an arc there would never be seen
            ARCS.add(new Arc(p, g, face, 6 + RNG.nextInt(15)));
        }
    }

    /** Picks a ship, weighted by how many Superconductors it carries. */
    private static Group randomGroup() {
        int total = OWNER.size();
        if (total == 0) return null;
        int r = RNG.nextInt(total);
        for (Group g : GROUPS.values()) {
            r -= g.blocks.size();
            if (r < 0) return g;
        }
        return null;
    }

    private static boolean arcing(BlockPos p) {
        for (Arc a : ARCS) if (a.key.equals(p)) return true;
        return false;
    }

    /** A face of the block that isn't against a solid block, starting from a random one; null if buried. */
    private static Direction exposedFace(ClientLevel level, BlockPos p) {
        Direction[] all = Direction.values();
        int start = RNG.nextInt(all.length);
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        for (int i = 0; i < all.length; i++) {
            Direction d = all[(start + i) % all.length];
            n.setWithOffset(p, d);
            if (!level.getBlockState(n).isSolidRender(level, n)) return d;
        }
        return null;
    }

    /**
     * Called by the arc renderer each frame, before it draws: puts the live arcs where their blocks are now, through
     * each ship's interpolated pose (so arcs stay on a moving ship). At most {@link #MAX_ARCS} pose transforms.
     */
    static void publish(float partialTick) {
        for (Arc a : ARCS) {
            Pose3dc pose = a.group.ship.renderPose(partialTick);
            Vector3d n = new Vector3d(a.face.getStepX(), a.face.getStepY(), a.face.getStepZ());
            Vector3d at = new Vector3d(a.key.getX() + 0.5, a.key.getY() + 0.5, a.key.getZ() + 0.5).fma(0.5, n);
            pose.transformPosition(at);
            pose.orientation().transform(n);
            ElectricArcRenderer.putAmbient(a.key, new Vec3(at.x, at.y, at.z), new Vec3(n.x, n.y, n.z));
        }
    }

    // ── Cleanup ─────────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) clear(true);
    }

    private static void clear(boolean pendingToo) {
        for (Group g : GROUPS.values()) g.stopHum();
        for (Arc a : ARCS) ElectricArcRenderer.removeAmbient(a.key);
        GROUPS.clear();
        OWNER.clear();
        ARCS.clear();
        if (pendingToo) PENDING.clear();
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
