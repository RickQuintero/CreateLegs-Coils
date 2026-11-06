package com.example.aeronautics_ik.turret;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/**
 * Where a turret is right now: the world position of its pivot and how to carry directions between the world and the
 * turret's own frame. On the ground that's just the block's rotation; on a ship the ship's orientation is added, so a
 * turret tracks correctly however the ship rolls.
 *
 * @param pivot the point the head turns about, in the world
 * @param ship  the ship's orientation, or null on the ground
 */
public record TurretMount(Vec3 pivot, @Nullable Quaterniondc ship, TurretFrame frame) {

    /** The head pivots this far (in blocks) above the centre of the block, along the turret's local up. */
    public static final double PIVOT_LIFT = 2.0 / 16;

    public static TurretMount of(Level level, BlockPos pos, TurretFrame frame) {
        Vector3d lift = frame.toBlock(new Vector3d(0, PIVOT_LIFT, 0));
        Vector3d pivot = new Vector3d(pos.getX() + 0.5 + lift.x, pos.getY() + 0.5 + lift.y, pos.getZ() + 0.5 + lift.z);
        SubLevel ship = Sable.HELPER.getContaining(level, pos);
        if (ship == null) return new TurretMount(new Vec3(pivot.x, pivot.y, pivot.z), null, frame);
        Pose3dc pose = ship.logicalPose();
        pose.transformPosition(pivot);
        return new TurretMount(new Vec3(pivot.x, pivot.y, pivot.z), pose.orientation(), frame);
    }

    /** A world direction in the turret's own frame. */
    public Vector3d toLocal(Vec3 world) {
        Vector3d v = new Vector3d(world.x, world.y, world.z);
        if (ship != null) ship.transformInverse(v);
        return frame.toLocal(v);
    }

    /** A direction in the turret's own frame, in the world. */
    public Vec3 toWorld(Vector3d local) {
        Vector3d v = frame.toBlock(new Vector3d(local));
        if (ship != null) ship.transform(v);
        return new Vec3(v.x, v.y, v.z);
    }
}
