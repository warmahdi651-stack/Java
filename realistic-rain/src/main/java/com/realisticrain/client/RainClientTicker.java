package com.realisticrain.client;

import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.client.render.ScreenDropletsRenderer;
import com.realisticrain.client.render.WetnessRenderer;
import com.realisticrain.client.sound.RainSoundEngine;
import com.realisticrain.config.RainClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public class RainClientTicker {
    private static ResourceKey<Level> lastDimension = null;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Player player = mc.player;
        if (level == null || player == null) {
            return;
        }
        if (mc.isPaused()) {
            return;
        }

        ResourceKey<Level> dim = level.dimension();
        if (lastDimension != dim) {
            lastDimension = dim;
            RainSoundEngine.stopAll();
            WetnessRenderer.clearCache();
            ScreenDropletsRenderer.clear();
            RainPuddleBlock.clearClientSplashCache();
            if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
                ClientWeatherState.reset();
                ShelterAnalyzer.reset();
            }
        }

        ShelterAnalyzer.tick(level, player);
        ClientWeatherState.tick(level, player);
        RainSoundEngine.tick(mc, level, player);
        RainParticleSpawner.tick(mc, level, player);
        ScreenDropletsRenderer.tick(mc, player);
    }

    @SubscribeEvent
    public void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!RainClientConfig.ENABLE_THUNDER_SHAKE.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        float pt = (float) event.getPartialTick();
        float shake = ClientWeatherState.getThunderShake(pt);
        if (shake <= 0.01F) {
            return;
        }
        float t = mc.level.getGameTime() + pt;
        float amp = shake * 1.45F * ShelterAnalyzer.getSurfaceProximity();
        event.setPitch(event.getPitch() + Mth.sin(t * 2.9F) * amp);
        event.setRoll(event.getRoll() + Mth.cos(t * 3.7F) * amp * 0.85F);
    }

    @SubscribeEvent
    public void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        lastDimension = null;
        RainSoundEngine.stopAll();
        ClientWeatherState.reset();
        ShelterAnalyzer.reset();
        ScreenDropletsRenderer.clear();
        WetnessRenderer.clearCache();
        RainPuddleBlock.clearClientSplashCache();
    }

    @SubscribeEvent
    public void onRespawn(ClientPlayerNetworkEvent.Clone event) {
        WetnessRenderer.clearCache();
        ScreenDropletsRenderer.clear();
        RainPuddleBlock.clearClientSplashCache();
    }
}
