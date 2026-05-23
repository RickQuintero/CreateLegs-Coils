package com.example.aeronautics_ik.item;

import com.example.aeronautics_ik.blockentity.BrainControllerBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

/**
 * Link Controller — connects swivel bearings to a Brain Controller.
 *
 *   Right-click Brain              → select this brain
 *   Right-click swivel bearing     → link bearing to selected brain's chain
 *   Shift+right-click bearing      → unlink bearing from selected brain
 *   Shift+right-click air/other    → clear selection
 */
public class LinkControllerItem extends Item {

    private static final String TAG_HAS = "HasController";
    private static final String TAG_X   = "ControllerX";
    private static final String TAG_Y   = "ControllerY";
    private static final String TAG_Z   = "ControllerZ";

    public LinkControllerItem(Properties properties) { super(properties); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getLevel().isClientSide()) return InteractionResult.SUCCESS;

        ServerLevel level    = (ServerLevel) ctx.getLevel();
        BlockPos    clickPos = ctx.getClickedPos();
        ItemStack   stack    = ctx.getItemInHand();
        BlockEntity be       = level.getBlockEntity(clickPos);
        boolean     shift    = ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown();

        // ── Right-click a Brain ───────────────────────────────────────────────
        if (be instanceof BrainControllerBlockEntity) {
            setController(stack, clickPos);
            msg(ctx, "Brain selected at " + clickPos.toShortString()
                    + ".  Right-click bearings to link.", ChatFormatting.GREEN);
            return InteractionResult.SUCCESS;
        }

        // ── Right-click a swivel bearing ──────────────────────────────────────
        if (be != null && be.getClass().getName().endsWith("SwivelBearingBlockEntity")) {
            if (!hasController(stack)) {
                msg(ctx, "Select a Brain first.", ChatFormatting.RED);
                return InteractionResult.FAIL;
            }
            BlockPos brainPos = getController(stack);
            if (!(level.getBlockEntity(brainPos) instanceof BrainControllerBlockEntity brainBE)) {
                msg(ctx, "Selected brain no longer exists. Re-select it.", ChatFormatting.RED);
                clearController(stack);
                return InteractionResult.FAIL;
            }
            if (shift) {
                if (brainBE.isLinked(clickPos)) {
                    brainBE.removeLinkedBearing(clickPos);
                    msg(ctx, "Unlinked bearing at " + clickPos.toShortString(), ChatFormatting.YELLOW);
                } else {
                    msg(ctx, "Bearing not linked to this brain.", ChatFormatting.GRAY);
                }
            } else {
                if (brainBE.isLinked(clickPos)) {
                    msg(ctx, "Already linked: " + getChainDesc(brainBE, clickPos), ChatFormatting.AQUA);
                } else {
                    brainBE.addLinkedBearing(clickPos);
                    msg(ctx, "Linked bearing at " + clickPos.toShortString(), ChatFormatting.GREEN);
                }
            }
            return InteractionResult.SUCCESS;
        }

        // ── Shift + anything else → clear ─────────────────────────────────────
        if (shift) {
            clearController(stack);
            msg(ctx, "Selection cleared.", ChatFormatting.GRAY);
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx,
                                List<Component> tooltip, TooltipFlag flag) {
        if (hasController(stack)) {
            tooltip.add(Component.literal("Brain: " + getController(stack).toShortString())
                    .withStyle(ChatFormatting.GREEN));
            tooltip.add(Component.literal("Right-click bearing to link  |  Shift+click to unlink")
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else {
            tooltip.add(Component.literal("No selection").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.literal("Right-click a Brain Controller to select it.")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    @Override
    public boolean isFoil(ItemStack stack) { return hasController(stack); }

    // ── DataComponents helpers ────────────────────────────────────────────────

    private static void setController(ItemStack stack, BlockPos pos) {
        CompoundTag tag = readTag(stack);
        tag.putBoolean(TAG_HAS, true);
        tag.putInt(TAG_X, pos.getX());
        tag.putInt(TAG_Y, pos.getY());
        tag.putInt(TAG_Z, pos.getZ());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    private static void clearController(ItemStack stack) {
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(new CompoundTag()));
    }

    public static boolean hasController(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().getBoolean(TAG_HAS);
    }

    public static BlockPos getController(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null) return BlockPos.ZERO;
        CompoundTag tag = d.copyTag();
        return new BlockPos(tag.getInt(TAG_X), tag.getInt(TAG_Y), tag.getInt(TAG_Z));
    }

    private static CompoundTag readTag(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d != null ? d.copyTag() : new CompoundTag();
    }

    // Kept for ProbeMoverItem compatibility
    public static BlockPos getBrainPos(ItemStack stack) { return getController(stack); }
    public static boolean isLinked(ItemStack stack)     { return hasController(stack); }
    public static boolean isVisualize(ItemStack stack)  { return false; }

    private static String getChainDesc(BrainControllerBlockEntity brain, BlockPos pos) {
        var chains = brain.getLegChains();
        for (int c = 0; c < chains.size(); c++) {
            int idx = chains.get(c).bearingPositions.indexOf(pos);
            if (idx >= 0) return "chain " + c + ", joint " + idx;
        }
        return "unknown";
    }

    private static void msg(UseOnContext ctx, String text, ChatFormatting color) {
        if (ctx.getPlayer() != null)
            ctx.getPlayer().sendSystemMessage(Component.literal(text).withStyle(color));
    }
}
