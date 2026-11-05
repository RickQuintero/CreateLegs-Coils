package com.example.aeronautics_ik.block;

import com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import com.example.aeronautics_ik.network.OpenLegConfigPacket;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Brain Controller: a leg anchor. Place it on a ship with its screen facing where the leg should reach.
 * Use: opens its screen (leg length, knees). The blocks above and below it give the leg its look.
 * The walking itself runs on Sable's ship ticks ({@link BrainControllerBlockEntity}).
 */
public class BrainControllerBlock extends BaseEntityBlock {

    public static final MapCodec<BrainControllerBlock> CODEC = simpleCodec(BrainControllerBlock::new);

    /** Lit while this leg is planted and carrying weight. */
    public static final BooleanProperty ACTIVE = BlockStateProperties.POWERED;
    /** The screen side: the leg reaches out this way. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    public BrainControllerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ACTIVE, false).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(ACTIVE, FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // Placed looking inward at the ship, the screen (and the leg) faces outward.
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()).setValue(ACTIVE, false);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BrainControllerBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp) || !(level.getBlockEntity(pos) instanceof BrainControllerBlockEntity be)) {
            return InteractionResult.PASS;
        }
        PacketDistributor.sendToPlayer(sp, new OpenLegConfigPacket(pos, false, be.legConfig(), (float) be.legLength()));
        return InteractionResult.CONSUME;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
}
