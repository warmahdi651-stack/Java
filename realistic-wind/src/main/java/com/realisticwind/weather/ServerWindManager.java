package com.realisticwind.weather;

import com.realisticwind.config.WindCommonConfig;
import com.realisticwind.network.WindNetwork;
import com.realisticwind.network.WindSyncPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Authoritative per-dimension wind simulation:
 * smoothly shifts wind stages, drifts direction over time, escalates during rain/thunderstorms,
 * generates organic sudden gusts, runs wind physics, and syncs compact packets to clients.
 */
public class ServerWindManager {

    public static boolean supportsWind(ServerLevel level) {
        return level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling();
    }

    @SubscribeEvent
    public void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        if (!supportsWind(level)) {
            return;
        }
        WindSavedData data = WindSavedData.get(level);
        RandomSource rand = level.random;
        boolean triggerGust = false;

        if (!WindCommonConfig.ENABLE_DYNAMIC_WIND.get() && !data.isManualStage()) {
            data.setStage(WindStage.CALM);
        } else if (!data.isManualStage()) {
            int hold = data.getStageHoldTicks();
            if (hold <= 0) {
                WindStage next = pickNextStage(level, data.getStage(), rand);
                data.setStage(next);
                int minS = WindCommonConfig.MIN_STAGE_SECONDS.get();
                int maxS = Math.max(minS + 20, WindCommonConfig.MAX_STAGE_SECONDS.get());
                data.setStageHoldTicks((minS + rand.nextInt(maxS - minS + 1)) * 20);
            } else {
                data.setStageHoldTicks(hold - 1);
            }
        }

        // Smoothly drift wind direction
        if (!data.isManualAngle()) {
            int dh = data.getDirectionHoldTicks();
            if (dh <= 0) {
                float delta = (rand.nextFloat() - 0.5F) * 1.45F;
                data.setTargetAngle(data.getAngle() + delta);
                data.setDirectionHoldTicks((90 + rand.nextInt(220)) * 20);
            } else {
                data.setDirectionHoldTicks(dh - 1);
            }
        }
        float angDiff = Mth.wrapDegrees((float) Math.toDegrees(data.getTargetAngle() - data.getAngle())) * Mth.DEG_TO_RAD;
        if (Math.abs(angDiff) > 0.0005F) {
            data.setAngle(data.getAngle() + angDiff * 0.008F);
        }

        // Compute target wind speed (including rain/thunder boost and global multiplier)
        float targetSpeed = data.getStage().baseSpeed;
        if (WindCommonConfig.ESCALATE_IN_RAIN.get() && !data.isManualStage()) {
            if (level.isThundering()) {
                targetSpeed = Math.max(targetSpeed * 1.38F, WindStage.GALE.baseSpeed);
            } else if (level.isRaining()) {
                targetSpeed = Math.max(targetSpeed * 1.18F, WindStage.MODERATE.baseSpeed);
            }
        }
        targetSpeed *= WindCommonConfig.WIND_STRENGTH_MULTIPLIER.get().floatValue();
        targetSpeed = Mth.clamp(targetSpeed, 0.0F, 2.6F);
        float nextSpeed = Mth.lerp(0.012F, data.getSpeed(), targetSpeed);
        data.setSpeed(nextSpeed);

        // Spontaneous gusts
        float gust = data.getGustPulse();
        if (gust > 0.005F) {
            gust *= 0.965F;
            if (gust < 0.005F) gust = 0.0F;
        }
        int gc = data.getGustCooldown();
        if (gc <= 0 && nextSpeed >= 0.22F) {
            float gChance = 0.35F + data.getStage().turbulence * 0.50F;
            if (rand.nextFloat() < gChance) {
                gust = Math.max(gust, data.getStage().gustStrength * (0.65F + rand.nextFloat() * 0.55F));
                triggerGust = true;
            }
            int baseCd = Math.max(80, 340 - data.getStage().ordinal() * 44);
            data.setGustCooldown(baseCd + rand.nextInt(baseCd));
        } else if (gc > 0) {
            data.setGustCooldown(gc - 1);
        }
        data.setGustPulse(gust);

        // Run wind physics around players
        for (ServerPlayer player : level.players()) {
            WindPhysicsManager.tickForPlayer(level, player, nextSpeed, data.getAngle(), gust);
        }

        // Broadcast sync every 20 ticks or immediately on a fresh gust
        if (triggerGust || (level.getGameTime() % 20L) == 0L) {
            syncToDimension(level, data, triggerGust);
        }
    }

    private static WindStage pickNextStage(ServerLevel level, WindStage cur, RandomSource rand) {
        if (WindCommonConfig.ESCALATE_IN_RAIN.get()) {
            if (level.isThundering()) {
                return rand.nextFloat() < 0.52F ? WindStage.TEMPEST : WindStage.GALE;
            }
            if (level.isRaining()) {
                float r = rand.nextFloat();
                if (r < 0.25F) return WindStage.BREEZE;
                if (r < 0.65F) return WindStage.MODERATE;
                if (r < 0.92F) return WindStage.STRONG;
                return WindStage.GALE;
            }
        }
        // Clear weather: mostly calm/breeze/moderate, occasional crisp windy days, rare dry gales
        float r = rand.nextFloat();
        WindStage candidate;
        if (r < 0.28F) candidate = WindStage.CALM;
        else if (r < 0.60F) candidate = WindStage.BREEZE;
        else if (r < 0.84F) candidate = WindStage.MODERATE;
        else if (r < 0.95F) candidate = WindStage.STRONG;
        else candidate = WindStage.GALE;

        // Avoid jarring jumps across more than 2 stages at once
        int delta = Mth.clamp(candidate.ordinal() - cur.ordinal(), -2, 2);
        return WindStage.fromOrdinal(cur.ordinal() + delta);
    }

    public static void forceStage(ServerLevel level, WindStage stage) {
        WindSavedData data = WindSavedData.get(level);
        data.setStage(stage);
        data.setManualStage(true);
        data.setSpeed(stage.baseSpeed * WindCommonConfig.WIND_STRENGTH_MULTIPLIER.get().floatValue());
        syncToDimension(level, data, stage.isGaleOrHigher());
    }

    public static void forceDirection(ServerLevel level, float angleRad) {
        WindSavedData data = WindSavedData.get(level);
        data.setAngle(angleRad);
        data.setTargetAngle(angleRad);
        data.setManualAngle(true);
        syncToDimension(level, data, false);
    }

    public static void triggerManualGust(ServerLevel level) {
        WindSavedData data = WindSavedData.get(level);
        data.setGustPulse(Math.max(0.85F, data.getStage().gustStrength + 0.35F));
        syncToDimension(level, data, true);
    }

    public static void resetAuto(ServerLevel level) {
        WindSavedData data = WindSavedData.get(level);
        data.setManualStage(false);
        data.setManualAngle(false);
        data.setStageHoldTicks(100);
        syncToDimension(level, data, false);
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncForPlayer(player);
        }
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncForPlayer(player);
        }
    }

    private static void syncForPlayer(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (supportsWind(level)) {
            WindSavedData d = WindSavedData.get(level);
            WindNetwork.sendToPlayer(player, new WindSyncPacket(
                d.getStage().ordinal(), d.getSpeed(), d.getAngle(), d.getGustPulse(), false
            ));
        } else {
            WindNetwork.sendToPlayer(player, new WindSyncPacket(
                WindStage.CALM.ordinal(), 0.0F, 0.0F, 0.0F, false
            ));
        }
    }

    public static void syncToDimension(ServerLevel level, WindSavedData d, boolean freshGust) {
        WindNetwork.sendToDimension(level, new WindSyncPacket(
            d.getStage().ordinal(), d.getSpeed(), d.getAngle(), d.getGustPulse(), freshGust
        ));
    }
}
