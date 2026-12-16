package com.realisticrain.client.sound;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * Smoothly crossfading, listener-anchored looping weather sound layer.
 * Automatically stops itself after fading to silence to keep OpenAL channels free.
 */
public class FadingRainSound extends AbstractTickableSoundInstance {
    private float targetVolume = 0.0F;
    private float targetPitch = 1.0F;
    private int silentTicks = 0;
    private int ageTicks = 0;

    public FadingRainSound(SoundEvent sound, SoundSource source) {
        super(sound, source, SoundInstance.createUnseededRandom());
        this.looping = true;
        this.delay = 0;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
        this.x = 0.0;
        this.y = 0.0;
        this.z = 0.0;
        this.volume = 0.015F;
        this.pitch = 1.0F;
    }

    public void setTarget(float volume, float pitch) {
        this.targetVolume = Mth.clamp(volume, 0.0F, 1.0F);
        this.targetPitch = Mth.clamp(pitch, 0.55F, 1.65F);
    }

    public void forceStop() {
        this.stop();
    }

    public int getAgeTicks() {
        return this.ageTicks;
    }

    @Override
    public void tick() {
        this.ageTicks++;
        float lerpRate = this.targetVolume > this.volume ? 0.085F : 0.065F;
        this.volume = Mth.lerp(lerpRate, this.volume, this.targetVolume);
        this.pitch = Mth.lerp(0.06F, this.pitch, this.targetPitch);

        if (this.targetVolume <= 0.004F && this.volume <= 0.008F) {
            if (++this.silentTicks > 18) {
                this.stop();
            }
        } else {
            this.silentTicks = 0;
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
