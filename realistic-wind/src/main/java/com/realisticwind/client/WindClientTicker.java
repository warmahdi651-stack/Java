package com.realisticwind.client;

import com.realisticwind.client.render.WindStreakRenderer;
import com.realisticwind.client.sound.WindSoundEngine;
import com.realisticwind.config.WindClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public class WindClientTicker {

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;

        ClientLevel level = mc.level;
        Player player = mc.player;
        if (level == null || player == null) {
            WindSoundEngine.stopAll();
            return;
        }

        ClientWindState.tick(level, player);
        WindShelterAnalyzer.tick(level, player);
        WindSoundEngine.tick(mc, level, player);
        WindParticleSpawner.tick(level, player);
    }

    @SubscribeEvent
    public void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!WindClientConfig.ENABLE_CAMERA_SWAY.get()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        if (!mc.level.dimensionType().hasSkyLight() || mc.level.dimensionType().hasCeiling()) return;

        float pt = (float) event.getPartialTick();
        float spd = ClientWindState.getEffectiveSpeed(pt);
        float exp = WindShelterAnalyzer.getWindExposure();
        float strength = Mth.clamp((spd - 0.85F) / 1.20F, 0.0F, 1.0F) * exp;
        if (strength <= 0.015F) return;

        float t = mc.level.getGameTime() + pt;
        float roll = (Mth.sin(t * 0.28F) * 0.65F + Mth.sin(t * 0.63F + 1.4F) * 0.35F) * strength * 0.95F;
        event.setRoll(event.getRoll() + roll);
    }

    @SubscribeEvent
    public void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("windhud").executes(ctx -> {
            boolean next = !WindClientConfig.ENABLE_HUD.get();
            WindClientConfig.ENABLE_HUD.set(next);
            WindClientConfig.SPEC.save();
            ctx.getSource().sendSuccess(() -> Component.translatable(
                "realisticwind.command.hud_toggled",
                Component.translatable(next ? "realisticwind.config.on" : "realisticwind.config.off")), false);
            return 1;
        }));
    }

    @SubscribeEvent
    public void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientWindState.reset();
        WindShelterAnalyzer.reset();
        WindSoundEngine.stopAll();
        WindStreakRenderer.clear();
    }
}
