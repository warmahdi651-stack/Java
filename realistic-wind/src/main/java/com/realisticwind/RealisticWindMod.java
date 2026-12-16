package com.realisticwind;

import com.realisticwind.block.ModBlocks;
import com.realisticwind.client.ClientSetup;
import com.realisticwind.command.WindCommand;
import com.realisticwind.config.WindClientConfig;
import com.realisticwind.config.WindCommonConfig;
import com.realisticwind.item.ModItems;
import com.realisticwind.network.WindNetwork;
import com.realisticwind.particle.ModParticles;
import com.realisticwind.sound.ModSounds;
import com.realisticwind.weather.ServerWindManager;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * Realistic Wind — Standalone Minecraft 1.20.1 Forge mod by Warmahdi.
 */
@Mod(RealisticWindMod.MOD_ID)
public class RealisticWindMod {
    public static final String MOD_ID = "realisticwind";

    public RealisticWindMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModBlocks.BLOCKS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModSounds.SOUNDS.register(modBus);
        ModParticles.PARTICLES.register(modBus);

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, WindCommonConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, WindClientConfig.SPEC);

        modBus.addListener(this::onCommonSetup);
        modBus.addListener(this::onBuildCreativeTab);

        MinecraftForge.EVENT_BUS.register(new ServerWindManager());
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);

        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientSetup.register(modBus));
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(WindNetwork::register);
    }

    private void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS
            || event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(ModItems.WIND_CHIME);
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        WindCommand.register(event.getDispatcher());
    }
}
