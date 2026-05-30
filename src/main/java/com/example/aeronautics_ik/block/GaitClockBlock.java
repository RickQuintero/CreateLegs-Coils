package com.example.aeronautics_ik.block;

import com.example.aeronautics_ik.blockentity.GaitClockBlockEntity;
import com.example.aeronautics_ik.network.OpenGaitClockConfigPacket;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;

public class GaitClockBlock extends BaseEntityBlock {

    public static final MapCodec<GaitClockBlock> CODEC = simpleCodec(GaitClockBlock::new);

    /** True while at least one phase is enabled and the clock is cycling. */
    public static final BooleanProperty  ACTIVE = BlockStateProperties.POWERED;
    /** Horizontal direction the display face looks toward. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public GaitClockBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any()
                .setValue(ACTIVE, false)
                .setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override public RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(ACTIVE, FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(ACTIVE, false);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GaitClockBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return createTickerHelper(type, ModBlockEntities.GAIT_CLOCK.get(),
                GaitClockBlockEntity::serverTick);
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level,
                                            BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof GaitClockBlockEntity be))
            return InteractionResult.PASS;

        PacketDistributor.sendToPlayer(sp, new OpenGaitClockConfigPacket(
                pos, be.getPhaseCount(), be.getPhaseTicks(), be.getPhaseEnabled()));
        return InteractionResult.CONSUME;
    }

    // The Gait Controller no longer emits redstone from its faces.
    // It reads redstone on its UP face as a master enable signal.
    // Brain Controllers are discovered by direct adjacency, not wired redstone.
}
