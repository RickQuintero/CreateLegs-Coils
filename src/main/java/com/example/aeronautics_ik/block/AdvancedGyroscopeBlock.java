package com.example.aeronautics_ik.block;

import com.example.aeronautics_ik.blockentity.AdvancedGyroscopeBlockEntity;
import com.example.aeronautics_ik.network.OpenGyroConfigPacket;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import com.example.aeronautics_ik.registry.ModParticles;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.util.RandomSource;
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

/**
 * Advanced Gyroscope — orientation stabiliser for Sable sub-levels.
 *
 * No GUI.  Redstone analog input (0–15) sets correction strength.
 * Multiple blocks in the same sub-level add their forces together.
 *
 * Physics are applied entirely inside {@link AdvancedGyroscopeBlockEntity}.
 */
public class AdvancedGyroscopeBlock extends BaseEntityBlock {

    public static final MapCodec<AdvancedGyroscopeBlock> CODEC =
            simpleCodec(AdvancedGyroscopeBlock::new);

    public static final DirectionProperty FACING  = BlockStateProperties.FACING;
    public static final BooleanProperty   POWERED = BlockStateProperties.POWERED;

    public AdvancedGyroscopeBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING,  Direction.UP)
                .setValue(POWERED, false));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override public RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, POWERED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState()
                .setValue(FACING,  ctx.getNearestLookingDirection().getOpposite())
                .setValue(POWERED, ctx.getLevel().hasNeighborSignal(ctx.getClickedPos()));
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level,
                                             BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof AdvancedGyroscopeBlockEntity be))
            return InteractionResult.PASS;
        PacketDistributor.sendToPlayer(sp,
                new OpenGyroConfigPacket(pos, be.getGyroMode(), be.getBaseStrength()));
        return InteractionResult.CONSUME;
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos,
                                Block block, BlockPos fromPos, boolean isMoving) {
        if (level.isClientSide()) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (powered != state.getValue(POWERED))
            level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_ALL);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AdvancedGyroscopeBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return null; // all logic in sable$tick / sable$physicsTick
    }

    /**
     * Client-side ambient tick — spawns subtle electric-arc particles from
     * the inner cube surface only when the gyroscope is powered.
     * Uses the same ELECTRIC_ARC particle type as Superconductor and
     * ElectroLiftCoil; density is deliberately lower (2 per tick max).
     */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos,
                            RandomSource random) {
        if (!state.getValue(POWERED)) return;

        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;

        // Spawn 1-2 particles per tick — subtle, not overwhelming
        int count = 1 + random.nextInt(2);
        for (int i = 0; i < count; i++) {
            // Random point near the inner cube surface (r ≈ 0.2 from centre)
            double angle  = random.nextDouble() * 2 * Math.PI;
            double height = (random.nextDouble() - 0.5) * 0.35;
            double r      = 0.18 + random.nextDouble() * 0.04;

            level.addParticle(ModParticles.ELECTRIC_ARC.get(),
                    cx + Math.cos(angle) * r,
                    cy + height,
                    cz + Math.sin(angle) * r,
                    (random.nextDouble() - 0.5) * 0.015,
                    random.nextDouble() * 0.01,
                    (random.nextDouble() - 0.5) * 0.015);
        }
    }
}
