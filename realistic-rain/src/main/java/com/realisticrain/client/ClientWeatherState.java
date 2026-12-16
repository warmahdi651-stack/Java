package com.realisticrain.client;

import com.realisticrain.config.RainClientConfig;
import com.realisticrain.weather.PuddleManager;
import com.realisticrain.weather.RainStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;

public final class ClientWeatherState {
    private static RainStage stage = RainStage.CLEAR;
    private static float targetIntensity = 0.0F;
    private static float targetWetness = 0.0F;
    private static float targetWindSpeed = 0.10F;
    private static float targetWindAngle = 0.65F;
    private static float targetRainbow = 0.0F;
    private static float targetCloudCover = 0.0F;

    private static float intensity = 0.0F;
    private static float prevIntensity = 0.0F;
    private static float wetness = 0.0F;
    private static float prevWetness = 0.0F;
    private static float windSpeed = 0.10F;
    private static float prevWindSpeed = 0.10F;
    private static float windAngle = 0.65F;
    private static float gustFactor = 0.0F;
    private static float rainbow = 0.0F;
    private static float cloudCover = 0.0F;
    private static float prevCloudCover = 0.0F;

    private static float biomeRainFactor = 1.0F;
    private static float biomeTemp = 0.6F;
    private static Biome.Precipitation localPrecipitation = Biome.Precipitation.NONE;

    // Ground lightning illumination, direction & close-strike tremor
    private static float lightningFlash = 0.0F;
    private static float prevLightningFlash = 0.0F;
    private static float lightningDirX = 0.707F;
    private static float lightningDirZ = 0.707F;
    private static float thunderShake = 0.0F;
    private static int delayedThunderTicks = -1;
    private static float delayedThunderVolume = 0.0F;
    private static float pendingThunderCrack = 0.0F;

    // Subtle intra-cloud sheet lightning glow pulsing inside overhead storm clouds
    private static float sheetFlash = 0.0F;
    private static float prevSheetFlash = 0.0F;
    private static float sheetDirX = 1.0F;
    private static float sheetDirZ = 0.0F;
    private static int sheetCooldown = 90;

    // Local player wetness (for dripping after stepping indoors)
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
        targetCloudCover = newStage.isRaining()
            ? Math.max(newStage.cloudCover, targetIntensity * (newStage.isSunshower() ? 0.35F : 1.0F))
            : targetWetness * 0.25F;
        receivedServerSync = true;

        if (flash > 0.01F && RainClientConfig.ENABLE_LIGHTNING_FLASH.get()) {
            Minecraft mc = Minecraft.getInstance();
            double dist = 40.0;
            if (mc.player != null) {
                double dx = lightningX - mc.player.getX();
                double dz = lightningZ - mc.player.getZ();
                dist = Math.hypot(dx, dz);
                if (dist > 1.0) {
                    lightningDirX = (float) (dx / dist);
                    lightningDirZ = (float) (dz / dist);
                }
            }
            float atten = Mth.clamp(1.0F - (float) (dist / 260.0), 0.25F, 1.0F);
            lightningFlash = Math.max(lightningFlash, flash * atten);

            if (dist < 46.0) {
                if (RainClientConfig.ENABLE_THUNDER_SHAKE.get()) {
                    thunderShake = Math.max(thunderShake, (1.0F - (float) (dist / 46.0)) * 0.90F);
                }
                if (dist < 38.0 && RainClientConfig.ENABLE_DISTANT_THUNDER.get()) {
                    pendingThunderCrack = Math.max(pendingThunderCrack, (1.0F - (float) (dist / 42.0)) * 0.72F);
                }
            } else if (dist > 60.0 && RainClientConfig.ENABLE_DISTANT_THUNDER.get()) {
                delayedThunderTicks = Mth.clamp((int) ((dist - 40.0) * 0.22), 10, 68);
                delayedThunderVolume = Mth.clamp(0.75F * atten, 0.18F, 0.65F);
            }
        }
    }

    public static void tick(ClientLevel level, Player player) {
        prevIntensity = intensity;
        prevWetness = wetness;
        prevWindSpeed = windSpeed;
        prevLightningFlash = lightningFlash;
        prevCloudCover = cloudCover;
        prevSheetFlash = sheetFlash;

        // Immediately silence & clear in dimensions without open sky (Nether, End, ceiling mods)
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            reset();
            return;
        }

        // Fallback if client joins a vanilla server without server sync
        if (!receivedServerSync) {
            float vr = level.getRainLevel(1.0F);
            targetIntensity = vr * (level.isThundering() ? 1.0F : 0.68F);
            targetWetness = Math.max(targetWetness * 0.9985F, vr);
            targetWindSpeed = level.isThundering() ? 0.95F : (0.12F + vr * 0.42F);
            stage = RainStage.fromIntensity(targetIntensity, level.isThundering());
            targetCloudCover = stage.cloudCover * Math.max(vr, 0.25F);
        }

        // Smooth organic interpolation (slower bloom on rainbow for cinematic reveal)
        intensity = Mth.lerp(0.06F, intensity, targetIntensity);
        wetness = Mth.lerp(0.04F, wetness, targetWetness);
        windSpeed = Mth.lerp(0.04F, windSpeed, targetWindSpeed);
        cloudCover = Mth.lerp(0.025F, cloudCover, targetCloudCover);
        rainbow = Mth.lerp(targetRainbow > rainbow ? 0.018F : 0.025F, rainbow, targetRainbow);

        float diff = Mth.wrapDegrees((float) Math.toDegrees(targetWindAngle - windAngle)) * Mth.DEG_TO_RAD;
        windAngle += diff * 0.04F;

        // Multi-harmonic organic wind gusts (stronger in heavy rain & high altitude)
        double t = level.getGameTime() * 0.032;
        float altBoost = player.getY() > 85.0 ? Mth.clamp((float) ((player.getY() - 85.0) / 90.0) * 0.45F, 0.0F, 0.45F) : 0.0F;
        float wave = (float) (0.52 * Math.sin(t) + 0.30 * Math.sin(t * 2.17 + 1.3) + 0.18 * Math.sin(t * 4.03 + 2.7));
        float gustAmp = 0.18F + intensity * 0.58F + altBoost;
        gustFactor = Mth.clamp((wave * 0.5F + 0.5F) * gustAmp, 0.0F, 1.20F);

        BlockPos pos = player.blockPosition();
        Biome biome = level.getBiome(pos).value();
        localPrecipitation = biome.getPrecipitationAt(pos);
        biomeTemp = biome.getBaseTemperature();
        float desiredBiome = (localPrecipitation == Biome.Precipitation.RAIN) ? 1.0F : 0.0F;
        biomeRainFactor = Mth.lerp(0.05F, biomeRainFactor, desiredBiome);

        // Ground lightning decay
        if (lightningFlash > 0.002F) {
            lightningFlash *= 0.80F;
            if (lightningFlash < 0.002F) lightningFlash = 0.0F;
        }
        if (thunderShake > 0.002F) {
            thunderShake *= 0.84F;
            if (thunderShake < 0.002F) thunderShake = 0.0F;
        }
        if (delayedThunderTicks > 0) {
            delayedThunderTicks--;
        }

        // Intra-cloud sheet lightning pulses during heavy rain & storms
        if (sheetFlash > 0.002F) {
            sheetFlash *= 0.78F;
            if (sheetFlash < 0.002F) sheetFlash = 0.0F;
        }
        if (RainClientConfig.ENABLE_SHEET_LIGHTNING.get() && intensity >= 0.74F && !stage.isSunshower()) {
            if (--sheetCooldown <= 0) {
                RandomSource rand = level.random;
                float stormBoost = stage.isStormy() ? 0.55F : 1.0F;
                sheetCooldown = (int) ((55 + rand.nextInt(140)) * stormBoost);
                double ang = rand.nextDouble() * Math.PI * 2.0;
                sheetDirX = (float) Math.cos(ang);
                sheetDirZ = (float) Math.sin(ang);
                sheetFlash = (stage.isStormy() ? 0.55F : 0.30F) + rand.nextFloat() * 0.42F;
            }
        }

        // Personal player wetness (uses heightmap so glass roofs properly keep the player dry!)
        boolean exposed = PuddleManager.isExposedToRain(level, pos.above());
        if (player.isInWater()) {
            playerWetness = player.isUnderWater() ? 1.0F : Math.min(1.0F, playerWetness + 0.08F);
        } else if (getEffectiveRainIntensity(1.0F) > 0.12F && exposed) {
            playerWetness = Math.min(1.0F, playerWetness + 0.015F * Math.max(0.35F, intensity));
        } else if (playerWetness > 0.0F) {
            float dry = ShelterAnalyzer.isNearHeat() ? 0.0105F : 0.0026F;
            playerWetness = Math.max(0.0F, playerWetness - dry);
        }
    }

    public static void reset() {
        stage = RainStage.CLEAR;
        targetIntensity = intensity = prevIntensity = 0.0F;
        targetWetness = wetness = prevWetness = 0.0F;
        targetWindSpeed = windSpeed = prevWindSpeed = 0.10F;
        targetCloudCover = cloudCover = prevCloudCover = 0.0F;
        targetRainbow = rainbow = 0.0F;
        lightningFlash = prevLightningFlash = 0.0F;
        sheetFlash = prevSheetFlash = 0.0F;
        thunderShake = 0.0F;
        delayedThunderTicks = -1;
        pendingThunderCrack = 0.0F;
        playerWetness = 0.0F;
        biomeRainFactor = 1.0F;
        receivedServerSync = false;
    }

    public static RainStage getStage() { return stage; }
    public static float getIntensity(float pt) { return Mth.lerp(pt, prevIntensity, intensity); }
    public static float getEffectiveRainIntensity(float pt) { return getIntensity(pt) * biomeRainFactor; }
    public static float getWetness(float pt) { return Mth.lerp(pt, prevWetness, wetness) * biomeRainFactor; }
    public static float getRawWetness(float pt) { return Mth.lerp(pt, prevWetness, wetness); }
    public static float getCloudCover(float pt) { return Mth.lerp(pt, prevCloudCover, cloudCover); }
    public static float getBiomeRainFactor() { return biomeRainFactor; }
    public static float getBiomeTemperature() { return biomeTemp; }
    public static Biome.Precipitation getLocalPrecipitation() { return localPrecipitation; }
    public static float getRainbow() { return rainbow * Math.max(biomeRainFactor, 0.25F); }
    public static float getPlayerWetness() { return playerWetness; }

    public static float getWindSpeed(float pt) {
        return Mth.lerp(pt, prevWindSpeed, windSpeed) * (0.72F + gustFactor * 0.70F);
    }

    public static float getWindX(float pt) { return Mth.cos(windAngle) * getWindSpeed(pt); }
    public static float getWindZ(float pt) { return Mth.sin(windAngle) * getWindSpeed(pt); }
    public static float getWindAngle() { return windAngle; }

    public static float getLightningFlash(float pt) {
        float base = Mth.lerp(pt, prevLightningFlash, lightningFlash);
        if (base <= 0.005F) return 0.0F;
        float flicker = (base > 0.26F && base < 0.52F) ? 1.28F : 1.0F;
        return Mth.clamp(base * flicker, 0.0F, 1.0F);
    }

    public static float getLightningDirX() { return lightningDirX; }
    public static float getLightningDirZ() { return lightningDirZ; }

    public static float getSheetFlash(float pt) {
        float base = Mth.lerp(pt, prevSheetFlash, sheetFlash);
        if (base <= 0.005F) return 0.0F;
        float flicker = (base > 0.22F && base < 0.44F) ? 1.25F : 1.0F;
        return Mth.clamp(base * flicker, 0.0F, 1.0F);
    }

    public static float getSheetDirX() { return sheetDirX; }
    public static float getSheetDirZ() { return sheetDirZ; }

    public static float getThunderShake() { return thunderShake; }

    public static float consumeDelayedThunder() {
        if (delayedThunderTicks == 0) {
            delayedThunderTicks = -1;
            return delayedThunderVolume;
        }
        return 0.0F;
    }

    public static float consumeThunderCrack() {
        float v = pendingThunderCrack;
        pendingThunderCrack = 0.0F;
        return v;
    }

    private ClientWeatherState() {}
}
