package com.realisticwind.weather;

import java.util.Locale;

/**
 * Six natural atmospheric wind stages from peaceful stillness to fierce tempest.
 */
public enum WindStage {
    CALM("calm", 0.08F, 0.14F, 0.12F),
    BREEZE("breeze", 0.28F, 0.26F, 0.24F),
    MODERATE("moderate", 0.54F, 0.36F, 0.38F),
    STRONG("strong", 0.86F, 0.48F, 0.54F),
    GALE("gale", 1.24F, 0.62F, 0.72F),
    TEMPEST("tempest", 1.65F, 0.78F, 0.90F);

    public final String id;
    public final float baseSpeed;
    public final float gustStrength;
    public final float turbulence;

    WindStage(String id, float baseSpeed, float gustStrength, float turbulence) {
        this.id = id;
        this.baseSpeed = baseSpeed;
        this.gustStrength = gustStrength;
        this.turbulence = turbulence;
    }

    public String translationKey() {
        return "realisticwind.stage." + this.id;
    }

    public boolean isStrongOrHigher() {
        return this.ordinal() >= STRONG.ordinal();
    }

    public boolean isGaleOrHigher() {
        return this.ordinal() >= GALE.ordinal();
    }

    public static WindStage fromOrdinal(int ord) {
        WindStage[] vals = values();
        if (ord < 0 || ord >= vals.length) return CALM;
        return vals[ord];
    }

    public static WindStage byId(String raw) {
        if (raw == null) return null;
        String lower = raw.toLowerCase(Locale.ROOT);
        for (WindStage s : values()) {
            if (s.id.equals(lower)) return s;
        }
        return null;
    }

    public static WindStage fromSpeed(float speed) {
        if (speed < 0.17F) return CALM;
        if (speed < 0.40F) return BREEZE;
        if (speed < 0.70F) return MODERATE;
        if (speed < 1.04F) return STRONG;
        if (speed < 1.44F) return GALE;
        return TEMPEST;
    }

    /** Converts internal wind speed (0..2.2) into a believable approximate km/h readout. */
    public static int toKmh(float speed) {
        return Math.max(0, Math.round(speed * 46.0F));
    }

    /** Formats a compass heading in degrees (0° = East/+X, 90° = South/+Z, 180° = West/-X, 270° = North/-Z). */
    public static String compassLabel(float angleRad) {
        double deg = Math.toDegrees(angleRad);
        deg = ((deg % 360.0) + 360.0) % 360.0;
        // Convert MC math angle (+X=E, +Z=S) to compass octant
        String[] dirs = {"E", "SE", "S", "SW", "W", "NW", "N", "NE"};
        int idx = (int) Math.round(deg / 45.0) & 7;
        return dirs[idx];
    }
}
