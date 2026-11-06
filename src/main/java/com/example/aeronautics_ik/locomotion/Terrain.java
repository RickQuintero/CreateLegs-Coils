package com.example.aeronautics_ik.locomotion;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Where the ground is. The Sable integration casts against the world; tests use a height function. */
@FunctionalInterface
public interface Terrain {

    /** A point on a surface and the way that surface faces. */
    record Hit(Vector3d point, Vector3d normal) {}

    /**
     * First solid surface on the segment {@code from → to}, or null if there is none.
     * Must return null (not a hit at {@code from}) when the segment starts inside a block.
     */
    @Nullable
    Vector3d raycast(Vector3dc from, Vector3dc to);

    /** As {@link #raycast}, with the way the surface faces (here: back along the ray, for terrain that can't tell). */
    @Nullable
    default Hit surface(Vector3dc from, Vector3dc to) {
        Vector3d point = raycast(from, to);
        return point == null ? null : new Hit(point, new Vector3d(from).sub(to).normalize());
    }
}
