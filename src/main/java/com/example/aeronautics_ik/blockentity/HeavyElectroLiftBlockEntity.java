package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.block.HeavyElectroLiftBlock;
import com.example.aeronautics_ik.network.ElectricArcStatePacket;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import com.example.aeronautics_ik.registry.ModParticles;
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

import java.util.Random;

/**
 * Heavy Electro Lift block entity.
 *
 * Applies thrust in the block's FACING direction — 8× the standard
 * ElectroLiftCoil base force (300 N × 8 = 2400 N at signal 15).
 */
public class HeavyElectroLiftBlockEntity extends BlockEntity implements BlockEntitySubLevelActor {

    private static final float BASE_PUSH = 2400.0f;
    private static final Random RNG = new Random();

    private volatile int redstonePower = 0;
    private volatile float shipSpeed = 0f;
    private int tickCount = 0;

    public HeavyElectroLiftBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HEAVY_ELECTRO_LIFT.get(), pos, state);
    }

    @Override
    public void sable$tick(ServerSubLevel subLevel) {
        if (level != null) {
            redstonePower = level.getBestNeighborSignal(worldPosition);
        }

        if (++tickCount % 3 != 0) return;
        if (!(subLevel.getLevel() instanceof ServerLevel serverLevel)) return;

        Vector3d physPos = new Vector3d(
                worldPosition.getX() + 0.5,
                worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5);
        subLevel.logicalPose().transformPosition(physPos);

        if (Math.abs(physPos.x) > 5_000_000 || Math.abs(physPos.z) > 5_000_000) return;

        Direction facing = getBlockState().getValue(HeavyElectroLiftBlock.FACING);
        Vector3d worldFacing = new Vector3d(
                facing.getStepX(), facing.getStepY(), facing.getStepZ());
        subLevel.logicalPose().orientation().transform(worldFacing);

        ChunkPos chunkPos = new ChunkPos(BlockPos.containing(physPos.x, physPos.y, physPos.z));
        PacketDistributor.sendToPlayersTrackingChunk(serverLevel, chunkPos,
                new ElectricArcStatePacket(
                        worldPosition,
                        physPos.x, physPos.y, physPos.z,
                        (float) worldFacing.x, (float) worldFacing.y, (float) worldFacing.z,
                        redstonePower,
                        true, shipSpeed));

        if (redstonePower > 0) {
            float t = redstonePower / 15.0f;
            int count = (int)(t * 4) + 1;
            for (int i = 0; i < count; i++) {
                double angle = RNG.nextDouble() * 2 * Math.PI;
                double r = 1.3 + RNG.nextDouble() * 0.3;
                double px = physPos.x + Math.cos(angle) * r;
                double py = physPos.y + 0.5 + RNG.nextDouble() * 1.5;
                double pz = physPos.z + Math.sin(angle) * r;
                try {
                    serverLevel.sendParticles(ModParticles.ELECTRIC_ARC.get(),
                            px, py, pz, 1, 0.05, 0.1, 0.05, 0.15);
                } catch (Exception ignored) {}
            }
        }
    }

    @Override
    public void sable$physicsTick(ServerSubLevel subLevel,
                                   RigidBodyHandle handle, double timeStep) {
        if (handle.isValid()) {
            org.joml.Vector3dc v = handle.getLinearVelocity();
            shipSpeed = (float) Math.sqrt(v.x()*v.x() + v.y()*v.y() + v.z()*v.z());
        }
        if (!handle.isValid() || redstonePower <= 0) return;

        Direction facing = getBlockState().getValue(HeavyElectroLiftBlock.FACING);
        double scale = redstonePower / 15.0;
        double force = BASE_PUSH * scale * timeStep;

        Vector3d thrustPos = new Vector3d(
                worldPosition.getX() + 0.5,
                worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5);
        Vector3d thrustVec = new Vector3d(
                facing.getStepX() * force,
                facing.getStepY() * force,
                facing.getStepZ() * force);

        try {
            handle.applyImpulseAtPoint(thrustPos, thrustVec);
        } catch (Exception e) {
            AeronauticsIK.LOGGER.warn("HeavyElectroLift impulse failed: {}", e.getMessage());
        }
    }

    public int getRedstoneLevel() { return redstonePower; }
}
