package com.example.aeronautics_ik.item;

import com.example.aeronautics_ik.block.BrainControllerBlock;
import com.example.aeronautics_ik.network.SetProbeOverridePacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Probe Mover — debug / design tool for the IK system.
 *
 * Right-click on P_BrainController  → link this tool to that brain
 * Right-click anywhere else          → move probe to look target (if linked)
 * Shift + right-click                → toggle visualization overlay on/off
 *
 * When linked the item glows (enchantment foil).
 * The visualization shows the full IK chain: bearings, probe origin,
 * planted foot, ideal foot, step arc, and step-range indicator.
 */
public class ProbeMoverItem extends Item {

    private static final String TAG_BRAIN_X   = "BrainX";
    private static final String TAG_BRAIN_Y   = "BrainY";
    private static final String TAG_BRAIN_Z   = "BrainZ";
    private static final String TAG_LINKED    = "Linked";
    private static final String TAG_VIS       = "Visualize";

    /** How far the probe ray is cast when right-clicking in air. */
    private static final double PROBE_REACH = 20.0;

    public ProbeMoverItem(Properties properties) {
        super(properties);
    }

    // ── Right-click on a block or in air ─────────────────────────────────────

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos clicked = ctx.getClickedPos();
        ItemStack stack = ctx.getItemInHand();
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;

        boolean onBrain = level.getBlockState(clicked).getBlock() instanceof BrainControllerBlock;

        // ── Shift + right-click on brain → LINK ──────────────────────────────
        // sidedSuccess = CONSUME on server, SUCCESS on client.  CONSUME fully
        // swallows the interaction before useWithoutItem() can fire the config GUI.
        if (player.isShiftKeyDown() && onBrain) {
            if (!level.isClientSide()) {
                link(stack, clicked);
                player.sendSystemMessage(Component.literal(
                        "Probe Mover linked to brain at " + clicked.toShortString())
                        .withStyle(ChatFormatting.GREEN));
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        // ── Right-click on brain → toggle visualization (suppress config GUI) ─
        if (onBrain) {
            if (!level.isClientSide()) {
                toggleVisualize(stack);
                player.sendSystemMessage(Component.literal(
                        isVisualize(stack) ? "Visualization ON" : "Visualization OFF")
                        .withStyle(ChatFormatting.AQUA));
            }
            // CONSUME on server suppresses useWithoutItem() / the config GUI.
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        // ── Right-click on any other surface → move probe there ──────────────
        if (!level.isClientSide() && isLinked(stack)) {
            sendProbeMove(stack, ctx.getClickLocation());
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide() || !isLinked(stack))
            return InteractionResultHolder.pass(stack);

        // Shift + right-click in air → CLEAR probe override (resume auto-stepping)
        if (player.isShiftKeyDown()) {
            BlockPos brainPos = getBrainPos(stack);
            PacketDistributor.sendToServer(
                    new SetProbeOverridePacket(brainPos, 0, 0, 0, false));
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Probe cleared — auto-stepping resumed.")
                    .withStyle(net.minecraft.ChatFormatting.YELLOW));
            return InteractionResultHolder.success(stack);
        }

        // Right-click in air → move probe to look target
        Vec3 eye  = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 end  = eye.add(look.scale(PROBE_REACH));
        HitResult hit = level.clip(new ClipContext(
                eye, end, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player));
        Vec3 target = hit.getType() != HitResult.Type.MISS ? hit.getLocation() : end;
        sendProbeMove(stack, target);
        return InteractionResultHolder.success(stack);
    }

    // ── Tooltip ───────────────────────────────────────────────────────────────

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx,
                                List<Component> tooltip, TooltipFlag flag) {
        if (isLinked(stack)) {
            tooltip.add(Component.literal("Linked: " + getBrainPos(stack).toShortString())
                    .withStyle(ChatFormatting.GREEN));
            tooltip.add(Component.literal(isVisualize(stack)
                    ? "Visualization: ON" : "Visualization: OFF")
                    .withStyle(isVisualize(stack) ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.literal("Not linked — right-click a Brain Controller")
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.literal("Right-click brain → toggle visualization")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("Shift+right-click brain → link brain")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("Right-click surface/air → move probe")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("Shift+right-click in air → clear probe (auto-step)")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isFoil(ItemStack stack) { return isLinked(stack); }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static void sendProbeMove(ItemStack stack, Vec3 target) {
        BlockPos brainPos = getBrainPos(stack);
        PacketDistributor.sendToServer(
                new SetProbeOverridePacket(brainPos,
                        target.x, target.y, target.z, true));
    }

    // ── DataComponents NBT helpers ────────────────────────────────────────────

    private static void link(ItemStack stack, BlockPos pos) {
        CompoundTag tag = readTag(stack);
        tag.putBoolean(TAG_LINKED, true);
        tag.putInt(TAG_BRAIN_X, pos.getX());
        tag.putInt(TAG_BRAIN_Y, pos.getY());
        tag.putInt(TAG_BRAIN_Z, pos.getZ());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    private static void toggleVisualize(ItemStack stack) {
        CompoundTag tag = readTag(stack);
        tag.putBoolean(TAG_VIS, !tag.getBoolean(TAG_VIS));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    public static boolean isLinked(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().getBoolean(TAG_LINKED);
    }

    public static boolean isVisualize(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().getBoolean(TAG_VIS);
    }

    public static BlockPos getBrainPos(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null) return BlockPos.ZERO;
        CompoundTag tag = d.copyTag();
        return new BlockPos(tag.getInt(TAG_BRAIN_X), tag.getInt(TAG_BRAIN_Y), tag.getInt(TAG_BRAIN_Z));
    }

    private static CompoundTag readTag(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d != null ? d.copyTag() : new CompoundTag();
    }
}
