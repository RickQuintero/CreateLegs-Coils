package com.example.aeronautics_ik.turret;

import com.example.aeronautics_ik.AeronauticsIK;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Living things around a point, shared between turrets. The world is cut into cells and the first turret to ask about
 * a cell pays for one entity search; every other turret in that cell reuses the result until it goes stale. A ship
 * with dozens of turrets costs about one search per cell per {@link #MAX_AGE} ticks, not one per turret.
 *
 * Entries can be a few ticks old, so callers must still check that an entity is alive and in range.
 */
@EventBusSubscriber(modid = AeronauticsIK.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class TargetScanCache {

    /** Entries older than this (ticks) are searched again. */
    public static final int MAX_AGE = 10;
    private static final int CELL_BITS = 5;                 // 32-block cells
    private static final int CELL = 1 << CELL_BITS;
    /** Must cover the longest turret range from anywhere in a cell. */
    private static final double REACH = TurretType.longestRange() + 2;

    private record Entry(long tick, List<LivingEntity> entities) {}

    private static final Map<ServerLevel, Map<Long, Entry>> LEVELS = new HashMap<>();
    private static long lastSweep;

    private TargetScanCache() {}

    public static List<LivingEntity> around(ServerLevel level, Vec3 point) {
        long now = level.getGameTime();
        Map<Long, Entry> cells = LEVELS.computeIfAbsent(level, l -> new HashMap<>());
        if (now - lastSweep >= MAX_AGE * 4L || now < lastSweep) {   // drop what no turret asks about any more
            lastSweep = now;
            cells.values().removeIf(e -> now - e.tick() >= MAX_AGE);
        }
        int cx = (int) Math.floor(point.x) >> CELL_BITS, cy = (int) Math.floor(point.y) >> CELL_BITS,
                cz = (int) Math.floor(point.z) >> CELL_BITS;
        long key = ((long) cx & 0x3FFFFFF) << 38 | ((long) cz & 0x3FFFFFF) << 12 | (cy & 0xFFF);
        Entry hit = cells.get(key);
        if (hit != null && now - hit.tick() < MAX_AGE) return hit.entities();

        double x = (double) cx * CELL, y = (double) cy * CELL, z = (double) cz * CELL;
        AABB box = new AABB(x, y, z, x + CELL, y + CELL, z + CELL).inflate(REACH);
        List<LivingEntity> found = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive));
        cells.put(key, new Entry(now, found));
        return found;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
    }
}
