package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.block.BrainControllerBlock;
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
 * Brain Controller: one leg of a walking ship.
 *
 * Place it on a ship where a leg should attach (its hip is the block's centre) with its screen facing the way the
 * leg should reach. That's all: the ship finds its Brain Controllers, grows a leg for each, and walks on them
 * ({@link ShipWalker}). Nothing to link, no bearings.
 *
 * Leg length is measured the first time the ship runs (Auto): the hip's height above the ground ÷
 * {@link LocomotionTuning#STAND_HEIGHT}, so the ship stands where it was built (4 blocks if it was built on the
 * ground or in the air). Or it's set by hand, 1 to 32 blocks. Knees (1 to 16), root and tip width and the foot only
 * change how the leg is drawn, as does its look, taken from the blocks above (knees, foot) and below (segments) the
 * controller. All set in its screen ({@code LegControllerScreen}), all in one {@link LegConfig}.
 */
public class BrainControllerBlockEntity extends BlockEntity implements BlockEntitySubLevelActor, LegController {

    private LegConfig config = LegConfig.DEFAULT;
    private double measuredLength = 0;  // 0 = not measured yet

    public BrainControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRAIN_CONTROLLER.get(), pos, state);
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

        // The block lights up while its leg is carrying weight.
        boolean holding = false;
        for (Leg leg : walker.locomotion().legs()) {
            if (worldPosition.equals(leg.key)) holding = leg.planted != null && !leg.stepping;
        }
        BlockState state = getBlockState();
        if (state.getValue(BrainControllerBlock.ACTIVE) != holding) {
            level.setBlock(worldPosition, state.setValue(BrainControllerBlock.ACTIVE, holding), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void sable$physicsTick(ServerSubLevel ship, RigidBodyHandle handle, double timeStep) {
        ShipWalker walker = ShipWalker.get(ship);
        if (walker != null && walker.isLeader(worldPosition)) walker.physics(ship, handle, timeStep);
    }

    // ── The leg ──────────────────────────────────────────────────────────────

    /** This leg as the locomotion core sees it: hip at the block's centre, reaching out of the screen side. */
    public LegSpec spec() {
        Direction facing = getBlockState().getValue(BrainControllerBlock.FACING);
        Vector3d hip = new Vector3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        return new LegSpec(hip, new Vector3d(facing.getStepX(), 0, facing.getStepZ()), legLength()).withPower(config.powerFactor())
                .withGrip(config.foot() == com.example.aeronautics_ik.leg.FootType.GRIP);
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

    public int knees() {
        return config.knees();
    }

    /** From the screen. Choosing Auto again re-measures on the next tick. */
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
        double reach = LocomotionTuning.AUTO_MAX_LEG_LENGTH * LocomotionTuning.STAND_HEIGHT * 1.2;
        Vector3d hit = new WorldTerrain(ship.getLevel()).raycast(hip, new Vector3d(hip).fma(-reach, state.up()));
        double height = hit == null ? 0 : hip.distance(hit);
        measuredLength = height >= 1.0
                ? Math.max(LocomotionTuning.AUTO_MIN_LEG_LENGTH, Math.min(LocomotionTuning.AUTO_MAX_LEG_LENGTH, height / LocomotionTuning.STAND_HEIGHT))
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
