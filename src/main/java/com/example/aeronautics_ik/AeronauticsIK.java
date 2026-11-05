package com.example.aeronautics_ik;

import com.example.aeronautics_ik.network.ModNetwork;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import com.example.aeronautics_ik.registry.ModBlocks;
import com.example.aeronautics_ik.registry.ModItems;
import com.example.aeronautics_ik.registry.ModParticles;
import com.example.aeronautics_ik.registry.ModCreativeTabs;
import com.example.aeronautics_ik.registry.ModSounds;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(AeronauticsIK.MOD_ID)
public class AeronauticsIK {

    public static final String MOD_ID = "aeronautics_ik";
    public static final Logger LOGGER = LogUtils.getLogger();

    public AeronauticsIK(IEventBus modBus) {
        ModBlocks.BLOCKS.register(modBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modBus);
        ModItems.ITEMS.register(modBus);
        com.example.aeronautics_ik.registry.ModEntityTypes.ENTITY_TYPES.register(modBus);
        ModParticles.PARTICLE_TYPES.register(modBus);
        ModSounds.SOUNDS.register(modBus);
        ModCreativeTabs.CREATIVE_TABS.register(modBus);
        ModNetwork.register(modBus);
    }
}
