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
    private static final int THUNDER_QUEUE_SIZE = 4;

    private static RainStage stage = RainStage.CLEAR;
    private static float targetIntensity = 0.0F;
    private static float targetWetness = 0.0F;
    private static float targetWindSpeed = 0.10F;
    private static float targetWindAngle = 0.65F;
    private static float targetRainbow = 0.0F;
    private static float targetCloudCover = 0.0F;
    private static float targetFlood = 0.0F;

    private static float intensity = 0.0F;
    private static float prevIntensity = 0.0F;
    private static float wetness = 0.0F;
    private static float prevWetness = 0.0F;
    private static float windSpeed = 0.10F;
    private static float prevWindSpeed = 0.10F;
    private static float windAngle = 0.65F;
    private static float prevWindAngle = 0.65F;
    private static float gustFactor = 0.0F;
    private static float prevGustFactor = 0.0F;
    private static float rainbow = 0.0F;
    private static float prevRainbow = 0.0F;
    private static float cloudCover = 0.0F;
    private static float prevCloudCover = 0.0F;
    private static float floodIntensity = 0.0F;
    private static float prevFloodIntensity = 0.0F;
    private static float floodAngle = 0.85F;

    private static float biomeRainFactor = 1.0F;
    private static float biomeSnowFactor = 0.0F;
    private static float biomeTemp = 0.6F;
    private static Biome.Precipitation localPrecipitation = Biome.Precipitation.NONE;

    // Ground lightning illumination, direction & close-strike tremor
    private static float lightningFlash = 0.0F;
    private static float prevLightningFlash = 0.0F;
    private static float lightningDirX = 0.707F;
    private static float lightningDirZ = 0.707F;
    private static float thunderShake = 0.0F;
    private static float prevThunderShake = 0.0F;
    private static final int[] THUNDER_DELAY = new int[THUNDER_QUEUE_SIZE];
    private static final float[] THUNDER_VOL = new float[THUNDER_QUEUE_SIZE];
    private static float pendingThunderCrack = 0.0F;

    static {
        for (int i = 0; i < THUNDER_QUEUE_SIZE; i++) {
            THUNDER_DELAY[i] = -1;
        }
    }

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
                                 float newFlood, float newFloodAngle,
                                 float flash, double lightningX, double lightningZ) {
        stage = newStage;
        targetIntensity = Mth.clamp(newIntensity, 0.0F, 1.0F);
        targetWetness = Mth.clamp(newWetness, 0.0F, 1.0F);
        targetWindSpeed = Mth.clamp(newWindSpeed, 0.0F, 2.5F);
        targetWindAngle = newWindAngle;
        targetRainbow = Mth.clamp(newRainbow, 0.0F, 1.0F);
        targetFlood = Mth.clamp(newFlood, 0.0F, 1.0F);
        floodAngle = newFloodAngle;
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
                int delay = Mth.clamp((int) ((dist - 40.0) * 0.22), 10, 68);
                float vol = Mth.clamp(0.78F * atten, 0.22F, 0.70F);
                enqueueDelayedThunder(delay, vol);
            }
        }
    }

    private static void enqueueDelayedThunder(int delay, float vol) {
        int replaceIdx = 0;
        float lowestVol = Float.MAX_VALUE;
        for (int i = 0; i < THUNDER_QUEUE_SIZE; i++) {
            if (THUNDER_DELAY[i] < 0) {
                THUNDER_DELAY[i] = delay;
                THUNDER_VOL[i] = vol;
                return;
            }
            if (THUNDER_VOL[i] < lowestVol) {
                lowestVol = THUNDER_VOL[i];
                replaceIdx = i;
            }
        }
        if (vol > lowestVol) {
            THUNDER_DELAY[replaceIdx] = delay;
            THUNDER_VOL[replaceIdx] = vol;
        }
    }

    public static void tick(ClientLevel level, Player player) {
        prevIntensity = intensity;
        prevWetness = wetness;
        prevWindSpeed = windSpeed;
        prevWindAngle = windAngle;
        prevGustFactor = gustFactor;
        prevLightningFlash = lightningFlash;
        prevCloudCover = cloudCover;
        prevSheetFlash = sheetFlash;
        prevRainbow = rainbow;
        prevThunderShake = thunderShake;
        prevFloodIntensity = floodIntensity;

        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            reset();
            return;
        }

        if (!receivedServerSync) {
            float vr = level.getRainLevel(1.0F);
            targetIntensity = vr * (level.isThundering() ? 1.0F : 0.68F);
            targetWetness = Math.max(targetWetness * 0.9985F, vr);
            targetWindSpeed = level.isThundering() ? 0.95F : (0.12F + vr * 0.42F);
            stage = RainStage.fromIntensity(targetIntensity, level.isThundering());
            targetCloudCover = stage.cloudCover * Math.max(vr, 0.25F);
            targetFlood = 0.0F;
        }

        intensity = Mth.lerp(0.06F, intensity, targetIntensity);
        wetness = Mth.lerp(0.04F, wetness, targetWetness);
        windSpeed = Mth.lerp(0.04F, windSpeed, targetWindSpeed);
        cloudCover = Mth.lerp(0.025F, cloudCover, targetCloudCover);
        floodIntensity = Mth.lerp(0.03F, floodIntensity, targetFlood);
        rainbow = Mth.lerp(targetRainbow > rainbow ? 0.018F : 0.025F, rainbow, targetRainbow);

        float diff = Mth.wrapDegrees((float) Math.toDegrees(targetWindAngle - windAngle)) * Mth.DEG_TO_RAD;
        windAngle += diff * 0.04F;

        double t = level.getGameTime() * 0.032;
        float altBoost = player.getY() > 85.0 ? Mth.clamp((float) ((player.getY() - 85.0) / 90.0) * 0.45F, 0.0F, 0.45F) : 0.0F;
        float wave = (float) (0.52 * Math.sin(t) + 0.30 * Math.sin(t * 2.17 + 1.3) + 0.18 * Math.sin(t * 4.03 + 2.7));
        float gustAmp = 0.18F + intensity * 0.58F + altBoost;
        gustFactor = Mth.clamp((wave * 0.5F + 0.5F) * gustAmp, 0.0F, 1.20F);

        BlockPos pos = player.blockPosition();
        Biome biome = level.getBiome(pos).value();
        localPrecipitation = biome.getPrecipitationAt(pos);
        biomeTemp = biome.getBaseTemperature();
        biomeRainFactor = Mth.lerp(0.05F, biomeRainFactor, localPrecipitation == Biome.Precipitation.RAIN ? 1.0F : 0.0F);
        biomeSnowFactor = Mth.lerp(0.05F, biomeSnowFactor, localPrecipitation == Biome.Precipitation.SNOW ? 1.0F : 0.0F);

        if (lightningFlash > 0.002F) {
            lightningFlash *= 0.80F;
            if (lightningFlash < 0.002F) lightningFlash = 0.0F;
        }
        if (thunderShake > 0.002F) {
            thunderShake *= 0.84F;
            if (thunderShake < 0.002F) thunderShake = 0.0F;
        }
        for (int i = 0; i < THUNDER_QUEUE_SIZE; i++) {
            if (THUNDER_DELAY[i] > 0) {
                THUNDER_DELAY[i]--;
            }
        }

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
        gustFactor = prevGustFactor = 0.0F;
        targetCloudCover = cloudCover = prevCloudCover = 0.0F;
        targetFlood = floodIntensity = prevFloodIntensity = 0.0F;
        targetRainbow = rainbow = prevRainbow = 0.0F;
        lightningFlash = prevLightningFlash = 0.0F;
        sheetFlash = prevSheetFlash = 0.0F;
        thunderShake = prevThunderShake = 0.0F;
        for (int i = 0; i < THUNDER_QUEUE_SIZE; i++) {
            THUNDER_DELAY[i] = -1;
            THUNDER_VOL[i] = 0.0F;
        }
        pendingThunderCrack = 0.0F;
        playerWetness = 0.0F;
        biomeRainFactor = 1.0F;
        biomeSnowFactor = 0.0F;
        receivedServerSync = false;
    }

    public static RainStage getStage() { return stage; }
    public static float getIntensity(float pt) { return Mth.lerp(pt, prevIntensity, intensity); }
    public static float getEffectiveRainIntensity(float pt) { return getIntensity(pt) * biomeRainFactor; }
    public static float getEffectiveSnowIntensity(float pt) { return getIntensity(pt) * biomeSnowFactor; }
    public static float getBiomePrecipFactor() { return Mth.clamp(biomeRainFactor + biomeSnowFactor, 0.0F, 1.0F); }
    public static float getWetness(float pt) { return Mth.lerp(pt, prevWetness, wetness) * biomeRainFactor; }
    public static float getRawWetness(float pt) { return Mth.lerp(pt, prevWetness, wetness); }
    public static float getCloudCover(float pt) { return Mth.lerp(pt, prevCloudCover, cloudCover); }
    public static float getFloodIntensity(float pt) { return Mth.lerp(pt, prevFloodIntensity, floodIntensity); }
    public static float getFloodAngle() { return floodAngle; }
    public static float getBiomeRainFactor() { return biomeRainFactor; }
    public static float getBiomeTemperature() { return biomeTemp; }
    public static Biome.Precipitation getLocalPrecipitation() { return localPrecipitation; }
    public static float getRainbow() { return rainbow * Math.max(biomeRainFactor, 0.25F); }
    public static float getRainbow(float pt) { return Mth.lerp(pt, prevRainbow, rainbow) * Math.max(biomeRainFactor, 0.25F); }
    public static float getPlayerWetness() { return playerWetness; }

    public static float getWindSpeed(float pt) {
        float g = Mth.lerp(pt, prevGustFactor, gustFactor);
        return Mth.lerp(pt, prevWindSpeed, windSpeed) * (0.72F + g * 0.70F);
    }

    public static float getWindAngle(float pt) {
        float d = Mth.wrapDegrees((float) Math.toDegrees(windAngle - prevWindAngle)) * Mth.DEG_TO_RAD;
        return prevWindAngle + d * pt;
    }

    public static float getWindAngle() { return windAngle; }
    public static float getWindX(float pt) { return Mth.cos(getWindAngle(pt)) * getWindSpeed(pt); }
    public static float getWindZ(float pt) { return Mth.sin(getWindAngle(pt)) * getWindSpeed(pt); }

    public static float getLightningFlash(float pt) {
        float base = Mth.lerp(pt, prevLightningFlash, lightningFlash);
        if (base <= 0.005F) return 0.0F;
        // Smooth secondary restrike pulse around base=0.39 (no discontinuous pop)
        float dist = (base - 0.39F) / 0.11F;
        float restrike = 0.26F * (float) Math.exp(-dist * dist);
        return Mth.clamp(base + restrike * base, 0.0F, 1.0F);
    }

    public static float getLightningDirX() { return lightningDirX; }
    public static float getLightningDirZ() { return lightningDirZ; }

    public static float getSheetFlash(float pt) {
        float base = Mth.lerp(pt, prevSheetFlash, sheetFlash);
        if (base <= 0.005F) return 0.0F;
        float dist = (base - 0.34F) / 0.10F;
        float restrike = 0.22F * (float) Math.exp(-dist * dist);
        return Mth.clamp(base + restrike * base, 0.0F, 1.0F);
    }

    public static float getSheetDirX() { return sheetDirX; }
    public static float getSheetDirZ() { return sheetDirZ; }

    public static float getThunderShake(float pt) { return Mth.lerp(pt, prevThunderShake, thunderShake); }
    public static float getThunderShake() { return thunderShake; }

    public static float consumeDelayedThunder() {
        for (int i = 0; i < THUNDER_QUEUE_SIZE; i++) {
            if (THUNDER_DELAY[i] == 0) {
                THUNDER_DELAY[i] = -1;
                float v = THUNDER_VOL[i];
                THUNDER_VOL[i] = 0.0F;
                return v;
            }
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
