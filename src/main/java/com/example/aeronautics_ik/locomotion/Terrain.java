package com.example.aeronautics_ik.locomotion;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Where the ground is. The Sable integration casts against the world; tests use a height function. */
@FunctionalInterface
public interface Terrain {

    /**
     * First solid surface on the segment {@code from → to}, or null if there is none.
     * Must return null (not a hit at {@code from}) when the segment starts inside a block.
     */
    @Nullable
    Vector3d raycast(Vector3dc from, Vector3dc to);
}
