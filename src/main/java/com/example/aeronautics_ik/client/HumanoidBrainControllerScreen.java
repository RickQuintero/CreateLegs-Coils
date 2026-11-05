package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.leg.LegConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Humanoid Brain Controller screen: the same leg settings as the Brain Controller (one shared layout), its own title
 * and accent, and its look taken from the blocks in front of and behind it. Rows for arms and stance go here later.
 */
public class HumanoidBrainControllerScreen extends LegControllerScreen {

    public HumanoidBrainControllerScreen(BlockPos pos, LegConfig config, float currentLength) {
        super(Component.translatable("block.aeronautics_ik.humanoid_brain_controller"), pos, config, currentLength);
    }

    @Override protected int titleColor() { return 0xFF7FE0C8; }

    @Override protected Component lookHint() { return Component.translatable("gui.aeronautics_ik.humanoid_look_desc"); }
}
