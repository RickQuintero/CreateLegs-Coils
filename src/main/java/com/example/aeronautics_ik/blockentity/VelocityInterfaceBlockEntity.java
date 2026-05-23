package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.block.VelocityInterfaceBlock;
import com.example.aeronautics_ik.network.VelocityDataPacket;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

/**
 * Reads {@link ServerSubLevel#latestLinearVelocity} every 3 game ticks and
 * broadcasts the result (plus physics-world position and world-space facing)
 * to nearby clients via {@link VelocityDataPacket}.
 *
 * The renderer uses physics-world coordinates so it correctly follows the
 * sub-level's position and orientation — a plain BER cannot do this.
 */
public class VelocityInterfaceBlockEntity extends BlockEntity
        implements BlockEntitySubLevelActor {

    private static final double MS_TO_KMH = 3.6;

    private int tickCount = 0;

    public VelocityInterfaceBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.VELOCITY_INTERFACE.get(), pos, state);
    }

    @Override
    public void sable$tick(ServerSubLevel subLevel) {
        if (++tickCount % 3 != 0) return;
        if (!(subLevel.getLevel() instanceof ServerLevel serverLevel)) return;

        // Transform block centre from plot-space to physics-world coordinates.
        Vector3d physPos = new Vector3d(
                worldPosition.getX() + 0.5,
                worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5);
        subLevel.logicalPose().transformPosition(physPos);

        if (Math.abs(physPos.x) > 5_000_000 || Math.abs(physPos.z) > 5_000_000) return;

        // Velocity in km/h.
        Vector3d vel = subLevel.latestLinearVelocity;
        float vx = (float) (vel.x * MS_TO_KMH);
        float vy = (float) (vel.y * MS_TO_KMH);
        float vz = (float) (vel.z * MS_TO_KMH);

        // World-space facing: rotate blockstate facing by sub-level orientation.
        Direction facing = getBlockState().getValue(VelocityInterfaceBlock.FACING);
        Vector3d worldFacing = new Vector3d(
                facing.getStepX(), facing.getStepY(), facing.getStepZ());
        subLevel.logicalPose().orientation().transform(worldFacing);

        ChunkPos chunkPos = new ChunkPos(BlockPos.containing(physPos.x, physPos.y, physPos.z));
        PacketDistributor.sendToPlayersTrackingChunk(serverLevel, chunkPos,
                new VelocityDataPacket(
                        worldPosition,
                        (float) physPos.x, (float) physPos.y, (float) physPos.z,
                        vx, vy, vz,
                        (float) worldFacing.x, (float) worldFacing.y, (float) worldFacing.z));
    }

    @Override
    public void sable$physicsTick(ServerSubLevel subLevel,
                                   RigidBodyHandle handle, double timeStep) {
        // Display only — no physics interaction.
    }
}
