package com.example.aeronautics_ik.block;

import com.example.aeronautics_ik.blockentity.HumanoidBrainControllerBlockEntity;
import com.example.aeronautics_ik.network.OpenLegConfigPacket;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Humanoid Brain Controller: a hip for a human-like robot. Place one per leg (two for a biped) where the hips should
 * be; the leg hangs straight down from it. Its front (the glowing strip) is the way the robot faces: knees bend that
 * way. The blocks in front of and behind it give the leg its look (the space below is where the leg goes).
 * Use: opens its screen. Walking runs on Sable's ship ticks, shared with any Brain Controllers on the same ship
 * ({@link HumanoidBrainControllerBlockEntity}).
 */
public class HumanoidBrainControllerBlock extends BaseEntityBlock {

    public static final MapCodec<HumanoidBrainControllerBlock> CODEC = simpleCodec(HumanoidBrainControllerBlock::new);

    /** Lit while this leg is planted and carrying weight. */
    public static final BooleanProperty ACTIVE = BlockStateProperties.POWERED;
    /** The robot's front: knees bend this way. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    public HumanoidBrainControllerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ACTIVE, false).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(ACTIVE, FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // The front faces whoever placed it, like a furnace: stand where the robot should look.
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()).setValue(ACTIVE, false);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HumanoidBrainControllerBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp) || !(level.getBlockEntity(pos) instanceof HumanoidBrainControllerBlockEntity be)) {
            return InteractionResult.PASS;
        }
        PacketDistributor.sendToPlayer(sp, new OpenLegConfigPacket(pos, true, be.legConfig(), (float) be.legLength()));
        return InteractionResult.CONSUME;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
}
