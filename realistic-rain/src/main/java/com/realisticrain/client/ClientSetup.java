package com.realisticrain.client;

import com.realisticrain.block.ModBlocks;
import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.client.gui.RainConfigScreen;
import com.realisticrain.client.particle.EaveStreamParticle;
import com.realisticrain.client.particle.FireflyParticle;
import com.realisticrain.client.particle.HailParticle;
import com.realisticrain.client.particle.RainMistParticle;
import com.realisticrain.client.particle.RainSplashParticle;
import com.realisticrain.client.particle.RoofDripParticle;
import com.realisticrain.client.particle.SprayDropParticle;
import com.realisticrain.client.particle.WaterRippleParticle;
import com.realisticrain.client.particle.WindLeafParticle;
import com.realisticrain.client.render.AtmosphereRenderer;
import com.realisticrain.client.render.RainbowRenderer;
import com.realisticrain.client.render.ScreenDropletsRenderer;
import com.realisticrain.client.render.StormSkyRenderer;
import com.realisticrain.client.render.WetnessRenderer;
import com.realisticrain.particle.ModParticles;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.util.Mth;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;

public final class ClientSetup {
    public static void init(IEventBus modBus) {
        modBus.addListener(ClientSetup::onRegisterParticles);
        modBus.addListener(ClientSetup::onRegisterBlockColors);

        ModLoadingContext.get().registerExtensionPoint(
            ConfigScreenHandler.ConfigScreenFactory.class,
            () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new RainConfigScreen(parent))
        );

        MinecraftForge.EVENT_BUS.register(new RainClientTicker());
        // Register StormSkyRenderer before RainbowRenderer so rainbows glow cleanly over distant shafts/clouds
        MinecraftForge.EVENT_BUS.addListener(StormSkyRenderer::onRenderLevelStage);
        MinecraftForge.EVENT_BUS.addListener(RainbowRenderer::onRenderLevelStage);
        MinecraftForge.EVENT_BUS.addListener(WetnessRenderer::onRenderLevelStage);
        MinecraftForge.EVENT_BUS.addListener(AtmosphereRenderer::onRenderFog);
        MinecraftForge.EVENT_BUS.addListener(AtmosphereRenderer::onComputeFogColor);
        MinecraftForge.EVENT_BUS.addListener(ScreenDropletsRenderer::onRenderOverlay);
    }

    private static void onRegisterParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.RAIN_SPLASH.get(), RainSplashParticle.Provider::new);
        event.registerSpriteSet(ModParticles.WATER_RIPPLE.get(), WaterRippleParticle.Provider::new);
        event.registerSpriteSet(ModParticles.ROOF_DRIP.get(), RoofDripParticle.Provider::new);
        event.registerSpriteSet(ModParticles.RAIN_MIST.get(), RainMistParticle.Provider::new);
        event.registerSpriteSet(ModParticles.SPRAY_DROP.get(), SprayDropParticle.Provider::new);
        event.registerSpriteSet(ModParticles.WIND_LEAF.get(), WindLeafParticle.Provider::new);
        event.registerSpriteSet(ModParticles.HAIL.get(), HailParticle.Provider::new);
        event.registerSpriteSet(ModParticles.FIREFLY.get(), FireflyParticle.Provider::new);
        event.registerSpriteSet(ModParticles.EAVE_STREAM.get(), EaveStreamParticle.Provider::new);
    }

    private static void onRegisterBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tintIndex) -> {
            if (level == null || pos == null) {
                return 0x8EB5D6;
            }
            int biomeWater = BiomeColors.getAverageWaterColor(level, pos);
            int br = (biomeWater >> 16) & 0xFF;
            int bg = (biomeWater >> 8) & 0xFF;
            int bb = biomeWater & 0xFF;

            // Blend biome water tint with bright silvery overcast sky reflection so puddles look glossy & natural
            int lvl = state.hasProperty(RainPuddleBlock.LEVEL) ? state.getValue(RainPuddleBlock.LEVEL) : 2;
            float skyMix = Mth.clamp(0.66F - (lvl - 1) * 0.08F, 0.38F, 0.68F);
            int r = (int) Mth.lerp(skyMix, br, 178.0F);
            int g = (int) Mth.lerp(skyMix, bg, 198.0F);
            int b = (int) Mth.lerp(skyMix, bb, 218.0F);
            return (r << 16) | (g << 8) | b;
        }, ModBlocks.RAIN_PUDDLE.get());

        // Silty brownish-teal rainwater tint for temporary floodwater (distinct from clear ocean water)
        event.register((state, level, pos, tintIndex) -> {
            if (level == null || pos == null) {
                return 0x6F8784;
            }
            int biomeWater = BiomeColors.getAverageWaterColor(level, pos);
            int br = (biomeWater >> 16) & 0xFF;
            int bg = (biomeWater >> 8) & 0xFF;
            int bb = biomeWater & 0xFF;
            int r = (int) Mth.lerp(0.62F, br, 118.0F);
            int g = (int) Mth.lerp(0.62F, bg, 134.0F);
            int b = (int) Mth.lerp(0.62F, bb, 122.0F);
            return (r << 16) | (g << 8) | b;
        }, ModBlocks.FLOOD_WATER.get());
    }

    private ClientSetup() {}
}
