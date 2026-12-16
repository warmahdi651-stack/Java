package com.realisticrain.client.render;

import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.client.ShelterAnalyzer;
import com.realisticrain.config.RainClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.ViewportEvent;

/**
 * Dynamic atmospheric rain/snow fog and moody sky/horizon color grading:
 * - Only modifies FOG_TERRAIN so the sky dome stays crisp.
 * - Scales smoothly to zero deep underground via ShelterAnalyzer.getSurfaceProximity().
 * - Preserves Blindness/Darkness effects, softens fog in golden sunshowers, and adds pale snowfall haze.
 */
public final class AtmosphereRenderer {
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) {
            return;
        }
        if (!RainClientConfig.ENABLE_RAIN_FOG.get()) {
            return;
        }
        if (event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Entity entity = event.getCamera().getEntity();
        if (level == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }
        if (entity instanceof LivingEntity living
            && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) {
            return;
        }

        float surface = ShelterAnalyzer.getSurfaceProximity();
        if (surface <= 0.04F) {
            return;
        }

        float pt = (float) event.getPartialTick();
        float rain = ClientWeatherState.getEffectiveRainIntensity(pt);
        boolean isSnow = ClientWeatherState.getLocalPrecipitation() == Biome.Precipitation.SNOW;
        float snowDriver = isSnow ? ClientWeatherState.getIntensity(pt) * 0.62F : 0.0F;
        float wetness = ClientWeatherState.getWetness(pt);
        float postRainHaze = Math.max(0.0F, wetness - rain) * 0.42F;
        float stageFogScale = ClientWeatherState.getStage().isSunshower() ? 0.35F : 1.0F;
        float fogDriver = Mth.clamp(Math.max(Math.max(rain * stageFogScale, snowDriver), postRainHaze), 0.0F, 1.0F);
        float strength = RainClientConfig.RAIN_FOG_STRENGTH.get().floatValue();
        if (fogDriver <= 0.02F || strength <= 0.01F) {
            return;
        }

        float exposure = ShelterAnalyzer.getExposure();
        float amount = Mth.clamp(fogDriver * strength * surface * (0.50F + 0.50F * exposure), 0.0F, 0.90F);
        if (amount <= 0.01F) {
            return;
        }

        float vanillaFar = event.getFarPlaneDistance();
        float vanillaNear = event.getNearPlaneDistance();

        float targetFar = Math.max(26.0F, Mth.lerp(amount, vanillaFar, Math.min(vanillaFar, 34.0F + (1.0F - fogDriver) * 28.0F)));
        float targetNear = Math.min(vanillaNear, targetFar * Mth.lerp(amount, 0.55F, 0.14F));

        event.setNearPlaneDistance(targetNear);
        event.setFarPlaneDistance(targetFar);
        event.setCanceled(true);
    }

    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        if (!RainClientConfig.ENABLE_RAIN_FOG.get()) {
            return;
        }
        if (event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        Entity entity = event.getCamera().getEntity();
        if (entity instanceof LivingEntity living
            && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }

        float surface = ShelterAnalyzer.getSurfaceProximity();
        if (surface <= 0.04F) {
            return;
        }

        float pt = (float) event.getPartialTick();
        float rain = ClientWeatherState.getEffectiveRainIntensity(pt);
        boolean isSnow = ClientWeatherState.getLocalPrecipitation() == Biome.Precipitation.SNOW;
        float snow = isSnow ? ClientWeatherState.getIntensity(pt) : 0.0F;
        float wetness = ClientWeatherState.getWetness(pt);
        float flash = RainClientConfig.ENABLE_LIGHTNING_FLASH.get() ? ClientWeatherState.getLightningFlash(pt) : 0.0F;
        if (rain <= 0.02F && snow <= 0.02F && wetness <= 0.05F && flash <= 0.01F) {
            return;
        }

        float r = event.getRed();
        float g = event.getGreen();
        float b = event.getBlue();

        float sunY = Mth.cos(level.getSunAngle(pt));
        float day = Mth.clamp((sunY + 0.15F) / 0.45F, 0.0F, 1.0F);
        float twilight = Mth.clamp(1.0F - Math.abs(sunY) / 0.28F, 0.0F, 1.0F);

        if (rain > 0.02F || wetness > 0.05F) {
            boolean sunshower = ClientWeatherState.getStage().isSunshower();
            float storminess = sunshower ? 0.0F : Mth.clamp((rain - 0.55F) / 0.45F, 0.0F, 1.0F);
            float targetR = Mth.lerp(day, 0.05F, Mth.lerp(storminess, sunshower ? 0.66F : 0.44F, 0.27F)) + twilight * 0.06F;
            float targetG = Mth.lerp(day, 0.07F, Mth.lerp(storminess, sunshower ? 0.68F : 0.50F, 0.33F)) + twilight * 0.03F;
            float targetB = Mth.lerp(day, 0.11F, Mth.lerp(storminess, sunshower ? 0.72F : 0.58F, 0.41F));

            float rainMix = sunshower ? rain * 0.24F : rain * 0.58F;
            float mix = Mth.clamp((rainMix + Math.max(0.0F, wetness - rain) * 0.16F) * surface, 0.0F, 0.72F);
            r = Mth.lerp(mix, r, targetR);
            g = Mth.lerp(mix, g, targetG);
            b = Mth.lerp(mix, b, targetB);
        }

        // Crisp misty pale blue-white tint in snowing biomes
        if (snow > 0.05F) {
            float sr = Mth.lerp(day, 0.10F, 0.72F);
            float sg = Mth.lerp(day, 0.13F, 0.78F);
            float sb = Mth.lerp(day, 0.19F, 0.86F);
            float smix = Mth.clamp(snow * 0.34F * surface, 0.0F, 0.42F);
            r = Mth.lerp(smix, r, sr);
            g = Mth.lerp(smix, g, sg);
            b = Mth.lerp(smix, b, sb);
        }

        // Warm subtle golden glow during sunny post-rain evaporation or sunshowers
        float golden = (Math.max(0.0F, wetness - rain) * 0.12F
            + (ClientWeatherState.getStage().isSunshower() ? rain * 0.18F : 0.0F)) * day * surface;
        r = Mth.clamp(r + golden * 0.85F, 0.0F, 1.0F);
        g = Mth.clamp(g + golden * 0.55F, 0.0F, 1.0F);

        // Electric white-blue flash on lightning (strictly attenuated by surface proximity so deep caves stay dark!)
        if (flash > 0.01F) {
            float fm = Mth.clamp(flash * 0.68F * surface * (0.20F + 0.80F * ShelterAnalyzer.getExposure()), 0.0F, 0.72F);
            r = Mth.lerp(fm, r, 0.86F);
            g = Mth.lerp(fm, g, 0.92F);
            b = Mth.lerp(fm, b, 1.00F);
        }

        event.setRed(r);
        event.setGreen(g);
        event.setBlue(b);
    }

    private AtmosphereRenderer() {}
}
