package com.example.aeronautics_ik.turret;

import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * The rotation from a turret's own frame (+Y out of the mount) to its block's frame. It is the same rotation the
 * blockstate gives the base model, so the base, the head and the server's aim always agree.
 *
 * "Block frame" is the world for a turret on the ground and the ship's plot for one on a ship; {@link TurretMount}
 * adds the ship's orientation on top.
 */
public final class TurretFrame {

    private static final TurretFrame UP = of(0, 0), DOWN = of(180, 0), NORTH = of(90, 0),
            SOUTH = of(90, 180), WEST = of(90, 270), EAST = of(90, 90);

    private final Quaterniond mount;

    private TurretFrame(Quaterniond mount) {
        this.mount = mount;
    }

    /** Blockstate rotation: x and y in degrees, as in the blockstate file. */
    private static TurretFrame of(int x, int y) {
        return new TurretFrame(new Quaterniond().rotationY(Math.toRadians(-y)).rotateX(Math.toRadians(-x)));
    }

    /** The frame of a turret whose local up is this axis-aligned unit vector. */
    public static TurretFrame forUp(int x, int y, int z) {
        if (y > 0) return UP;
        if (y < 0) return DOWN;
        if (z < 0) return NORTH;
        if (z > 0) return SOUTH;
        return x < 0 ? WEST : EAST;
    }

    public Vector3d toBlock(Vector3d local) {
        return mount.transform(local);
    }

    public Vector3d toLocal(Vector3d block) {
        return mount.transformInverse(block);
    }

    public Quaternionf rotation() {
        return new Quaternionf(mount);
    }
}
