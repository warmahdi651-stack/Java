package com.realisticwind.client.sound;

import com.realisticwind.client.ClientWindState;
import com.realisticwind.client.WindShelterAnalyzer;
import com.realisticwind.config.WindClientConfig;
import com.realisticwind.sound.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FogType;

/**
 * Multi-layered realistic acoustic wind engine:
 * blends calm/breeze/strong/howl loops, muffled indoor rumble, doorway/gap whistling,
 * high-altitude alpine air, broadleaf rustling, pine-needle whisper, swaying grass,
 * desert blowing sand, snowy drift hiss, plus organic gust whooshes and creaking wood.
 */
public final class WindSoundEngine {
    private static FadingWindSound calm, breeze, strong, howl, whistle, muffled, alpine;
    private static FadingWindSound leaves, pine, grass, sand, snow;
    private static int creakCooldown = 140;

    public static void tick(Minecraft mc, ClientLevel level, Player player) {
        if (!WindClientConfig.ENABLE_AUDIO.get()
            || !level.dimensionType().hasSkyLight()
            || level.dimensionType().hasCeiling()
            || mc.gameRenderer.getMainCamera().getFluidInCamera() != FogType.NONE) {
            silenceAll();
            return;
        }
        float master = Mth.clamp(WindClientConfig.AUDIO_VOLUME.get().floatValue(), 0.0F, 2.0F);
        if (master <= 0.01F
            || mc.options.getSoundSourceVolume(SoundSource.MASTER) <= 0.001F
            || mc.options.getSoundSourceVolume(SoundSource.WEATHER) <= 0.001F) {
            silenceAll();
            return;
        }

        float spd = ClientWindState.getEffectiveSpeed(1.0F);
        float exp = WindShelterAnalyzer.getWindExposure();
        float skyExp = WindShelterAnalyzer.getExposure();
        float surf = WindShelterAnalyzer.getSurfaceProximity();
        float alt = ClientWindState.getAltitudeFactor();
        SoundManager sm = mc.getSoundManager();

        float open = (0.14F + 0.86F * exp) * surf;

        // 1. Primary outdoor wind layers crossfaded smoothly by effective speed
        float calmW = Mth.clamp(1.0F - Math.max(0.0F, spd - 0.16F) / 0.28F, 0.0F, 1.0F) * (spd > 0.03F ? 1.0F : 0.0F);
        float breezeW = Mth.clamp((spd - 0.12F) / 0.22F, 0.0F, 1.0F) * Mth.clamp(1.0F - (spd - 0.56F) / 0.36F, 0.0F, 1.0F);
        float strongW = Mth.clamp((spd - 0.44F) / 0.34F, 0.0F, 1.0F) * Mth.clamp(1.0F - (spd - 1.15F) / 0.45F, 0.0F, 1.0F);
        float howlW = Mth.clamp((spd - 0.86F) / 0.62F, 0.0F, 1.0F);

        calm = update(sm, calm, ModSounds.WIND_CALM.get(), calmW * 0.22F * open * master, 0.94F + spd * 0.22F);
        breeze = update(sm, breeze, ModSounds.WIND_BREEZE.get(), breezeW * 0.36F * open * master, 0.88F + spd * 0.24F);
        strong = update(sm, strong, ModSounds.WIND_STRONG.get(), strongW * 0.48F * open * master, 0.84F + spd * 0.18F);
        howl = update(sm, howl, ModSounds.WIND_HOWL.get(), howlW * 0.52F * open * master, 0.82F + spd * 0.16F);

        // 2. Indoor muffled low rumble & doorway/window whistling
        float indoor = (1.0F - skyExp) * surf;
        float mufVol = indoor * Mth.clamp((spd - 0.30F) / 0.90F, 0.0F, 1.0F) * 0.42F * master;
        muffled = update(sm, muffled, ModSounds.WIND_MUFFLED.get(), mufVol, 0.86F + spd * 0.10F);

        float whVol = WindClientConfig.ENABLE_DOOR_WHISTLE.get()
            ? WindShelterAnalyzer.getWhistleFactor() * Mth.clamp((spd - 0.48F) / 0.72F, 0.0F, 1.0F) * 0.34F * master
            : 0.0F;
        whistle = update(sm, whistle, ModSounds.WIND_WHISTLE.get(), whVol, 0.88F + spd * 0.18F);

        // 3. High-altitude crisp alpine wind above Y=84
        float alpVol = alt * Mth.clamp((spd + 0.12F) / 0.80F, 0.0F, 1.0F) * open * 0.38F * master;
        alpine = update(sm, alpine, ModSounds.WIND_ALPINE.get(), alpVol, 0.92F + alt * 0.16F);

        // 4. Environment & biome-material layers
        float envDrive = Mth.clamp((spd - 0.14F) / 0.65F, 0.0F, 1.0F) * (0.30F + 0.70F * exp) * surf * master;
        leaves = update(sm, leaves, ModSounds.WIND_LEAVES.get(), WindShelterAnalyzer.getLeaves() * envDrive * 0.40F, 0.88F + spd * 0.18F);
        pine = update(sm, pine, ModSounds.WIND_PINE.get(), WindShelterAnalyzer.getPine() * envDrive * 0.38F, 0.90F + spd * 0.16F);
        grass = update(sm, grass, ModSounds.WIND_GRASS.get(), WindShelterAnalyzer.getGrass() * envDrive * 0.30F, 0.92F + spd * 0.15F);
        sand = update(sm, sand, ModSounds.WIND_SAND.get(), WindShelterAnalyzer.getSand() * Mth.clamp((spd - 0.42F) / 0.68F, 0.0F, 1.0F) * open * 0.36F * master, 0.92F + spd * 0.14F);
        snow = update(sm, snow, ModSounds.WIND_SNOW.get(), WindShelterAnalyzer.getSnow() * Mth.clamp((spd - 0.36F) / 0.70F, 0.0F, 1.0F) * open * 0.34F * master, 0.94F + spd * 0.15F);

        // 5. One-shot gust swell when a fresh strong gust sweeps across
        if (ClientWindState.consumeGustWhoosh() && surf > 0.25F && spd >= 0.34F) {
            float gv = Mth.clamp(0.18F + spd * 0.22F, 0.18F, 0.56F) * (0.28F + 0.72F * exp) * surf * master;
            sm.play(new SimpleSoundInstance(
                ModSounds.WIND_GUST.get().getLocation(), SoundSource.WEATHER, gv,
                0.86F + level.random.nextFloat() * 0.26F, SoundInstance.createUnseededRandom(),
                false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        }

        // 6. Occasional organic wood / tree creak during strong wind near logs/planks
        if (WindClientConfig.ENABLE_WOOD_CREAKS.get() && spd >= 0.72F && WindShelterAnalyzer.getWood() > 0.25F && surf > 0.2F) {
            if (--creakCooldown <= 0) {
                creakCooldown = Math.max(70, (int) (260 - spd * 85)) + level.random.nextInt(150);
                double ox = (level.random.nextDouble() - 0.5) * 14.0;
                double oz = (level.random.nextDouble() - 0.5) * 14.0;
                float cv = Mth.clamp((spd - 0.65F) * 0.32F * WindShelterAnalyzer.getWood() * master, 0.08F, 0.42F);
                level.playLocalSound(player.getX() + ox, player.getY() + 1.5, player.getZ() + oz,
                    ModSounds.WIND_CREAK.get(), SoundSource.BLOCKS, cv, 0.82F + level.random.nextFloat() * 0.28F, false);
            }
        }
    }

    private static FadingWindSound update(SoundManager sm, FadingWindSound cur, SoundEvent ev, float vol, float pitch) {
        if (vol <= 0.008F) {
            if (cur != null) cur.setTarget(0.0F, pitch);
            return cur;
        }
        if (cur == null || cur.isStopped() || (cur.getAgeTicks() >= 4 && !sm.isActive(cur))) {
            cur = new FadingWindSound(ev, pitch);
            cur.setTarget(vol, pitch);
            sm.play(cur);
        } else {
            cur.setTarget(vol, pitch);
        }
        return cur;
    }

    public static void silenceAll() {
        for (FadingWindSound s : new FadingWindSound[]{calm, breeze, strong, howl, whistle, muffled, alpine, leaves, pine, grass, sand, snow}) {
            if (s != null) s.setTarget(0.0F, 1.0F);
        }
    }

    public static void stopAll() {
        FadingWindSound[] all = {calm, breeze, strong, howl, whistle, muffled, alpine, leaves, pine, grass, sand, snow};
        for (FadingWindSound s : all) {
            if (s != null) s.forceStop();
        }
        calm = breeze = strong = howl = whistle = muffled = alpine = leaves = pine = grass = sand = snow = null;
        creakCooldown = 140;
    }

    private WindSoundEngine() {}
}
