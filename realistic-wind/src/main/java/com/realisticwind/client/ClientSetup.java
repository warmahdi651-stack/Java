package com.realisticwind.client;

import com.realisticwind.client.gui.WindConfigScreen;
import com.realisticwind.client.gui.WindHudOverlay;
import com.realisticwind.client.particle.WindDebrisParticle;
import com.realisticwind.client.render.WindAtmosphereRenderer;
import com.realisticwind.client.render.WindStreakRenderer;
import com.realisticwind.particle.ModParticles;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;

public final class ClientSetup {
    public static void register(IEventBus modBus) {
        modBus.addListener(ClientSetup::onRegisterParticles);

        MinecraftForge.EVENT_BUS.register(new WindClientTicker());
        MinecraftForge.EVENT_BUS.register(new WindStreakRenderer());
        MinecraftForge.EVENT_BUS.register(new WindAtmosphereRenderer());
        MinecraftForge.EVENT_BUS.register(new WindHudOverlay());

        ModLoadingContext.get().registerExtensionPoint(
            ConfigScreenHandler.ConfigScreenFactory.class,
            () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new WindConfigScreen(parent))
        );
    }

    private static void onRegisterParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.BLOWN_LEAF.get(), WindDebrisParticle.LeafProvider::new);
        event.registerSpriteSet(ModParticles.CHERRY_PETAL.get(), WindDebrisParticle.PetalProvider::new);
        event.registerSpriteSet(ModParticles.POLLEN_MOTE.get(), WindDebrisParticle.PollenProvider::new);
        event.registerSpriteSet(ModParticles.SAND_GRAIN.get(), WindDebrisParticle.SandProvider::new);
        event.registerSpriteSet(ModParticles.SNOW_DRIFT.get(), WindDebrisParticle.SnowProvider::new);
        event.registerSpriteSet(ModParticles.SEA_SPRAY.get(), WindDebrisParticle.SprayProvider::new);
    }

    private ClientSetup() {}
}
