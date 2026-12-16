package com.realisticrain.client;

import com.realisticrain.config.RainClientConfig;
import com.realisticrain.weather.RainStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;

public final class ClientWeatherState {
    private static RainStage stage = RainStage.CLEAR;
    private static float targetIntensity = 0.0F;
    private static float targetWetness = 0.0F;
    private static float targetWindSpeed = 0.10F;
    private static float targetWindAngle = 0.65F;
    private static float targetRainbow = 0.0F;

    private static float intensity = 0.0F;
    private static float prevIntensity = 0.0F;
    private static float wetness = 0.0F;
    private static float prevWetness = 0.0F;
    private static float windSpeed = 0.10F;
    private static float prevWindSpeed = 0.10F;
    private static float windAngle = 0.65F;
    private static float gustFactor = 0.0F;
    private static float rainbow = 0.0F;

    // 0 in desert/cold dry biome, 1 in rain biome, smoothly smoothed
    private static float biomeRainFactor = 1.0F;
    private static Biome.Precipitation localPrecipitation = Biome.Precipitation.NONE;

    // Lightning illumination flash & subtle close-strike tremor
    private static float lightningFlash = 0.0F;
    private static float prevLightningFlash = 0.0F;
    private static float thunderShake = 0.0F;
    private static int delayedThunderTicks = -1;
    private static float delayedThunderVolume = 0.0F;

    // Smooth local player wetness (for dripping after stepping indoors)
    private static float playerWetness = 0.0F;
    private static boolean receivedServerSync = false;

    public static void applySync(RainStage newStage, float newIntensity, float newWetness,
                                 float newWindSpeed, float newWindAngle, float newRainbow,
                                 float flash, double lightningX, double lightningZ) {
        stage = newStage;
        targetIntensity = Mth.clamp(newIntensity, 0.0F, 1.0F);
        targetWetness = Mth.clamp(newWetness, 0.0F, 1.0F);
        targetWindSpeed = Mth.clamp(newWindSpeed, 0.0F, 2.5F);
        targetWindAngle = newWindAngle;
        targetRainbow = Mth.clamp(newRainbow, 0.0F, 1.0F);
        receivedServerSync = true;

        if (flash > 0.01F && RainClientConfig.ENABLE_LIGHTNING_FLASH.get()) {
            Minecraft mc = Minecraft.getInstance();
            double dist = 40.0;
            if (mc.player != null) {
                dist = Math.hypot(mc.player.getX() - lightningX, mc.player.getZ() - lightningZ);
            }
            float atten = Mth.clamp(1.0F - (float) (dist / 260.0), 0.25F, 1.0F);
            lightningFlash = Math.max(lightningFlash, flash * atten);

            // Schedule realistic speed-of-sound distant rumble for far strikes & subtle shake for close strikes
            if (dist < 48.0 && RainClientConfig.ENABLE_THUNDER_SHAKE.get()) {
                thunderShake = Math.max(thunderShake, (1.0F - (float) (dist / 48.0)) * 0.85F);
            } else if (dist > 65.0 && RainClientConfig.ENABLE_DISTANT_THUNDER.get()) {
                delayedThunderTicks = Mth.clamp((int) ((dist - 40.0) * 0.22), 10, 65);
                delayedThunderVolume = Mth.clamp(0.75F * atten, 0.18F, 0.65F);
            }
        }
    }

    public static void tick(ClientLevel level, Player player) {
        prevIntensity = intensity;
        prevWetness = wetness;
        prevWindSpeed = windSpeed;
        prevLightningFlash = lightningFlash;

        // Fallback if client joins a vanilla server without sync yet
        if (!receivedServerSync) {
            float vr = level.getRainLevel(1.0F);
            targetIntensity = vr * (level.isThundering() ? 1.0F : 0.68F);
            targetWetness = Math.max(targetWetness * 0.9985F, vr);
            targetWindSpeed = level.isThundering() ? 0.95F : (0.12F + vr * 0.42F);
            stage = RainStage.fromIntensity(targetIntensity, level.isThundering());
        }

        // Smooth organic interpolation
        intensity = Mth.lerp(0.06F, intensity, targetIntensity);
        wetness = Mth.lerp(0.04F, wetness, targetWetness);
        windSpeed = Mth.lerp(0.04F, windSpeed, targetWindSpeed);
        rainbow = Mth.lerp(0.03F, rainbow, targetRainbow);

        // Smooth circular angle lerp
        float diff = Mth.wrapDegrees((float) Math.toDegrees(targetWindAngle - windAngle)) * Mth.DEG_TO_RAD;
        windAngle += diff * 0.04F;

        // Multi-harmonic organic wind gusts (stronger in heavy rain & high altitude)
        double t = level.getGameTime() * 0.032;
        float altBoost = player.getY() > 85.0 ? Mth.clamp((float) ((player.getY() - 85.0) / 90.0) * 0.45F, 0.0F, 0.45F) : 0.0F;
        float wave = (float) (0.52 * Math.sin(t) + 0.30 * Math.sin(t * 2.17 + 1.3) + 0.18 * Math.sin(t * 4.03 + 2.7));
        float gustAmp = (0.18F + intensity * 0.55F + altBoost);
        gustFactor = Mth.clamp((wave * 0.5F + 0.5F) * gustAmp, 0.0F, 1.15F);

        // Sample local biome precipitation smoothly so walking across a desert/snow border fades gently
        BlockPos pos = player.blockPosition();
        Biome biome = level.getBiome(pos).value();
        localPrecipitation = biome.getPrecipitationAt(pos);
        float desiredBiome = (localPrecipitation == Biome.Precipitation.RAIN) ? 1.0F
            : (localPrecipitation == Biome.Precipitation.SNOW ? 0.0F : 0.0F);
        biomeRainFactor = Mth.lerp(0.05F, biomeRainFactor, desiredBiome);

        // Lightning double-flicker exponential decay
        if (lightningFlash > 0.002F) {
            lightningFlash *= 0.80F;
            if (lightningFlash < 0.002F) {
                lightningFlash = 0.0F;
            }
        }
        if (thunderShake > 0.002F) {
            thunderShake *= 0.84F;
            if (thunderShake < 0.002F) {
                thunderShake = 0.0F;
            }
        }
        if (delayedThunderTicks > 0) {
            delayedThunderTicks--;
        }

        // Track personal player wetness (so stepping inside makes the player drip for ~18 seconds)
        boolean inRain = player.isInWaterRainOrBubble() || (getEffectiveRainIntensity(1.0F) > 0.12F && ShelterAnalyzer.getExposure() > 0.65F && level.canSeeSky(pos.above()));
        if (inRain && !player.isUnderWater()) {
            playerWetness = Math.min(1.0F, playerWetness + 0.014F * Math.max(0.35F, intensity));
        } else if (playerWetness > 0.0F) {
            float dry = ShelterAnalyzer.isNearHeat() ? 0.0095F : 0.0026F;
            playerWetness = Math.max(0.0F, playerWetness - dry);
        }
    }

    public static void reset() {
        stage = RainStage.CLEAR;
        targetIntensity = intensity = prevIntensity = 0.0F;
        targetWetness = wetness = prevWetness = 0.0F;
        targetWindSpeed = windSpeed = prevWindSpeed = 0.10F;
        targetRainbow = rainbow = 0.0F;
        lightningFlash = prevLightningFlash = 0.0F;
        thunderShake = 0.0F;
        delayedThunderTicks = -1;
        playerWetness = 0.0F;
        biomeRainFactor = 1.0F;
        receivedServerSync = false;
    }

    public static RainStage getStage() { return stage; }
    public static float getIntensity(float pt) { return Mth.lerp(pt, prevIntensity, intensity); }
    public static float getEffectiveRainIntensity(float pt) { return getIntensity(pt) * biomeRainFactor; }
    public static float getWetness(float pt) { return Mth.lerp(pt, prevWetness, wetness) * Math.max(biomeRainFactor, 0.0F); }
    public static float getRawWetness(float pt) { return Mth.lerp(pt, prevWetness, wetness); }
    public static float getBiomeRainFactor() { return biomeRainFactor; }
    public static Biome.Precipitation getLocalPrecipitation() { return localPrecipitation; }
    public static float getRainbow() { return rainbow * biomeRainFactor; }
    public static float getPlayerWetness() { return playerWetness; }

    public static float getWindSpeed(float pt) {
        return Mth.lerp(pt, prevWindSpeed, windSpeed) * (0.72F + gustFactor * 0.68F);
    }

    public static float getWindX(float pt) {
        return Mth.cos(windAngle) * getWindSpeed(pt);
    }

    public static float getWindZ(float pt) {
        return Mth.sin(windAngle) * getWindSpeed(pt);
    }

    public static float getWindAngle() { return windAngle; }

    public static float getLightningFlash(float pt) {
        float base = Mth.lerp(pt, prevLightningFlash, lightningFlash);
        if (base <= 0.005F) return 0.0F;
        // Crisp secondary flicker around mid-decay
        float flicker = (base > 0.25F && base < 0.52F) ? 1.25F : 1.0F;
        return Mth.clamp(base * flicker, 0.0F, 1.0F);
    }

    public static float getThunderShake() { return thunderShake; }

    public static float consumeDelayedThunder() {
        if (delayedThunderTicks == 0) {
            delayedThunderTicks = -1;
            return delayedThunderVolume;
        }
        return 0.0F;
    }

    private ClientWeatherState() {}
}
