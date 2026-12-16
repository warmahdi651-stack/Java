package com.realisticrain.client.sound;

import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.client.ShelterAnalyzer;
import com.realisticrain.config.RainClientConfig;
import com.realisticrain.sound.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import java.util.EnumMap;
import java.util.Map;

/**
 * Multi-layer acoustic rain audio mixer:
 * - Crossfades drizzle, steady rain, and heavy downpour smoothly by live intensity.
 * - Crossfades outdoor clarity into cozy muffled indoor ambiance based on ShelterAnalyzer exposure.
 * - Adds roof-material-specific patter (wood, metal, glass, leaves, stone) when standing under a roof.
 * - Modulates storm wind volume & pitch with live gusts and plays delayed/ambient distant thunder.
 */
public final class RainSoundEngine {
    private static FadingRainSound drizzle;
    private static FadingRainSound steady;
    private static FadingRainSound heavy;
    private static FadingRainSound wind;
    private static FadingRainSound muffled;
    private static final Map<ShelterAnalyzer.RoofMaterial, FadingRainSound> ROOF_SOUNDS =
        new EnumMap<>(ShelterAnalyzer.RoofMaterial.class);

    private static int ambientThunderCooldown = 260;

    public static void tick(Minecraft mc, ClientLevel level, Player player) {
        SoundManager sm = mc.getSoundManager();
        if (!RainClientConfig.ENABLE_CUSTOM_AUDIO.get() || player.isUnderWater() || mc.isPaused()) {
            silenceAll();
            return;
        }

        float master = Mth.clamp(RainClientConfig.AUDIO_VOLUME_MULTIPLIER.get().floatValue(), 0.0F, 2.0F);
        if (master <= 0.01F) {
            silenceAll();
            return;
        }

        float rain = ClientWeatherState.getEffectiveRainIntensity(1.0F);
        float exposure = ShelterAnalyzer.getExposure();
        float indoor = 1.0F - exposure;
        float windSpd = ClientWeatherState.getWindSpeed(1.0F);

        // 1. Outdoor intensity-crossfaded layers (smooth triangular/overlapping curves)
        float wDrizzle = rain <= 0.02F ? 0.0F : Mth.clamp(rain / 0.30F, 0.0F, 1.0F) * (1.0F - Mth.clamp((rain - 0.35F) / 0.40F, 0.0F, 1.0F));
        float wSteady = Mth.clamp((rain - 0.20F) / 0.35F, 0.0F, 1.0F) * (1.0F - Mth.clamp((rain - 0.72F) / 0.32F, 0.0F, 0.55F));
        float wHeavy = Mth.clamp((rain - 0.58F) / 0.38F, 0.0F, 1.0F);

        float outdoorScale = (0.14F + 0.86F * exposure) * master;
        drizzle = updateLayer(sm, drizzle, ModSounds.RAIN_DRIZZLE.get(), wDrizzle * 0.42F * outdoorScale, 0.96F + rain * 0.10F);
        steady = updateLayer(sm, steady, ModSounds.RAIN_STEADY.get(), wSteady * 0.56F * outdoorScale, 0.94F + rain * 0.12F);
        heavy = updateLayer(sm, heavy, ModSounds.RAIN_HEAVY.get(), wHeavy * 0.68F * outdoorScale, 0.92F + rain * 0.14F);

        // 2. Cozy muffled indoor rain layer
        float muffledVol = rain * indoor * (0.25F + 0.75F * Mth.clamp(rain * 1.25F, 0.0F, 1.0F)) * 0.48F * master;
        // Fade muffled sound out deep underground (no sky nearby)
        if (ShelterAnalyzer.getRoofStrength() <= 0.01F && exposure < 0.08F) {
            muffledVol *= exposure * 8.0F;
        }
        muffled = updateLayer(sm, muffled, ModSounds.RAIN_MUFFLED.get(), muffledVol, 0.95F + rain * 0.06F);

        // 3. Dynamic gusting storm wind (active in heavy rain, snow, or high wind!)
        float windAudible = Mth.clamp((windSpd - 0.28F) / 0.78F, 0.0F, 1.0F)
            * (0.28F + 0.72F * exposure)
            * Math.max(rain, ClientWeatherState.getIntensity(1.0F) * 0.75F);
        wind = updateLayer(sm, wind, ModSounds.RAIN_WIND.get(), windAudible * 0.48F * master, 0.80F + windSpd * 0.32F);

        // 4. Material-specific roof patter layer (wood, metal, glass, leaves, stone)
        ShelterAnalyzer.RoofMaterial activeRoof = RainClientConfig.ENABLE_ROOF_AUDIO.get()
            ? ShelterAnalyzer.getRoofMaterial()
            : ShelterAnalyzer.RoofMaterial.NONE;
        float roofStr = ShelterAnalyzer.getRoofStrength();

        for (ShelterAnalyzer.RoofMaterial mat : ShelterAnalyzer.RoofMaterial.values()) {
            if (mat == ShelterAnalyzer.RoofMaterial.NONE) continue;
            float vol = 0.0F;
            if (mat == activeRoof && rain > 0.04F && roofStr > 0.05F) {
                float matGain = switch (mat) {
                    case METAL -> 0.56F;
                    case WOOD -> 0.50F;
                    case GLASS -> 0.44F;
                    case LEAVES -> 0.46F;
                    case STONE -> 0.34F;
                    default -> 0.0F;
                };
                vol = rain * roofStr * matGain * master;
            }
            float pitch = 0.93F + rain * 0.14F;
            FadingRainSound inst = updateLayer(sm, ROOF_SOUNDS.get(mat), roofSoundFor(mat), vol, pitch);
            ROOF_SOUNDS.put(mat, inst);
        }

        // 5. Delayed distant thunder from far lightning strikes & occasional storm ambiance
        if (RainClientConfig.ENABLE_DISTANT_THUNDER.get()) {
            float delayed = ClientWeatherState.consumeDelayedThunder();
            if (delayed > 0.01F) {
                playDistantThunder(level, player, delayed * master);
            } else if (rain >= 0.72F && (level.isThundering() || rain >= 0.86F)) {
                if (--ambientThunderCooldown <= 0) {
                    ambientThunderCooldown = 280 + level.random.nextInt(460);
                    float vol = Mth.clamp((rain - 0.55F) * 0.85F, 0.18F, 0.48F) * master;
                    playDistantThunder(level, player, vol);
                }
            }
        }
    }

    private static void playDistantThunder(ClientLevel level, Player player, float volume) {
        double ang = level.random.nextDouble() * Math.PI * 2.0;
        double dist = 18.0;
        level.playLocalSound(
            player.getX() + Math.cos(ang) * dist,
            player.getY() + 14.0,
            player.getZ() + Math.sin(ang) * dist,
            ModSounds.THUNDER_DISTANT.get(),
            SoundSource.WEATHER,
            Mth.clamp(volume, 0.05F, 0.9F),
            0.82F + level.random.nextFloat() * 0.26F,
            false
        );
    }

    private static FadingRainSound updateLayer(SoundManager sm, FadingRainSound current,
                                               SoundEvent event, float targetVol, float pitch) {
        targetVol = Mth.clamp(targetVol, 0.0F, 1.0F);
        if (targetVol <= 0.005F) {
            if (current != null) {
                current.setTarget(0.0F, pitch);
                if (current.isStopped()) {
                    return null;
                }
            }
            return current;
        }
        if (current == null || current.isStopped() || !sm.isActive(current)) {
            current = new FadingRainSound(event, SoundSource.WEATHER);
            current.setTarget(targetVol, pitch);
            sm.play(current);
        } else {
            current.setTarget(targetVol, pitch);
        }
        return current;
    }

    private static SoundEvent roofSoundFor(ShelterAnalyzer.RoofMaterial mat) {
        return switch (mat) {
            case WOOD -> ModSounds.RAIN_ROOF_WOOD.get();
            case METAL -> ModSounds.RAIN_ROOF_METAL.get();
            case GLASS -> ModSounds.RAIN_ROOF_GLASS.get();
            case LEAVES -> ModSounds.RAIN_ROOF_LEAVES.get();
            case STONE, NONE -> ModSounds.RAIN_ROOF_STONE.get();
        };
    }

    private static void silenceAll() {
        if (drizzle != null) drizzle.setTarget(0.0F, 1.0F);
        if (steady != null) steady.setTarget(0.0F, 1.0F);
        if (heavy != null) heavy.setTarget(0.0F, 1.0F);
        if (wind != null) wind.setTarget(0.0F, 1.0F);
        if (muffled != null) muffled.setTarget(0.0F, 1.0F);
        for (FadingRainSound s : ROOF_SOUNDS.values()) {
            if (s != null) s.setTarget(0.0F, 1.0F);
        }
    }

    public static void stopAll() {
        stopOne(drizzle); drizzle = null;
        stopOne(steady); steady = null;
        stopOne(heavy); heavy = null;
        stopOne(wind); wind = null;
        stopOne(muffled); muffled = null;
        for (FadingRainSound s : ROOF_SOUNDS.values()) {
            stopOne(s);
        }
        ROOF_SOUNDS.clear();
        ambientThunderCooldown = 260;
    }

    private static void stopOne(FadingRainSound s) {
        if (s != null) {
            s.forceStop();
        }
    }

    private RainSoundEngine() {}
}
