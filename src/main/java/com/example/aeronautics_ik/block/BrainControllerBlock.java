package com.example.aeronautics_ik.block;

import com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity;
import com.example.aeronautics_ik.network.OpenBrainConfigPacket;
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
import org.jetbrains.annotations.Nullable;

public class BrainControllerBlock extends BaseEntityBlock {

    public static final MapCodec<BrainControllerBlock> CODEC = simpleCodec(BrainControllerBlock::new);

    /** True while the brain has linked bearings and is currently running (power > 0). */
    public static final BooleanProperty  ACTIVE = BlockStateProperties.POWERED;
    /** Horizontal direction the screen face looks toward. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    public BrainControllerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(ACTIVE, false)
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(ACTIVE, FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // Screen faces the player: block front = opposite of player's looking direction.
        return defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(ACTIVE, false);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BrainControllerBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return createTickerHelper(type, ModBlockEntities.BRAIN_CONTROLLER.get(),
                BrainControllerBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level,
                                               BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof BrainControllerBlockEntity be))
            return InteractionResult.PASS;

        BrainControllerBlockEntity.LegChainConfig cfg = be.getFirstChainConfig();
        double stepRange  = cfg != null ? cfg.stepRange  : 2.0;
        double stepHeight = cfg != null ? cfg.stepHeight : 0.8;
        double fx = cfg != null ? cfg.footOffset.x : 0;
        double fy = cfg != null ? cfg.footOffset.y : 0;
        double fz = cfg != null ? cfg.footOffset.z : 0;

        boolean motorFlip    = cfg != null && cfg.motorFlip;
        boolean redstoneStep = be.getStepMode() == BrainControllerBlockEntity.StepMode.REDSTONE_STEP;
        PacketDistributor.sendToPlayer(sp,
                new OpenBrainConfigPacket(pos, stepRange, stepHeight, fx, fy, fz,
                        be.getGlobalSpeed(), be.isVisualize(), motorFlip, redstoneStep));
        return InteractionResult.SUCCESS;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
}
