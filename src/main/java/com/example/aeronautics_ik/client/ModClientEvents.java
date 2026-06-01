package com.example.aeronautics_ik.client;

import com.example.aeronautics_ik.AeronauticsIK;
import com.example.aeronautics_ik.blockentity.AdvancedGyroscopeBlockEntity;
import com.example.aeronautics_ik.blockentity.ElectroLiftCoilBlockEntity;
import com.example.aeronautics_ik.blockentity.HeavyElectroLiftBlockEntity;
import com.example.aeronautics_ik.blockentity.SuperconductorBlockEntity;
import com.example.aeronautics_ik.blockentity.VelocityInterfaceBlockEntity;
import com.example.aeronautics_ik.client.particle.ElectricArcParticle;
import com.example.aeronautics_ik.registry.ModBlockEntities;
import com.example.aeronautics_ik.registry.ModParticles;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;

@EventBusSubscriber(modid = AeronauticsIK.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ModClientEvents {

    private ModClientEvents() {}

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(
                new ShaderInstance(
                        event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "electromagnetic"),
                        DefaultVertexFormat.POSITION),
                ElectromagneticShaderManager::setShader);
    }

    @SubscribeEvent
    public static void registerParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.ELECTRIC_ARC.get(),
                ElectricArcParticle.Provider::new);
    }

    @SubscribeEvent
    public static void registerAdditionalModels(ModelEvent.RegisterAdditional event) {
        event.register(new ModelResourceLocation(
                ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/advanced_gyroscope"), "standalone"));
        event.register(new ModelResourceLocation(
                ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/advanced_gyroscope_glow"), "standalone"));
        event.register(new ModelResourceLocation(
                ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/electro_lift_coil_glow"), "standalone"));
        event.register(new ModelResourceLocation(
                ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/heavy_electro_lift_glow"), "standalone"));
        event.register(new ModelResourceLocation(
                ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/superconductor"), "standalone"));
        event.register(new ModelResourceLocation(
                ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/superconductor_glow"), "standalone"));
        event.register(new ModelResourceLocation(
                ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/superconductor_shader"), "standalone"));
        event.register(new ModelResourceLocation(
                ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/electro_lift_coil_shader"), "standalone"));
        event.register(new ModelResourceLocation(
                ResourceLocation.fromNamespaceAndPath(AeronauticsIK.MOD_ID, "block/heavy_electro_lift_shader"), "standalone"));
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(
                ModBlockEntities.ADVANCED_GYROSCOPE.get(),
                AdvancedGyroscopeRenderer::new);

        event.registerBlockEntityRenderer(
                ModBlockEntities.ELECTRO_LIFT_COIL.get(),
                ElectroLiftCoilRenderer::new);

        event.registerBlockEntityRenderer(
                ModBlockEntities.HEAVY_ELECTRO_LIFT.get(),
                HeavyElectroLiftRenderer::new);

        event.registerBlockEntityRenderer(
                ModBlockEntities.VELOCITY_INTERFACE.get(),
                VelocityInterfaceRenderer::new);

        event.registerBlockEntityRenderer(
                ModBlockEntities.SUPERCONDUCTOR.get(),
                SuperconductorRenderer::new);
    }
}
