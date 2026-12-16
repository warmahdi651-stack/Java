package com.realisticrain.weather;

import java.util.Locale;

public enum RainStage {
    CLEAR("clear", 0.00F, 0.08F, 0.00F, 0.00F, false, false),
    DRIZZLE("drizzle", 0.22F, 0.18F, 0.18F, 0.16F, true, false),
    LIGHT("light", 0.42F, 0.30F, 0.42F, 0.32F, true, false),
    MODERATE("moderate", 0.65F, 0.46F, 0.78F, 0.52F, true, false),
    HEAVY("heavy", 0.86F, 0.72F, 1.25F, 0.76F, true, false),
    STORM("storm", 1.00F, 1.00F, 1.75F, 1.00F, true, true);

    public final String id;
    public final float targetIntensity;
    public final float baseWind;
    public final float puddleRate;
    public final float fogFactor;
    public final boolean vanillaRain;
    public final boolean vanillaThunder;

    RainStage(String id, float targetIntensity, float baseWind, float puddleRate,
              float fogFactor, boolean vanillaRain, boolean vanillaThunder) {
        this.id = id;
        this.targetIntensity = targetIntensity;
        this.baseWind = baseWind;
        this.puddleRate = puddleRate;
        this.fogFactor = fogFactor;
        this.vanillaRain = vanillaRain;
        this.vanillaThunder = vanillaThunder;
    }

    public String translationKey() {
        return "realisticrain.stage." + id;
    }

    public boolean isRaining() {
        return this != CLEAR;
    }

    public static RainStage byId(String name) {
        if (name == null) {
            return null;
        }
        String norm = name.trim().toLowerCase(Locale.ROOT);
        for (RainStage stage : values()) {
            if (stage.id.equals(norm)) {
                return stage;
            }
        }
        return null;
    }

    public static RainStage fromOrdinal(int ord) {
        RainStage[] all = values();
        if (ord < 0 || ord >= all.length) {
            return CLEAR;
        }
        return all[ord];
    }

    public static RainStage fromIntensity(float intensity, boolean thundering) {
        if (intensity <= 0.03F) {
            return CLEAR;
        }
        if (thundering && intensity >= 0.72F) {
            return STORM;
        }
        if (intensity < 0.32F) {
            return DRIZZLE;
        }
        if (intensity < 0.53F) {
            return LIGHT;
        }
        if (intensity < 0.75F) {
            return MODERATE;
        }
        return thundering ? STORM : HEAVY;
    }
}
