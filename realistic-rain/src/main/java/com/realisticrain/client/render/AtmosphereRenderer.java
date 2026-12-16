package com.realisticrain.client.render;

import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.client.ShelterAnalyzer;
import com.realisticrain.config.RainClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.ViewportEvent;

/**
 * Dynamic atmospheric rain fog and moody sky/horizon color grading,
 * including lingering post-rain evaporation haze and lightning sky flashes.
 */
public final class AtmosphereRenderer {
    public static void onRenderFog(ViewportEvent.RenderFog event) {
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

        float pt = (float) event.getPartialTick();
        float rain = ClientWeatherState.getEffectiveRainIntensity(pt);
        float wetness = ClientWeatherState.getWetness(pt);
        float postRainHaze = Math.max(0.0F, wetness - rain) * 0.42F;
        float fogDriver = Mth.clamp(Math.max(rain, postRainHaze), 0.0F, 1.0F);
        float strength = RainClientConfig.RAIN_FOG_STRENGTH.get().floatValue();
        if (fogDriver <= 0.02F || strength <= 0.01F) {
            return;
        }

        // Slightly softer haze deep indoors so cozy warm interiors stay clear
        float exposure = ShelterAnalyzer.getExposure();
        float amount = Mth.clamp(fogDriver * strength * (0.55F + 0.45F * exposure), 0.0F, 0.92F);

        float vanillaFar = event.getFarPlaneDistance();
        float vanillaNear = event.getNearPlaneDistance();

        // Keep fog atmospheric without ever blinding the player in gameplay
        float targetFar = Math.max(26.0F, Mth.lerp(amount, vanillaFar, Math.min(vanillaFar, 34.0F + (1.0F - rain) * 28.0F)));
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
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }

        float pt = (float) event.getPartialTick();
        float rain = ClientWeatherState.getEffectiveRainIntensity(pt);
        float wetness = ClientWeatherState.getWetness(pt);
        float flash = RainClientConfig.ENABLE_LIGHTNING_FLASH.get() ? ClientWeatherState.getLightningFlash(pt) : 0.0F;
        if (rain <= 0.02F && wetness <= 0.05F && flash <= 0.01F) {
            return;
        }

        float r = event.getRed();
        float g = event.getGreen();
        float b = event.getBlue();

        float sunY = Mth.cos(level.getSunAngle(pt));
        float day = Mth.clamp((sunY + 0.15F) / 0.45F, 0.0F, 1.0F);
        float twilight = Mth.clamp(1.0F - Math.abs(sunY) / 0.28F, 0.0F, 1.0F);

        // Overcast cool slate-blue during day, deep storm teal-charcoal in heavy storms/night
        float storminess = Mth.clamp((rain - 0.55F) / 0.45F, 0.0F, 1.0F);
        float targetR = Mth.lerp(day, 0.05F, Mth.lerp(storminess, 0.44F, 0.28F)) + twilight * 0.06F;
        float targetG = Mth.lerp(day, 0.07F, Mth.lerp(storminess, 0.50F, 0.34F)) + twilight * 0.03F;
        float targetB = Mth.lerp(day, 0.11F, Mth.lerp(storminess, 0.58F, 0.42F));

        float mix = Mth.clamp(rain * 0.58F + Math.max(0.0F, wetness - rain) * 0.16F, 0.0F, 0.72F);
        r = Mth.lerp(mix, r, targetR);
        g = Mth.lerp(mix, g, targetG);
        b = Mth.lerp(mix, b, targetB);

        // Warm subtle golden glow during sunny post-rain evaporation
        float postRainSun = Math.max(0.0F, wetness - rain) * day * 0.12F;
        r = Mth.clamp(r + postRainSun * 0.85F, 0.0F, 1.0F);
        g = Mth.clamp(g + postRainSun * 0.55F, 0.0F, 1.0F);

        // Dramatic electric white-blue sky flash on lightning
        if (flash > 0.01F) {
            float fm = Mth.clamp(flash * 0.68F * (0.25F + 0.75F * ShelterAnalyzer.getExposure()), 0.0F, 0.72F);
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
