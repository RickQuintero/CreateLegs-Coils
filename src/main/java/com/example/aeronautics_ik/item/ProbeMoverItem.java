package com.example.aeronautics_ik.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Probe Mover: the walking debug view. While it's in either hand, walking ships show what their legs are thinking:
 * home spots, footholds, step urgency, the support polygon, centre of mass and weight shift
 * ({@code BrainControllerRenderer}). Nothing to click.
 */
public class ProbeMoverItem extends Item {

    public ProbeMoverItem(Properties properties) { super(properties); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.aeronautics_ik.probe_mover"));
    }
}
