package com.example.aeronautics_ik.network;

import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * Client-side cache mapping original P_Axis BlockPos keys to their current
 * joint angles (radians).
 *
 * Populated by {@link AxisRotationSyncPacket}.  Read by any client renderer
 * that needs to know the current rotation of a specific joint without having
 * access to the sub-level physics state.
 */
public final class ClientRotationCache {

    private static final Map<BlockPos, Float> CACHE = new HashMap<>();

    private ClientRotationCache() {}

    public static void put(BlockPos pos, float angle) {
        CACHE.put(pos, angle);
    }

    public static float get(BlockPos pos) {
        return CACHE.getOrDefault(pos, 0.0f);
    }

    public static void clear() {
        CACHE.clear();
    }
}
