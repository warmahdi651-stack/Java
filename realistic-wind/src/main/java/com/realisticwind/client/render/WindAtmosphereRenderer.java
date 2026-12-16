package com.realisticwind.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.realisticwind.RealisticWindMod;
import com.realisticwind.client.ClientWindState;
import com.realisticwind.client.WindShelterAnalyzer;
import com.realisticwind.config.WindClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Adds biome-matched golden dust haze in windy deserts, pale blizzard haze in windy snow biomes,
 * and a delicate soft wind vignette along the screen edges during fierce outdoor gusts.
 */
public class WindAtmosphereRenderer {
    private static final ResourceLocation VIGNETTE_TEX =
        new ResourceLocation(RealisticWindMod.MOD_ID, "textures/gui/wind_vignette.png");

    @SubscribeEvent
    public void onRenderFog(ViewportEvent.RenderFog event) {
        if (!WindClientConfig.ENABLE_SAND_AND_BLIZZARD.get()) return;
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN || event.getType() != FogType.NONE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimensionType().hasSkyLight() || mc.level.dimensionType().hasCeiling()) return;

        float pt = (float) event.getPartialTick();
        float spd = ClientWindState.getEffectiveSpeed(pt);
        if (spd < 0.62F) return;

        float surf = WindShelterAnalyzer.getSurfaceProximity();
        float hazard = Math.max(WindShelterAnalyzer.getSand(), WindShelterAnalyzer.getSnow());
        float factor = Mth.clamp((spd - 0.62F) / 1.10F, 0.0F, 1.0F) * hazard * surf;
        if (factor <= 0.02F) return;

        float far = event.getFarPlaneDistance();
        float targetFar = Mth.lerp(factor * 0.68F, far, Math.min(far, 28.0F));
        float targetNear = Math.min(event.getNearPlaneDistance(), targetFar * 0.14F);
        event.setNearPlaneDistance(targetNear);
        event.setFarPlaneDistance(targetFar);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (!WindClientConfig.ENABLE_SAND_AND_BLIZZARD.get()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimensionType().hasSkyLight() || mc.level.dimensionType().hasCeiling()) return;
        if (event.getCamera().getFluidInCamera() != FogType.NONE) return;

        float pt = (float) event.getPartialTick();
        float spd = ClientWindState.getEffectiveSpeed(pt);
        if (spd < 0.58F) return;

        float surf = WindShelterAnalyzer.getSurfaceProximity();
        float drive = Mth.clamp((spd - 0.58F) / 1.05F, 0.0F, 1.0F) * surf;
        float sand = WindShelterAnalyzer.getSand();
        float snow = WindShelterAnalyzer.getSnow();
        if (sand <= 0.12F && snow <= 0.12F) return;

        float day = Mth.clamp(mc.level.getSkyDarken(pt), 0.18F, 1.0F);
        if (sand >= snow) {
            float m = drive * sand * 0.58F;
            event.setRed(Mth.lerp(m, event.getRed(), 0.78F * day));
            event.setGreen(Mth.lerp(m, event.getGreen(), 0.64F * day));
            event.setBlue(Mth.lerp(m, event.getBlue(), 0.42F * day));
        } else {
            float m = drive * snow * 0.52F;
            event.setRed(Mth.lerp(m, event.getRed(), 0.84F * day));
            event.setGreen(Mth.lerp(m, event.getGreen(), 0.89F * day));
            event.setBlue(Mth.lerp(m, event.getBlue(), 0.96F * day));
        }
    }

    @SubscribeEvent
    public void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) return;
        if (!WindClientConfig.ENABLE_VIGNETTE.get()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) return;
        if (!mc.level.dimensionType().hasSkyLight() || mc.level.dimensionType().hasCeiling()) return;
        if (mc.gameRenderer.getMainCamera().getFluidInCamera() != FogType.NONE) return;

        float pt = event.getPartialTick();
        float spd = ClientWindState.getEffectiveSpeed(pt);
        float exp = WindShelterAnalyzer.getWindExposure();
        float alpha = Mth.clamp((spd - 0.92F) / 1.15F, 0.0F, 1.0F) * exp * 0.28F;
        if (alpha <= 0.01F) return;

        float sand = WindShelterAnalyzer.getSand();
        float r = Mth.lerp(sand, 0.88F, 0.92F);
        float g = Mth.lerp(sand, 0.94F, 0.78F);
        float b = Mth.lerp(sand, 1.00F, 0.54F);

        int w = event.getWindow().getGuiScaledWidth();
        int h = event.getWindow().getGuiScaledHeight();
        GuiGraphics gg = event.getGuiGraphics();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(r, g, b, alpha);
        gg.blit(VIGNETTE_TEX, 0, 0, 0, 0, w, h, w, h);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }
}
