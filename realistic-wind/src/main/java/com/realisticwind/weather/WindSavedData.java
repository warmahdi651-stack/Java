package com.realisticwind.weather;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;

public class WindSavedData extends SavedData {
    private static final String DATA_NAME = "realisticwind_state";

    private WindStage stage = WindStage.BREEZE;
    private float speed = 0.24F;
    private float angle = 0.55F;
    private float targetAngle = 0.55F;
    private float gustPulse = 0.0F;
    private int stageHoldTicks = 3600;
    private int directionHoldTicks = 2400;
    private int gustCooldown = 360;
    private boolean manualStage = false;
    private boolean manualAngle = false;

    public static WindSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(WindSavedData::load, WindSavedData::new, DATA_NAME);
    }

    public static WindSavedData load(CompoundTag tag) {
        WindSavedData d = new WindSavedData();
        if (tag.contains("StageId")) {
            WindStage s = WindStage.byId(tag.getString("StageId"));
            if (s != null) d.stage = s;
        } else {
            d.stage = WindStage.fromOrdinal(tag.getInt("Stage"));
        }
        d.speed = Mth.clamp(tag.getFloat("Speed"), 0.0F, 3.0F);
        d.angle = tag.getFloat("Angle");
        d.targetAngle = tag.contains("TargetAngle") ? tag.getFloat("TargetAngle") : d.angle;
        d.stageHoldTicks = Math.max(0, tag.getInt("StageHoldTicks"));
        d.directionHoldTicks = Math.max(0, tag.getInt("DirHoldTicks"));
        d.manualStage = tag.getBoolean("ManualStage");
        d.manualAngle = tag.getBoolean("ManualAngle");
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putString("StageId", stage.id);
        tag.putInt("Stage", stage.ordinal());
        tag.putFloat("Speed", speed);
        tag.putFloat("Angle", angle);
        tag.putFloat("TargetAngle", targetAngle);
        tag.putInt("StageHoldTicks", stageHoldTicks);
        tag.putInt("DirHoldTicks", directionHoldTicks);
        tag.putBoolean("ManualStage", manualStage);
        tag.putBoolean("ManualAngle", manualAngle);
        return tag;
    }

    public WindStage getStage() { return stage; }
    public void setStage(WindStage s) { this.stage = s; setDirty(); }

    public float getSpeed() { return speed; }
    public void setSpeed(float s) { this.speed = Mth.clamp(s, 0.0F, 3.0F); setDirty(); }

    public float getAngle() { return angle; }
    public void setAngle(float a) { this.angle = a; setDirty(); }

    public float getTargetAngle() { return targetAngle; }
    public void setTargetAngle(float a) { this.targetAngle = a; setDirty(); }

    public float getGustPulse() { return gustPulse; }
    public void setGustPulse(float g) { this.gustPulse = Mth.clamp(g, 0.0F, 1.5F); }

    public int getStageHoldTicks() { return stageHoldTicks; }
    public void setStageHoldTicks(int t) { this.stageHoldTicks = Math.max(0, t); }

    public int getDirectionHoldTicks() { return directionHoldTicks; }
    public void setDirectionHoldTicks(int t) { this.directionHoldTicks = Math.max(0, t); }

    public int getGustCooldown() { return gustCooldown; }
    public void setGustCooldown(int t) { this.gustCooldown = Math.max(0, t); }

    public boolean isManualStage() { return manualStage; }
    public void setManualStage(boolean m) { this.manualStage = m; setDirty(); }

    public boolean isManualAngle() { return manualAngle; }
    public void setManualAngle(boolean m) { this.manualAngle = m; setDirty(); }
}
