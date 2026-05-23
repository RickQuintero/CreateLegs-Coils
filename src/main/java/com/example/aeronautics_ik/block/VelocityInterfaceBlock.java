package com.example.aeronautics_ik.block;

import com.example.aeronautics_ik.blockentity.VelocityInterfaceBlockEntity;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

/**
 * Velocity Interface — retro CRT monitor block that displays its sub-level's
 * live velocity vector in X/Y/Z km/h and total speed magnitude.
 *
 * No linking required.  The block reads its own sub-level velocity via
 * {@link VelocityInterfaceBlockEntity#sable$tick}.  The screen face is
 * determined by FACING (the direction the screen looks toward).
 */
public class VelocityInterfaceBlock extends BaseEntityBlock {

    public static final MapCodec<VelocityInterfaceBlock> CODEC =
            simpleCodec(VelocityInterfaceBlock::new);

    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    public VelocityInterfaceBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override public RenderShape getRenderShape(BlockState s) { return RenderShape.ENTITYBLOCK_ANIMATED; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState()
                .setValue(FACING, ctx.getNearestLookingDirection().getOpposite());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new VelocityInterfaceBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return null; // velocity read happens in sable$tick
    }
}
