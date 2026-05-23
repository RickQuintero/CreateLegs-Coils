package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.network.ElectricArcStatePacket;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

/**
 * Superconductor block entity.
 *
 * ALL levitation physics are handled by Sable's FloatingBlockController via:
 *   data/aeronautics_ik/floating_materials/superconductor.json
 *   data/aeronautics_ik/physics_block_properties/superconductor.json
 *
 * Configuration matches Levitite defaults except lift_strength = 100
 * (10x Levitite per block).  prevent_self_lift is kept TRUE to use Sable's
 * proper scale-factor mechanism that guarantees the net lift exactly cancels
 * gravity without overshoot, even when the block is off-centre from the
 * ship's centre of mass.
 *
 * sable$physicsTick is NOT overridden here.  Any custom force application
 * in physicsTick compounds with the floating material forces and causes
 * instability because physicsTick fires at 60+ Hz (every Rapier step)
 * while the floating material system carefully integrates its own damping.
 */
public class SuperconductorBlockEntity extends BlockEntity implements BlockEntitySubLevelActor {

    private int tickCount = 0;

    public SuperconductorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SUPERCONDUCTOR.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  SuperconductorBlockEntity be) {}

    @Override
    public void sable$tick(ServerSubLevel subLevel) {
        if (++tickCount % 3 != 0) return;
        if (!(subLevel.getLevel() instanceof ServerLevel serverLevel)) return;

        Vector3d physPos = new Vector3d(
                worldPosition.getX() + 0.5,
                worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5);
        subLevel.logicalPose().transformPosition(physPos);

        if (Math.abs(physPos.x) > 5_000_000 || Math.abs(physPos.z) > 5_000_000) return;

        ChunkPos chunkPos = new ChunkPos(BlockPos.containing(physPos.x, physPos.y, physPos.z));
        PacketDistributor.sendToPlayersTrackingChunk(serverLevel, chunkPos,
                new ElectricArcStatePacket(
                        worldPosition, physPos.x, physPos.y, physPos.z,
                        0f, 1f, 0f, 15, false, 0f));
    }

    @Override
    public void sable$physicsTick(ServerSubLevel subLevel,
                                   RigidBodyHandle handle, double timeStep) {
        // Intentionally empty.
        // The floating material system (FloatingBlockController) handles all
        // physics for this block via the JSON config above.  Do NOT add
        // any force application here — it compounds with the material forces
        // and creates force-feedback loops at 60+ Hz.
    }
}
