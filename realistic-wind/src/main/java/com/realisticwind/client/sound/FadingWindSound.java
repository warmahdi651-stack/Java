package com.realisticwind.client.sound;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

public class FadingWindSound extends AbstractTickableSoundInstance {
    private float targetVolume = 0.0F;
    private float targetPitch = 1.0F;
    private int silentTicks = 0;
    private int ageTicks = 0;

    public FadingWindSound(SoundEvent event, float initialPitch) {
        super(event, SoundSource.WEATHER, SoundInstance.createUnseededRandom());
        this.looping = true;
        this.delay = 0;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
        this.volume = 0.002F;
        this.pitch = initialPitch;
        this.targetPitch = initialPitch;
    }

    public void setTarget(float volume, float pitch) {
        this.targetVolume = Mth.clamp(volume, 0.0F, 1.5F);
        this.targetPitch = Mth.clamp(pitch, 0.55F, 1.55F);
    }

    public int getAgeTicks() {
        return this.ageTicks;
    }

    @Override
    public void tick() {
        this.ageTicks++;
        float rate = this.targetVolume > this.volume ? 0.075F : 0.055F;
        this.volume = Mth.lerp(rate, this.volume, this.targetVolume);
        this.pitch = Mth.lerp(0.06F, this.pitch, this.targetPitch);

        if (this.targetVolume <= 0.004F && this.volume <= 0.006F) {
            if (++this.silentTicks > 24) {
                this.volume = 0.0F;
                this.stop();
            }
        } else {
            this.silentTicks = 0;
        }
    }

    public void forceStop() {
        this.volume = 0.0F;
        this.stop();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
