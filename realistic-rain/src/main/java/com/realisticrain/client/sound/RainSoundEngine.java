package com.realisticrain.client.sound;

import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.client.ShelterAnalyzer;
import com.realisticrain.config.RainClientConfig;
import com.realisticrain.config.RainCommonConfig;
import com.realisticrain.sound.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.fml.ModList;

import java.util.EnumMap;
import java.util.Map;

/**
 * Multi-layer acoustic rain audio mixer:
 * - Crossfades drizzle, steady rain, and heavy downpour smoothly by live intensity.
 * - Crossfades outdoor clarity into cozy muffled indoor ambiance, dropping cleanly to silence deep underground.
 * - Adds 6 roof-material patter layers (wood, metal, glass, leaves, wool/tent, stone).
 * - Adds wind-swept forest leaf rustling, gusting storm wind, sharp close thunder cracks, and delayed distant rumble.
 */
public final class RainSoundEngine {
    private static FadingRainSound drizzle;
    private static FadingRainSound steady;
    private static FadingRainSound heavy;
    private static FadingRainSound wind;
    private static FadingRainSound muffled;
    private static FadingRainSound leafRustle;
    private static FadingRainSound floodRush;
    private static final Map<ShelterAnalyzer.RoofMaterial, FadingRainSound> ROOF_SOUNDS =
        new EnumMap<>(ShelterAnalyzer.RoofMaterial.class);

    private static int ambientThunderCooldown = 260;

    public static void tick(Minecraft mc, ClientLevel level, Player player) {
        if (mc.isPaused()) {
            return; // Minecraft's SoundEngine pauses active loops natively
        }
        if (!RainClientConfig.ENABLE_CUSTOM_AUDIO.get() || player.isUnderWater()
            || mc.gameRenderer.getMainCamera().getFluidInCamera() != FogType.NONE
            || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            silenceAll();
            return;
        }

        float master = Mth.clamp(RainClientConfig.AUDIO_VOLUME_MULTIPLIER.get().floatValue(), 0.0F, 2.0F);
        // Also bail early if MC's Master or Weather slider is muted to avoid respawn-spamming skipped SoundInstances
        if (master <= 0.01F
            || mc.options.getSoundSourceVolume(SoundSource.MASTER) <= 0.001F
            || mc.options.getSoundSourceVolume(SoundSource.WEATHER) <= 0.001F) {
            silenceAll();
            return;
        }

        SoundManager sm = mc.getSoundManager();
        float rain = ClientWeatherState.getEffectiveRainIntensity(1.0F);
        float exposure = ShelterAnalyzer.getExposure();
        float surface = ShelterAnalyzer.getSurfaceProximity();
        float indoor = 1.0F - exposure;
        float windSpd = ClientWeatherState.getWindSpeed(1.0F);

        // 1. Outdoor intensity-crossfaded layers (strictly gated by exposure & surface proximity so deep caves are silent!)
        float wDrizzle = rain <= 0.02F ? 0.0F : Mth.clamp(rain / 0.30F, 0.0F, 1.0F) * (1.0F - Mth.clamp((rain - 0.35F) / 0.40F, 0.0F, 1.0F));
        float wSteady = Mth.clamp((rain - 0.20F) / 0.35F, 0.0F, 1.0F) * (1.0F - Mth.clamp((rain - 0.72F) / 0.32F, 0.0F, 0.55F));
        float wHeavy = Mth.clamp((rain - 0.58F) / 0.38F, 0.0F, 1.0F);

        float outdoorScale = exposure * surface * master;
        drizzle = updateLayer(sm, drizzle, ModSounds.RAIN_DRIZZLE.get(), wDrizzle * 0.42F * outdoorScale, 0.96F + rain * 0.10F);
        steady = updateLayer(sm, steady, ModSounds.RAIN_STEADY.get(), wSteady * 0.56F * outdoorScale, 0.94F + rain * 0.12F);
        heavy = updateLayer(sm, heavy, ModSounds.RAIN_HEAVY.get(), wHeavy * 0.68F * outdoorScale, 0.92F + rain * 0.14F);

        // 2. Cozy muffled indoor rain layer (completely silent deep underground!)
        float muffledVol = rain * indoor * surface * (0.28F + 0.72F * Mth.clamp(rain * 1.25F, 0.0F, 1.0F)) * 0.50F * master;
        muffled = updateLayer(sm, muffled, ModSounds.RAIN_MUFFLED.get(), muffledVol, 0.95F + rain * 0.06F);

        // When Realistic Wind is installed, soften duplicate wind/leaf loops so both mods blend cleanly
        float windCompanionScale = (RainCommonConfig.COORDINATE_WITH_REALISTIC_WIND.get() && ModList.get().isLoaded("realisticwind")) ? 0.25F : 1.0F;

        // 3. Dynamic gusting storm wind (also heard softly in snowy blizzards, silent deep underground)
        float windAudible = Mth.clamp((windSpd - 0.28F) / 0.76F, 0.0F, 1.0F)
            * (0.20F + 0.80F * exposure) * surface
            * Math.max(rain, ClientWeatherState.getIntensity(1.0F) * 0.72F);
        wind = updateLayer(sm, wind, ModSounds.RAIN_WIND.get(), windAudible * 0.46F * windCompanionScale * master, 0.80F + windSpd * 0.32F);

        // 4. Wind-swept rustling tree leaves when near forest canopies
        float foliage = ShelterAnalyzer.getFoliageDensity();
        float rustleVol = foliage * Mth.clamp((windSpd - 0.18F) / 0.68F, 0.0F, 1.0F) * surface * 0.34F * windCompanionScale * master;
        leafRustle = updateLayer(sm, leafRustle, ModSounds.LEAF_RUSTLE.get(), rustleVol, 0.90F + windSpd * 0.18F);

        // 4b. Rushing floodwater roar when standing near active flash floodwater
        float floodNear = ShelterAnalyzer.getFloodProximity();
        float floodInt = Math.max(ClientWeatherState.getFloodIntensity(1.0F), floodNear * 0.55F);
        float floodVol = floodNear * floodInt * (0.45F + 0.55F * exposure) * 0.56F * master;
        floodRush = updateLayer(sm, floodRush, ModSounds.FLOOD_RUSH.get(), floodVol, 0.92F + floodInt * 0.16F);

        // 5. Material-specific roof patter layer (wood, metal, glass, leaves, wool/tent, stone)
        ShelterAnalyzer.RoofMaterial activeRoof = RainClientConfig.ENABLE_ROOF_AUDIO.get()
            ? ShelterAnalyzer.getRoofMaterial()
            : ShelterAnalyzer.RoofMaterial.NONE;
        float roofStr = ShelterAnalyzer.getRoofStrength() * surface;

        for (ShelterAnalyzer.RoofMaterial mat : ShelterAnalyzer.RoofMaterial.values()) {
            if (mat == ShelterAnalyzer.RoofMaterial.NONE) continue;
            float vol = 0.0F;
            if (mat == activeRoof && rain > 0.04F && roofStr > 0.04F) {
                float matGain = switch (mat) {
                    case METAL -> 0.58F;
                    case WOOD -> 0.52F;
                    case GLASS -> 0.48F;
                    case LEAVES -> 0.46F;
                    case WOOL -> 0.48F;
                    case STONE -> 0.34F;
                    default -> 0.0F;
                };
                vol = rain * roofStr * matGain * master;
            }
            float pitch = 0.93F + rain * 0.14F;
            FadingRainSound inst = updateLayer(sm, ROOF_SOUNDS.get(mat), roofSoundFor(mat), vol, pitch);
            ROOF_SOUNDS.put(mat, inst);
        }

        // 6. Sharp close thunder crack, delayed distant thunder, and ambient storm rumble
        boolean inRainOrSnow = ClientWeatherState.getLocalPrecipitation() != Biome.Precipitation.NONE;
        if (RainClientConfig.ENABLE_DISTANT_THUNDER.get() && surface > 0.15F && inRainOrSnow) {
            float crack = ClientWeatherState.consumeThunderCrack();
            if (crack > 0.01F) {
                playThunderSound(sm, level, ModSounds.THUNDER_CRACK.get(), crack * surface * master, 0.92F + level.random.nextFloat() * 0.18F);
            }
            float delayed = ClientWeatherState.consumeDelayedThunder();
            if (delayed > 0.01F) {
                playThunderSound(sm, level, ModSounds.THUNDER_DISTANT.get(), delayed * surface * master, 0.82F + level.random.nextFloat() * 0.24F);
            } else if (rain >= 0.72F && (level.isThundering() || rain >= 0.86F)) {
                if (--ambientThunderCooldown <= 0) {
                    ambientThunderCooldown = 260 + level.random.nextInt(420);
                    float vol = Mth.clamp((rain - 0.55F) * 0.85F, 0.22F, 0.58F) * surface * master;
                    playThunderSound(sm, level, ModSounds.THUNDER_DISTANT.get(), vol, 0.80F + level.random.nextFloat() * 0.26F);
                }
            }
        } else {
            // Drain queued crack/thunder so they don't fire stale later when surfacing
            ClientWeatherState.consumeThunderCrack();
            ClientWeatherState.consumeDelayedThunder();
        }
    }

    private static void playThunderSound(SoundManager sm, ClientLevel level, SoundEvent event, float volume, float pitch) {
        // Use Attenuation.NONE so distant thunder is always cleanly audible (MC's default 16-block radius silences low-volume positioned sounds)
        float clamped = Mth.clamp(volume, 0.08F, 1.0F);
        sm.play(new SimpleSoundInstance(
            event.getLocation(),
            SoundSource.WEATHER,
            clamped,
            pitch,
            level.random,
            false,
            0,
            SoundInstance.Attenuation.NONE,
            0.0, 0.0, 0.0,
            true
        ));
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
        if (current == null || current.isStopped() || (current.getAgeTicks() >= 4 && !sm.isActive(current))) {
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
            case WOOL -> ModSounds.RAIN_ROOF_WOOL.get();
            case STONE, NONE -> ModSounds.RAIN_ROOF_STONE.get();
        };
    }

    private static void silenceAll() {
        if (drizzle != null) drizzle.setTarget(0.0F, 1.0F);
        if (steady != null) steady.setTarget(0.0F, 1.0F);
        if (heavy != null) heavy.setTarget(0.0F, 1.0F);
        if (wind != null) wind.setTarget(0.0F, 1.0F);
        if (muffled != null) muffled.setTarget(0.0F, 1.0F);
        if (leafRustle != null) leafRustle.setTarget(0.0F, 1.0F);
        if (floodRush != null) floodRush.setTarget(0.0F, 1.0F);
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
        stopOne(leafRustle); leafRustle = null;
        stopOne(floodRush); floodRush = null;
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
