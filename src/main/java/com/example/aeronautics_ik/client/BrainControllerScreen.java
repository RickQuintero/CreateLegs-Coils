package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.leg.LegConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Brain Controller screen (insect legs): the shared leg settings; the look comes from the blocks below and above. */
public class BrainControllerScreen extends LegControllerScreen {

    public BrainControllerScreen(BlockPos pos, LegConfig config, float currentLength) {
        super(Component.translatable("block.aeronautics_ik.brain_controller"), pos, config, currentLength);
    }

    @Override protected int titleColor() { return 0xFF5AB4FF; }

    @Override protected Component lookHint() { return Component.translatable("gui.aeronautics_ik.leg_look_desc"); }
}
