package com.realisticwind.client;

import com.realisticwind.weather.WindStage;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

public final class ClientWindState {
    private static WindStage stage = WindStage.BREEZE;
    private static float targetSpeed = 0.22F;
    private static float targetAngle = 0.55F;
    private static float targetGust = 0.0F;

    private static float speed = 0.22F;
    private static float prevSpeed = 0.22F;
    private static float angle = 0.55F;
    private static float prevAngle = 0.55F;
    private static float gust = 0.0F;
    private static float prevGust = 0.0F;
    private static float altitudeFactor = 0.0F;
    private static float microWave = 0.0F;
    private static float prevMicroWave = 0.0F;
    private static boolean pendingGustWhoosh = false;
    private static boolean receivedSync = false;

    public static void applySync(WindStage newStage, float newSpeed, float newAngle, float newGust, boolean freshGust) {
        stage = newStage;
        targetSpeed = Mth.clamp(newSpeed, 0.0F, 3.0F);
        targetAngle = newAngle;
        targetGust = Math.max(targetGust * 0.65F, Mth.clamp(newGust, 0.0F, 1.5F));
        if (freshGust) {
            pendingGustWhoosh = true;
        }
        receivedSync = true;
    }

    public static void tick(ClientLevel level, Player player) {
        prevSpeed = speed;
        prevAngle = angle;
        prevGust = gust;
        prevMicroWave = microWave;

        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            reset();
            return;
        }

        if (!receivedSync) {
            float vr = level.getRainLevel(1.0F);
            targetSpeed = level.isThundering() ? 1.25F : (0.18F + vr * 0.48F);
            stage = WindStage.fromSpeed(targetSpeed);
        }

        speed = Mth.lerp(0.045F, speed, targetSpeed);
        targetGust *= 0.968F;
        gust = Mth.lerp(0.08F, gust, targetGust);

        float diff = Mth.wrapDegrees((float) Math.toDegrees(targetAngle - angle)) * Mth.DEG_TO_RAD;
        angle += diff * 0.04F;

        float alt = player.getY() > 84.0 ? Mth.clamp((float) ((player.getY() - 84.0) / 110.0), 0.0F, 1.0F) : 0.0F;
        altitudeFactor = Mth.lerp(0.04F, altitudeFactor, alt);

        double t = level.getGameTime() * 0.028;
        float w = (float) (0.50 * Math.sin(t) + 0.30 * Math.sin(t * 2.13 + 1.1) + 0.20 * Math.sin(t * 3.87 + 2.4));
        microWave = w * 0.5F + 0.5F;
    }

    public static void reset() {
        stage = WindStage.CALM;
        targetSpeed = speed = prevSpeed = 0.0F;
        targetGust = gust = prevGust = 0.0F;
        altitudeFactor = 0.0F;
        microWave = prevMicroWave = 0.0F;
        pendingGustWhoosh = false;
        receivedSync = false;
    }

    public static WindStage getStage() { return stage; }
    public static float getBaseSpeed(float pt) { return Mth.lerp(pt, prevSpeed, speed); }
    public static float getGust(float pt) { return Mth.lerp(pt, prevGust, gust); }
    public static float getAltitudeFactor() { return altitudeFactor; }

    public static float getEffectiveSpeed(float pt) {
        float b = getBaseSpeed(pt);
        float g = getGust(pt);
        float mw = Mth.lerp(pt, prevMicroWave, microWave);
        float altBoost = 1.0F + altitudeFactor * 0.42F;
        return Mth.clamp(b * altBoost * (0.80F + mw * 0.34F) + g * 0.62F, 0.0F, 3.0F);
    }

    public static float getAngle(float pt) {
        float d = Mth.wrapDegrees((float) Math.toDegrees(angle - prevAngle)) * Mth.DEG_TO_RAD;
        return prevAngle + d * pt;
    }

    public static float getDirX(float pt) { return Mth.cos(getAngle(pt)); }
    public static float getDirZ(float pt) { return Mth.sin(getAngle(pt)); }

    public static boolean consumeGustWhoosh() {
        boolean v = pendingGustWhoosh;
        pendingGustWhoosh = false;
        return v;
    }

    private ClientWindState() {}
}
