package com.realisticrain.weather;

import com.realisticrain.config.RainCommonConfig;
import com.realisticrain.network.RainNetwork;
import com.realisticrain.network.WeatherSyncPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LightningBolt;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public class ServerWeatherManager {
    private static final int SYNC_INTERVAL_TICKS = 10;

    @SubscribeEvent
    public void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }
        if (level.players().isEmpty()) {
            return;
        }

        WeatherSavedData data = WeatherSavedData.get(level);
        RandomSource rand = level.random;
        long time = level.getGameTime();

        data.tickManualStage();
        data.tickManualWind();

        boolean vanillaRain = level.getLevelData().isRaining();
        boolean vanillaThunder = level.getLevelData().isThundering();
        float vanillaRainLvl = level.getRainLevel(1.0F);

        // If player slept in a bed or ran vanilla /weather clear while manual stage was raining, honor it
        if (data.isManualStage() && data.getStage().isRaining() && !vanillaRain) {
            data.setManualStage(false, 0);
        }

        // 1. Update dynamic weather stage smoothly in sync with Minecraft's own weather cycle
        if (!data.isManualStage()) {
            if (!vanillaRain && vanillaRainLvl < 0.05F) {
                if (data.getStage() != RainStage.CLEAR) {
                    data.setStage(RainStage.CLEAR);
                    data.setTargetIntensity(0.0F);
                }
            } else if (RainCommonConfig.ENABLE_DYNAMIC_INTENSITY.get()) {
                int hold = data.getStageHoldTicks();
                if (hold <= 0 || data.getStage() == RainStage.CLEAR) {
                    RainStage next = pickNextStage(data.getStage(), vanillaThunder, rand);
                    data.setStage(next);
                    data.setTargetIntensity(next.targetIntensity * (0.90F + rand.nextFloat() * 0.16F));
                    data.setStageHoldTicks(900 + rand.nextInt(1500)); // 45s - 120s natural shift
                } else {
                    data.setStageHoldTicks(hold - 1);
                    if (vanillaThunder && data.getStage().ordinal() < RainStage.HEAVY.ordinal()) {
                        data.setStage(RainStage.STORM);
                        data.setTargetIntensity(1.0F);
                    }
                }
            } else {
                RainStage next = vanillaThunder ? RainStage.STORM : RainStage.MODERATE;
                data.setStage(next);
                data.setTargetIntensity(next.targetIntensity);
            }
        }

        // Smooth organic intensity ramp (faster on onset, soft natural taper when stopping)
        float desiredIntensity = data.getStage().isRaining() ? data.getTargetIntensity() * Math.max(0.25F, vanillaRainLvl) : 0.0F;
        if (data.isManualStage() && data.getStage().isRaining()) {
            desiredIntensity = data.getTargetIntensity();
        }
        float cur = data.getIntensity();
        float rate = desiredIntensity > cur ? 0.0085F : 0.0065F;
        float nextIntensity = Mth.approach(cur, desiredIntensity, rate);
        data.setIntensity(nextIntensity);

        // 2. Detect shower ending -> trigger post-rain rainbow if ground was sufficiently wet
        boolean nowRaining = nextIntensity > 0.12F;
        if (data.wasRaining() && !nowRaining && data.getWetness() >= 0.42F) {
            if (rand.nextFloat() < 0.85F) {
                data.setRainbowTimer(2200.0F); // ~110 seconds of fading rainbow opportunity
            }
        }
        data.setWasRaining(nowRaining);
        if (data.getRainbowTimer() > 0.0F) {
            float decay = nowRaining && nextIntensity > 0.45F ? 6.0F : 1.0F;
            data.setRainbowTimer(data.getRainbowTimer() - decay);
        }

        // 3. Surface wetness accumulation & natural drying
        float wetness = data.getWetness();
        if (nextIntensity > 0.08F) {
            // Reaches full wetness in ~25s during storm, ~80s during drizzle
            float soakRate = (0.00055F + 0.00145F * nextIntensity);
            wetness = Math.min(1.0F, wetness + soakRate);
        } else if (wetness > 0.0F) {
            float drySeconds = Math.max(20.0F, RainCommonConfig.DRYING_DURATION_SECONDS.get());
            float sunBoost = level.isDay() ? 1.55F : 0.72F;
            float dryRate = sunBoost / (drySeconds * 20.0F);
            wetness = Math.max(0.0F, wetness - dryRate);
        }
        data.setWetness(wetness);

        // 4. Organic drifting wind direction & speed
        if (!data.isManualWind()) {
            float windMul = RainCommonConfig.WIND_STRENGTH_MULTIPLIER.get().floatValue();
            float targetWind = data.getStage().baseWind * windMul;
            float nextWind = Mth.approach(data.getWindBaseSpeed(), targetWind, 0.004F);
            data.setWindBaseSpeed(nextWind);
            // Very slow wandering wind angle
            float drift = (float) Math.sin(time * 0.0009) * 0.0008F + (float) Math.cos(time * 0.00037) * 0.0005F;
            data.setWindAngle(Mth.wrapDegrees((float) Math.toDegrees(data.getWindAngle() + drift)) * Mth.DEG_TO_RAD);
        }

        // 5. Puddles & world interactions per player
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            PuddleManager.tickForPlayer(level, player, data);
            if ((time + player.getId()) % 4 == 0) {
                WorldRainEffects.tickForPlayer(level, player, data);
            }
        }

        // 6. Periodic sync to clients in this dimension
        if (time % SYNC_INTERVAL_TICKS == 0) {
            syncToDimension(level, data, 0.0F, 0.0, 0.0);
        }
    }

    private static RainStage pickNextStage(RainStage current, boolean thunder, RandomSource rand) {
        if (thunder) {
            return rand.nextFloat() < 0.72F ? RainStage.STORM : RainStage.HEAVY;
        }
        if (current == RainStage.CLEAR) {
            // Storms start gently most of the time (drizzle or light rain)
            float r = rand.nextFloat();
            if (r < 0.42F) return RainStage.DRIZZLE;
            if (r < 0.78F) return RainStage.LIGHT;
            return RainStage.MODERATE;
        }
        // Weighted Markov walk to neighboring intensity for silky realism
        int ord = current.ordinal();
        float r = rand.nextFloat();
        int delta = r < 0.30F ? -1 : (r < 0.65F ? 0 : 1);
        int nextOrd = Mth.clamp(ord + delta, RainStage.DRIZZLE.ordinal(), RainStage.HEAVY.ordinal());
        return RainStage.fromOrdinal(nextOrd);
    }

    @SubscribeEvent
    public void onLightningSpawn(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (event.getEntity() instanceof LightningBolt bolt && !level.players().isEmpty()) {
            WeatherSavedData data = WeatherSavedData.get(level);
            syncToDimension(level, data, 1.0F, bolt.getX(), bolt.getZ());
        }
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerLevel level = player.serverLevel();
            syncToPlayer(player, WeatherSavedData.get(level));
        }
    }

    @SubscribeEvent
    public void onPlayerChangeDim(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerLevel level = player.serverLevel();
            syncToPlayer(player, WeatherSavedData.get(level));
        }
    }

    @SubscribeEvent
    public void onLevelUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) {
            PuddleManager.clearCache();
        }
    }

    public static void forceStage(ServerLevel level, RainStage stage) {
        WeatherSavedData data = WeatherSavedData.get(level);
        if (stage == RainStage.CLEAR) {
            boolean wasWet = data.getWetness() >= 0.40F || data.getIntensity() >= 0.35F;
            level.setWeatherParameters(12000, 0, false, false);
            data.setStage(RainStage.CLEAR);
            data.setTargetIntensity(0.0F);
            data.setManualStage(true, 1200);
            if (wasWet) {
                data.setRainbowTimer(2400.0F);
            }
        } else {
            level.setWeatherParameters(0, 12000, stage.vanillaRain, stage.vanillaThunder);
            level.setRainLevel(Math.max(level.getRainLevel(1.0F), Math.max(0.35F, stage.targetIntensity * 0.75F)));
            if (stage.vanillaThunder) {
                level.setThunderLevel(Math.max(level.getThunderLevel(1.0F), 0.75F));
            } else {
                level.setThunderLevel(0.0F);
            }
            data.setStage(stage);
            data.setTargetIntensity(stage.targetIntensity);
            data.setIntensity(Math.max(data.getIntensity(), stage.targetIntensity * 0.65F));
            data.setWetness(Math.max(data.getWetness(), Math.min(1.0F, stage.targetIntensity * 0.55F)));
            data.setManualStage(true, 6000);
            data.setStageHoldTicks(2400);
        }
        syncToDimension(level, data, stage == RainStage.STORM ? 0.65F : 0.0F,
            level.players().isEmpty() ? 0 : level.players().get(0).getX(),
            level.players().isEmpty() ? 0 : level.players().get(0).getZ());
    }

    public static float computeRainbowStrength(float timerTicks) {
        if (timerTicks <= 0.0F) return 0.0F;
        // Soft fade-in over first 140 ticks (2400 -> 2260) and fade-out over last 400 ticks
        float fadeOut = Mth.clamp(timerTicks / 400.0F, 0.0F, 1.0F);
        return fadeOut;
    }

    public static void syncToPlayer(ServerPlayer player, WeatherSavedData data) {
        RainNetwork.sendToPlayer(player, new WeatherSyncPacket(
            data.getStage().ordinal(),
            data.getIntensity(),
            data.getWetness(),
            data.getWindBaseSpeed(),
            data.getWindAngle(),
            computeRainbowStrength(data.getRainbowTimer()),
            0.0F, 0.0, 0.0
        ));
    }

    public static void syncToDimension(ServerLevel level, WeatherSavedData data,
                                       float lightningFlash, double lx, double lz) {
        RainNetwork.sendToDimension(level, new WeatherSyncPacket(
            data.getStage().ordinal(),
            data.getIntensity(),
            data.getWetness(),
            data.getWindBaseSpeed(),
            data.getWindAngle(),
            computeRainbowStrength(data.getRainbowTimer()),
            lightningFlash, lx, lz
        ));
    }
}
