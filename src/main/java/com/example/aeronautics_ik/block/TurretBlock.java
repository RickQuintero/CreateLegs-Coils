package com.example.aeronautics_ik.block;

import com.example.aeronautics_ik.blockentity.TurretBlockEntity;
import com.example.aeronautics_ik.network.OpenTurretConfigPacket;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import com.example.aeronautics_ik.turret.TurretAim;
import com.example.aeronautics_ik.turret.TurretFrame;
import com.example.aeronautics_ik.turret.TurretType;
import com.mojang.serialization.MapCodec;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * An automated turret. FACING is the turret's local up: the side it stands away from, so it mounts on any face of any
 * block. It only wakes to a redstone signal from its local bottom, whichever way that points; POWERED records that.
 *
 * The base is an ordinary block model with one model per FACING, baked into the chunk or ship mesh for free; only the
 * moving head has a renderer. The block itself is one cube, the rest of the base hangs over its neighbours like the
 * Heavy Electro Lift's disc does.
 */
public class TurretBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 16, 16);

    private final TurretType type;
    private final MapCodec<TurretBlock> codec;

    public TurretBlock(TurretType type, Properties props) {
        super(props);
        this.type = type;
        this.codec = simpleCodec(p -> new TurretBlock(type, p));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(POWERED, false));
    }

    public TurretType type() {
        return type;
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return codec; }

    @Override public RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, POWERED);
    }

    /** The redstone signal coming in through the turret's local bottom. */
    private static boolean signalFromBottom(Level level, BlockPos pos, Direction up) {
        return level.getSignal(pos.relative(up.getOpposite()), up.getOpposite()) > 0;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction up = ctx.getClickedFace();
        return defaultBlockState().setValue(FACING, up)
                .setValue(POWERED, signalFromBottom(ctx.getLevel(), ctx.getClickedPos(), up));
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean isMoving) {
        if (level.isClientSide()) return;
        boolean powered = signalFromBottom(level, pos, state.getValue(FACING));
        if (powered != state.getValue(POWERED)) level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
    }

    /** The barrel starts out looking the way the player was looking, turned into the turret's own frame. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (placer == null || !(level.getBlockEntity(pos) instanceof TurretBlockEntity be)) return;
        Vec3 look = placer.getLookAngle();
        Vector3d dir = new Vector3d(look.x, look.y, look.z);
        SubLevel ship = Sable.HELPER.getContaining(level, pos);
        if (ship != null) ship.logicalPose().orientation().transformInverse(dir);
        Direction up = state.getValue(FACING);
        TurretFrame.forUp(up.getStepX(), up.getStepY(), up.getStepZ()).toLocal(dir);
        be.targeting().place(placer.getUUID(), (float) TurretAim.yawOf(dir));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp) || !(level.getBlockEntity(pos) instanceof TurretBlockEntity be)) return InteractionResult.PASS;
        PacketDistributor.sendToPlayer(sp, new OpenTurretConfigPacket(pos, be.targeting().categories(),
                be.targeting().restYaw(), be.targeting().restPitch(), be.laserExplosive()));
        return InteractionResult.CONSUME;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TurretBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) {
            return createTickerHelper(type, ModBlockEntities.TURRET.get(), (l, p, s, be) -> be.clientTick());
        }
        return createTickerHelper(type, ModBlockEntities.TURRET.get(), (l, p, s, be) -> be.serverTick((ServerLevel) l));
    }
}
