package com.realisticrain.weather;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;

public class WeatherSavedData extends SavedData {
    private static final String DATA_NAME = "realisticrain_weather";

    private RainStage stage = RainStage.CLEAR;
    private float targetIntensity = 0.0F;
    private float intensity = 0.0F;
    private float wetness = 0.0F;
    private float windBaseSpeed = 0.12F;
    private float windAngle = 0.65F; // radians
    private float rainbowTimer = 0.0F; // ticks remaining
    private int stageHoldTicks = 0;
    private boolean manualWind = false;
    private int manualWindTicks = 0;
    private boolean manualStage = false;
    private int manualStageTicks = 0;
    private boolean wasRaining = false;
    private int floodTicks = 0;
    private float floodIntensity = 0.0F;
    private float floodAngle = 0.85F;
    private int floodCheckCooldown = 200;
    private boolean wasFlooding = false;

    public static WeatherSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(WeatherSavedData::load, WeatherSavedData::new, DATA_NAME);
    }

    public static WeatherSavedData load(CompoundTag tag) {
        WeatherSavedData data = new WeatherSavedData();
        RainStage parsed = tag.contains("StageId") ? RainStage.byId(tag.getString("StageId")) : null;
        data.stage = parsed != null ? parsed : RainStage.fromOrdinal(tag.getInt("Stage"));
        data.targetIntensity = Mth.clamp(tag.getFloat("TargetIntensity"), 0.0F, 1.0F);
        data.intensity = Mth.clamp(tag.getFloat("Intensity"), 0.0F, 1.0F);
        data.wetness = Mth.clamp(tag.getFloat("Wetness"), 0.0F, 1.0F);
        data.windBaseSpeed = Mth.clamp(tag.getFloat("WindSpeed"), 0.0F, 2.5F);
        data.windAngle = tag.getFloat("WindAngle");
        data.rainbowTimer = Mth.clamp(tag.getFloat("RainbowTimer"), 0.0F, 3600.0F);
        data.stageHoldTicks = Math.max(0, tag.getInt("StageHoldTicks"));
        data.wasRaining = tag.getBoolean("WasRaining");
        data.floodTicks = Math.max(0, tag.getInt("FloodTicks"));
        data.floodIntensity = Mth.clamp(tag.getFloat("FloodIntensity"), 0.0F, 1.0F);
        data.floodAngle = tag.contains("FloodAngle") ? tag.getFloat("FloodAngle") : 0.85F;
        data.wasFlooding = tag.getBoolean("WasFlooding");
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putString("StageId", stage.id);
        tag.putInt("Stage", stage.ordinal());
        tag.putFloat("TargetIntensity", targetIntensity);
        tag.putFloat("Intensity", intensity);
        tag.putFloat("Wetness", wetness);
        tag.putFloat("WindSpeed", windBaseSpeed);
        tag.putFloat("WindAngle", windAngle);
        tag.putFloat("RainbowTimer", rainbowTimer);
        tag.putInt("StageHoldTicks", stageHoldTicks);
        tag.putBoolean("WasRaining", wasRaining);
        tag.putInt("FloodTicks", floodTicks);
        tag.putFloat("FloodIntensity", floodIntensity);
        tag.putFloat("FloodAngle", floodAngle);
        tag.putBoolean("WasFlooding", wasFlooding);
        return tag;
    }

    public RainStage getStage() { return stage; }
    public void setStage(RainStage stage) { this.stage = stage; setDirty(); }

    public float getTargetIntensity() { return targetIntensity; }
    public void setTargetIntensity(float targetIntensity) { this.targetIntensity = Mth.clamp(targetIntensity, 0.0F, 1.0F); setDirty(); }

    public float getIntensity() { return intensity; }
    public void setIntensity(float intensity) { this.intensity = Mth.clamp(intensity, 0.0F, 1.0F); setDirty(); }

    public float getWetness() { return wetness; }
    public void setWetness(float wetness) { this.wetness = Mth.clamp(wetness, 0.0F, 1.0F); setDirty(); }

    public float getWindBaseSpeed() { return windBaseSpeed; }
    public void setWindBaseSpeed(float windBaseSpeed) { this.windBaseSpeed = Mth.clamp(windBaseSpeed, 0.0F, 2.5F); setDirty(); }

    public float getWindAngle() { return windAngle; }
    public void setWindAngle(float windAngle) { this.windAngle = windAngle; setDirty(); }

    public float getRainbowTimer() { return rainbowTimer; }
    public void setRainbowTimer(float rainbowTimer) { this.rainbowTimer = Mth.clamp(rainbowTimer, 0.0F, 3600.0F); setDirty(); }

    public int getStageHoldTicks() { return stageHoldTicks; }
    public void setStageHoldTicks(int stageHoldTicks) { this.stageHoldTicks = Math.max(0, stageHoldTicks); }

    public boolean isManualWind() { return manualWind; }
    public void setManualWind(boolean manual, int ticks) { this.manualWind = manual; this.manualWindTicks = ticks; }
    public void tickManualWind() {
        if (manualWind && --manualWindTicks <= 0) {
            manualWind = false;
        }
    }

    public boolean isManualStage() { return manualStage; }
    public void setManualStage(boolean manual, int ticks) { this.manualStage = manual; this.manualStageTicks = ticks; }
    public void tickManualStage() {
        if (manualStage && --manualStageTicks <= 0) {
            manualStage = false;
        }
    }

    public boolean wasRaining() { return wasRaining; }
    public void setWasRaining(boolean wasRaining) { this.wasRaining = wasRaining; setDirty(); }

    public int getFloodTicks() { return floodTicks; }
    public void setFloodTicks(int ticks) { this.floodTicks = Math.max(0, ticks); setDirty(); }

    public float getFloodIntensity() { return floodIntensity; }
    public void setFloodIntensity(float value) { this.floodIntensity = Mth.clamp(value, 0.0F, 1.0F); setDirty(); }

    public float getFloodAngle() { return floodAngle; }
    public void setFloodAngle(float angle) { this.floodAngle = angle; setDirty(); }

    public int getFloodCheckCooldown() { return floodCheckCooldown; }
    public void setFloodCheckCooldown(int ticks) { this.floodCheckCooldown = Math.max(0, ticks); }

    public boolean wasFlooding() { return wasFlooding; }
    public void setWasFlooding(boolean wasFlooding) { this.wasFlooding = wasFlooding; setDirty(); }
}
