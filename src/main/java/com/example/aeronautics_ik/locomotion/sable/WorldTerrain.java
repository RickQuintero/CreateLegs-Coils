package com.example.aeronautics_ik.locomotion.sable;

import com.example.aeronautics_ik.locomotion.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Footholds in the world's own blocks. Walks the ray block by block reading collision shapes directly, so it never
 * hits ships (a walker can't stand on itself) and never loads chunks: unloaded blocks count as empty.
 */
public final class WorldTerrain implements Terrain {

    private final ServerLevel level;

    public WorldTerrain(ServerLevel level) {
        this.level = level;
    }

    @Override
    @Nullable
    public Vector3d raycast(Vector3dc from, Vector3dc to) {
        Hit hit = surface(from, to);
        return hit == null ? null : hit.point();
    }

    @Override
    @Nullable
    public Hit surface(Vector3dc from, Vector3dc to) {
        Vec3 a = new Vec3(from.x(), from.y(), from.z());
        Vec3 b = new Vec3(to.x(), to.y(), to.z());
        if (inside(a)) return null;   // starts inside the ground: no footing from here
        BlockHitResult hit = BlockGetter.traverseBlocks(a, b, this, (self, pos) -> self.clip(pos, a, b), self -> null);
        if (hit == null) return null;
        var face = hit.getDirection();
        return new Hit(new Vector3d(hit.getLocation().x, hit.getLocation().y, hit.getLocation().z),
                new Vector3d(face.getStepX(), face.getStepY(), face.getStepZ()));
    }

    @Nullable
    private BlockHitResult clip(BlockPos pos, Vec3 a, Vec3 b) {
        if (!level.isLoaded(pos)) return null;
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return shape.isEmpty() ? null : shape.clip(a, b, pos);
    }

    private boolean inside(Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        if (!level.isLoaded(pos)) return false;
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        if (shape.isEmpty()) return false;
        for (AABB box : shape.toAabbs()) {
            if (box.move(pos).contains(point)) return true;
        }
        return false;
    }
}
