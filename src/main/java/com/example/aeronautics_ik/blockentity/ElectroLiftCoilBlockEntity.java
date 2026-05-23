package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.block.ElectroLiftCoilBlock;
import com.example.aeronautics_ik.network.ElectricArcStatePacket;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

/**
 * Electro Lift Coil — directional electromagnetic thruster.
 *
 * Force mode: always LOCAL (identical to aeronautics:andesite_propeller).
 *   • thrust direction = block facing in ship's LOCAL frame
 *   • applied at the block's plot position via applyImpulseAtPoint
 *   • creates torque when off-centre → attitude control
 *
 * Activation: redstone analog 0–15.
 *   F = basePush × (signal / 15) × timeStep  per Rapier step.
 *
 * This matches Sable's BlockEntitySubLevelPropellerActor pattern exactly:
 *   thrustDir = Vec3.atLowerCornerOf(getBlockDirection().getNormal()); // no transform
 *   applyImpulseAtPoint(blockPos, thrustDir * thrust * dt);
 */
public class ElectroLiftCoilBlockEntity extends BlockEntity implements BlockEntitySubLevelActor {

    // ── Config ────────────────────────────────────────────────────────────────
    /** Peak thrust at redstone signal 15. Hard cap: 500 N. */
    private float basePush = 300.0f;

    // ── Runtime ───────────────────────────────────────────────────────────────
    private volatile int redstonePower = 0;
    private volatile float shipSpeed = 0f;
    private int tickCount = 0;

    public ElectroLiftCoilBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ELECTRO_LIFT_COIL.get(), pos, state);
    }

    // ── Sable game-tick: read redstone + broadcast arc state ──────────────────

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

        Direction facing = getBlockState().getValue(ElectroLiftCoilBlock.FACING);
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
    }

    // ── Sable physics-tick: apply thrust ──────────────────────────────────────

    /**
     * Exact BlockEntitySubLevelPropellerActor pattern:
     *   RigidBodyHandle.applyLinearImpulse JavaDoc: "the local impulse to apply" (LOCAL space).
     *   Plain local facing direction, applied at the block's plot position via
     *   applyImpulseAtPoint(plotPos, localForce).  Generates torque when off-centre.
     */
    @Override
    public void sable$physicsTick(ServerSubLevel subLevel,
                                   RigidBodyHandle handle, double timeStep) {
        if (handle.isValid()) {
            org.joml.Vector3dc v = handle.getLinearVelocity();
            shipSpeed = (float) Math.sqrt(v.x()*v.x() + v.y()*v.y() + v.z()*v.z());
        }
        if (!handle.isValid() || redstonePower <= 0) return;

        BlockState state  = getBlockState();
        Direction  facing = state.getValue(ElectroLiftCoilBlock.FACING);

        double scale = redstonePower / 15.0;
        double force = basePush * scale * timeStep;

        // Plain LOCAL-space facing (no orientation transform — matches propeller)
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
            AeronauticsIK.LOGGER.warn("ElectroLiftCoil impulse failed: {}", e.getMessage());
        }
    }

    // ── Config update ─────────────────────────────────────────────────────────

    public void applyConfig(float basePush) {
        this.basePush = Math.max(10f, Math.min(500f, basePush));
        setChanged();
    }

    public float getBasePush() { return basePush; }
    public int   getRedstoneLevel() { return redstonePower; }

    // ── NBT ───────────────────────────────────────────────────────────────────

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putFloat("BasePush", basePush);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("BasePush")) basePush = Math.min(500f, tag.getFloat("BasePush"));
        // Legacy: discard old ForceLocal entries silently
    }
}
