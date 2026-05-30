package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid = AeronauticsIK.MOD_ID,
                    bus   = EventBusSubscriber.Bus.GAME,
                    value = Dist.CLIENT)
public final class ElectromagneticRenderEvents {

    private ElectromagneticRenderEvents() {}

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        // GameTime for the fragment shader noise/pulse.  The animation is driven by
        // GameTime * 0.001 so integer-tick precision is fine here — the sub-tick ghost
        // displacement is already interpolated with partialTick inside each block entity
        // renderer's render() method.
        float gameTime = (float) mc.level.getGameTime();

        ElectromagneticShaderManager.flushFrame(gameTime);
    }
}
