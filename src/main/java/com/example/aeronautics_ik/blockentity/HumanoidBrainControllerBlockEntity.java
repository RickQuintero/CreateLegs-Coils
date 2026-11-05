package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.block.HumanoidBrainControllerBlock;
import com.example.aeronautics_ik.leg.LegConfig;
import com.example.aeronautics_ik.leg.LegController;
import com.example.aeronautics_ik.locomotion.Leg;
import com.example.aeronautics_ik.locomotion.LegSpec;
import com.example.aeronautics_ik.locomotion.LocomotionTuning;
import com.example.aeronautics_ik.locomotion.ShipState;
import com.example.aeronautics_ik.locomotion.sable.SableShip;
import com.example.aeronautics_ik.locomotion.sable.ShipWalker;
import com.example.aeronautics_ik.locomotion.sable.WorldTerrain;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * Humanoid Brain Controller: one human-like leg of a walking ship.
 *
 * <p>A sibling of the Brain Controller, not a replacement: it reports its leg to the same {@link ShipWalker} (same
 * foot planner, gait and balance), only with human proportions ({@link LegSpec}: the foot rests straight under the
 * hip, {@link LocomotionTuning#HUMANOID_HOME_RADIUS}, and the hip stands tall,
 * {@link LocomotionTuning#HUMANOID_STAND_HEIGHT}). Its leg is drawn with the straight-limb solver
 * ({@code StraightIK}) instead of the insect arc. Both kinds can share a ship.
 *
 * <p>Settings are the shared {@link LegConfig}; Auto length is measured from the ground the first time the ship
 * runs (hip height ÷ the humanoid stand height), so a robot stands at the height it was built.
 */
public class HumanoidBrainControllerBlockEntity extends BlockEntity implements BlockEntitySubLevelActor, LegController {

    private LegConfig config = LegConfig.DEFAULT;
    private double measuredLength = 0;  // 0 = not measured yet

    public HumanoidBrainControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HUMANOID_BRAIN_CONTROLLER.get(), pos, state);
    }

    // ── Sable ────────────────────────────────────────────────────────────────

    @Override
    public void sable$tick(ServerSubLevel ship) {
        if (level == null) return;
        long now = level.getGameTime();
        if (config.length() == 0 && measuredLength <= 0) measure(ship);

        ShipWalker walker = ShipWalker.of(ship);
        walker.anchor(worldPosition, spec(), now);
        walker.tick(ship, now);

        boolean holding = false;
        for (Leg leg : walker.locomotion().legs()) {
            if (worldPosition.equals(leg.key)) holding = leg.planted != null && !leg.stepping;
        }
        BlockState state = getBlockState();
        if (state.getValue(HumanoidBrainControllerBlock.ACTIVE) != holding) {
            level.setBlock(worldPosition, state.setValue(HumanoidBrainControllerBlock.ACTIVE, holding), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void sable$physicsTick(ServerSubLevel ship, RigidBodyHandle handle, double timeStep) {
        ShipWalker walker = ShipWalker.get(ship);
        if (walker != null && walker.isLeader(worldPosition)) walker.physics(ship, handle, timeStep);
    }

    // ── The leg ──────────────────────────────────────────────────────────────

    /** This leg as the locomotion sees it: hip at the block's centre, facing the robot's front, human proportions. */
    public LegSpec spec() {
        Direction facing = getBlockState().getValue(HumanoidBrainControllerBlock.FACING);
        Vector3d hip = new Vector3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        return new LegSpec(hip, new Vector3d(facing.getStepX(), 0, facing.getStepZ()), legLength(),
                LocomotionTuning.HUMANOID_HOME_RADIUS, LocomotionTuning.HUMANOID_STAND_HEIGHT);
    }

    @Override
    public double legLength() {
        if (config.length() > 0) return config.length();
        return measuredLength > 0 ? measuredLength : LocomotionTuning.DEFAULT_LEG_LENGTH;
    }

    @Override
    public LegConfig legConfig() {
        return config;
    }

    @Override
    public void configure(LegConfig config) {
        if (config.length() == 0 && this.config.length() != 0) measuredLength = 0;
        this.config = config;
        changed();
    }

    private void measure(ServerSubLevel ship) {
        ShipState state = SableShip.lastTick(ship);
        if (state == null) return;
        Vector3d hip = state.pose.toWorld(new Vector3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5));
        double reach = LocomotionTuning.AUTO_MAX_LEG_LENGTH * LocomotionTuning.HUMANOID_STAND_HEIGHT * 1.2;
        Vector3d hit = new WorldTerrain(ship.getLevel()).raycast(hip, new Vector3d(hip).fma(-reach, state.up()));
        double height = hit == null ? 0 : hip.distance(hit);
        measuredLength = height >= 1.0
                ? Math.max(LocomotionTuning.AUTO_MIN_LEG_LENGTH, Math.min(LocomotionTuning.AUTO_MAX_LEG_LENGTH, height / LocomotionTuning.HUMANOID_STAND_HEIGHT))
                : LocomotionTuning.DEFAULT_LEG_LENGTH;
        changed();
    }

    private void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // ── NBT / sync ───────────────────────────────────────────────────────────

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        config.save(tag);
        tag.putDouble("MeasuredLegLength", measuredLength);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        config = LegConfig.load(tag);
        measuredLength = tag.getDouble("MeasuredLegLength");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
