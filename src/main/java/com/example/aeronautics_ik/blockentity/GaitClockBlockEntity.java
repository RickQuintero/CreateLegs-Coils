package com.example.aeronautics_ik.blockentity;

import com.example.aeronautics_ik.block.GaitClockBlock;
import com.example.aeronautics_ik.locomotion.Drive;
import com.example.aeronautics_ik.locomotion.sable.ShipWalker;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

/**
 * Locomotion Core (formerly the Gait Controller): steers a walking ship with redstone. The legs do the rest.
 *
 * Place it looking the way the ship should walk: like a dashboard, its display then faces you (the back), and
 * "forward" is away from it. Signal strength is speed (15 = full):
 * <ul>
 *   <li>back (display side), top or bottom: walk forward</li>
 *   <li>front: walk backward</li>
 *   <li>left / right side: turn that way (on the spot, or while walking)</li>
 * </ul>
 * With no signal the ship stands still (its feet hold it in place). Registry name kept for old worlds.
 */
public class GaitClockBlockEntity extends BlockEntity implements BlockEntitySubLevelActor {

    public GaitClockBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.GAIT_CLOCK.get(), pos, state);
    }

    @Override
    public void sable$tick(ServerSubLevel ship) {
        if (level == null) return;
        BlockState state = getBlockState();
        Direction forward = state.getValue(GaitClockBlock.FACING).getOpposite();   // the display faces the pilot

        int ahead = Math.max(signal(forward.getOpposite()), Math.max(signal(Direction.UP), signal(Direction.DOWN)));
        int back = signal(forward);
        int left = signal(forward.getCounterClockWise());
        int right = signal(forward.getClockWise());

        double walk = (ahead - back) / 15.0;
        double turn = (left - right) / 15.0;
        boolean driving = walk != 0 || turn != 0;
        if (driving) {
            Vector3d dir = new Vector3d(forward.getStepX(), 0, forward.getStepZ());
            if (walk < 0) dir.negate();
            ShipWalker.of(ship).drive(new Drive(dir, Math.abs(walk), turn), level.getGameTime());
        }
        if (state.getValue(GaitClockBlock.ACTIVE) != driving) {
            level.setBlock(worldPosition, state.setValue(GaitClockBlock.ACTIVE, driving), Block.UPDATE_CLIENTS);
        }
    }

    /** Redstone arriving from the neighbour on that side. */
    private int signal(Direction side) {
        return level == null ? 0 : level.getSignal(worldPosition.relative(side), side);
    }
}
