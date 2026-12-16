package com.realisticrain;

import com.mojang.logging.LogUtils;
import com.realisticrain.block.ModBlocks;
import com.realisticrain.client.ClientSetup;
import com.realisticrain.command.RainCommand;
import com.realisticrain.config.RainClientConfig;
import com.realisticrain.config.RainCommonConfig;
import com.realisticrain.network.RainNetwork;
import com.realisticrain.particle.ModParticles;
import com.realisticrain.sound.ModSounds;
import com.realisticrain.weather.ServerWeatherManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(RealisticRainMod.MOD_ID)
public class RealisticRainMod {
    public static final String MOD_ID = "realisticrain";
    public static final Logger LOGGER = LogUtils.getLogger();

    public RealisticRainMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModBlocks.register(modBus);
        ModParticles.register(modBus);
        ModSounds.register(modBus);

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, RainCommonConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, RainClientConfig.SPEC);

        modBus.addListener(this::onCommonSetup);

        MinecraftForge.EVENT_BUS.register(new ServerWeatherManager());
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);

        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientSetup.init(modBus));
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(RainNetwork::register);
        LOGGER.info("Realistic Rain initialized.");
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        RainCommand.register(event.getDispatcher());
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
