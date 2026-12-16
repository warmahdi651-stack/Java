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

    public static boolean supportsSkyWeather(ServerLevel level) {
        return level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling();
    }

    @SubscribeEvent
    public void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        if (!supportsSkyWeather(level) || level.players().isEmpty()) {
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

        // Honor vanilla /weather clear, sleeping in a bed, or vanilla /weather rain overriding manual stage
        if (data.isManualStage()) {
            if (data.getStage().isRaining() && !vanillaRain) {
                data.setManualStage(false, 0);
            } else if (!data.getStage().isRaining() && vanillaRain) {
                data.setManualStage(false, 0);
            }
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
                    RainStage next = pickNextStage(data.getStage(), vanillaThunder, level.isDay(), rand);
                    data.setStage(next);
                    data.setTargetIntensity(next.targetIntensity * (0.90F + rand.nextFloat() * 0.14F));
                    data.setStageHoldTicks(next == RainStage.HAIL ? (500 + rand.nextInt(700)) : (900 + rand.nextInt(1500)));
                } else {
                    data.setStageHoldTicks(hold - 1);
                    if (vanillaThunder && !data.getStage().isStormy() && data.getStage() != RainStage.HEAVY) {
                        RainStage storm = (RainCommonConfig.ALLOW_NATURAL_HAIL.get() && rand.nextFloat() < 0.16F)
                            ? RainStage.HAIL : RainStage.STORM;
                        data.setStage(storm);
                        data.setTargetIntensity(storm.targetIntensity);
                    }
                }
            } else {
                RainStage next = vanillaThunder ? RainStage.STORM : RainStage.MODERATE;
                data.setStage(next);
                data.setTargetIntensity(next.targetIntensity);
            }
        }

        // Smooth organic intensity ramp (faster on onset, soft natural taper when stopping)
        float desiredIntensity = data.getStage().isRaining()
            ? data.getTargetIntensity() * Math.max(0.28F, vanillaRainLvl) : 0.0F;
        if (data.isManualStage() && data.getStage().isRaining()) {
            desiredIntensity = data.getTargetIntensity();
        }
        float cur = data.getIntensity();
        float rate = desiredIntensity > cur ? 0.0085F : 0.0065F;
        float nextIntensity = Mth.approach(cur, desiredIntensity, rate);
        data.setIntensity(nextIntensity);

        // 2. Rainbow timer: sustained softly during SUNSHOWER, or triggered when a wet shower clears
        boolean nowRaining = nextIntensity > 0.12F;
        if (data.getStage().isSunshower()) {
            data.setRainbowTimer(Math.max(data.getRainbowTimer(), 1600.0F));
        } else if (data.wasRaining() && !nowRaining && data.getWetness() >= 0.40F) {
            if (rand.nextFloat() < 0.88F) {
                data.setRainbowTimer(2400.0F);
            }
        }
        data.setWasRaining(nowRaining);
        if (data.getRainbowTimer() > 0.0F && !data.getStage().isSunshower()) {
            float decay = nowRaining && nextIntensity > 0.48F ? 6.0F : 1.0F;
            data.setRainbowTimer(data.getRainbowTimer() - decay);
        }

        // 3. Surface wetness accumulation & natural drying
        float wetness = data.getWetness();
        if (nextIntensity > 0.08F) {
            float soakRate = 0.00055F + 0.00145F * nextIntensity;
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
            float drift = (float) Math.sin(time * 0.0009) * 0.0008F + (float) Math.cos(time * 0.00037) * 0.0005F;
            data.setWindAngle(Mth.wrapDegrees((float) Math.toDegrees(data.getWindAngle() + drift)) * Mth.DEG_TO_RAD);
        }

        // 4b. Rare flash-flood progression & receding
        FloodManager.tickDimension(level, data);

        // 5. Puddles, floods, world interactions & gentle storm wind gusts per player
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            PuddleManager.tickForPlayer(level, player, data);
            FloodManager.tickForPlayer(level, player, data);
            if ((time + player.getId()) % 4 == 0) {
                WorldRainEffects.tickForPlayer(level, player, data);
            }
            if ((time + player.getId()) % 2 == 0) {
                WorldRainEffects.applyStormWindPush(level, player, data);
            }
        }

        // 6. Periodic sync to clients in this dimension
        if (time % SYNC_INTERVAL_TICKS == 0) {
            syncToDimension(level, data, 0.0F, 0.0, 0.0);
        }
    }

    private static RainStage pickNextStage(RainStage current, boolean thunder, boolean isDay, RandomSource rand) {
        if (thunder) {
            float r = rand.nextFloat();
            if (RainCommonConfig.ALLOW_NATURAL_HAIL.get() && r < 0.16F) {
                return RainStage.HAIL;
            }
            return r < 0.78F ? RainStage.STORM : RainStage.HEAVY;
        }
        if (current == RainStage.CLEAR) {
            float r = rand.nextFloat();
            if (isDay && RainCommonConfig.ALLOW_NATURAL_SUNSHOWER.get() && r < 0.12F) {
                return RainStage.SUNSHOWER;
            }
            if (r < 0.44F) return RainStage.DRIZZLE;
            if (r < 0.80F) return RainStage.LIGHT;
            return RainStage.MODERATE;
        }
        if (current == RainStage.SUNSHOWER) {
            return rand.nextFloat() < 0.55F ? RainStage.DRIZZLE : RainStage.LIGHT;
        }
        if (current == RainStage.HAIL) {
            return RainStage.HEAVY;
        }
        // Weighted Markov walk along core progression for silky natural shifts
        int ord = Mth.clamp(current.ordinal(), RainStage.DRIZZLE.ordinal(), RainStage.HEAVY.ordinal());
        float r = rand.nextFloat();
        int delta = r < 0.30F ? -1 : (r < 0.65F ? 0 : 1);
        int nextOrd = Mth.clamp(ord + delta, RainStage.DRIZZLE.ordinal(), RainStage.HEAVY.ordinal());
        return RainStage.fromOrdinal(nextOrd);
    }

    @SubscribeEvent
    public void onLightningSpawn(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !supportsSkyWeather(level)) {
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
            syncAppropriateForDimension(player, player.serverLevel());
        }
    }

    @SubscribeEvent
    public void onPlayerChangeDim(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncAppropriateForDimension(player, player.serverLevel());
        }
    }

    private static void syncAppropriateForDimension(ServerPlayer player, ServerLevel level) {
        if (supportsSkyWeather(level)) {
            syncToPlayer(player, WeatherSavedData.get(level));
        } else {
            // Immediately clear weather & audio on client when entering Nether/End (without creating SavedData there)
            RainNetwork.sendToPlayer(player, new WeatherSyncPacket(
                RainStage.CLEAR.ordinal(), 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0, 0.0
            ));
        }
    }

    @SubscribeEvent
    public void onLevelUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) {
            PuddleManager.clearCache();
            FloodManager.clearCache();
        }
    }

    public static void forceStage(ServerLevel level, RainStage stage) {
        WeatherSavedData data = WeatherSavedData.get(level);
        if (stage == RainStage.CLEAR) {
            boolean wasWet = data.getWetness() >= 0.38F || data.getIntensity() >= 0.30F;
            level.setWeatherParameters(12000, 0, false, false);
            data.setStage(RainStage.CLEAR);
            data.setTargetIntensity(0.0F);
            data.setManualStage(true, 1200);
            if (wasWet) {
                data.setRainbowTimer(2400.0F);
            }
        } else {
            level.setWeatherParameters(0, 12000, stage.vanillaRain, stage.vanillaThunder);
            level.setRainLevel(Math.max(level.getRainLevel(1.0F), Math.max(0.35F, stage.targetIntensity * 0.78F)));
            if (stage.vanillaThunder) {
                level.setThunderLevel(Math.max(level.getThunderLevel(1.0F), 0.75F));
            } else {
                level.setThunderLevel(0.0F);
            }
            data.setStage(stage);
            data.setTargetIntensity(stage.targetIntensity);
            data.setIntensity(Math.max(data.getIntensity(), stage.targetIntensity * 0.70F));
            data.setWetness(Math.max(data.getWetness(), Math.min(1.0F, stage.targetIntensity * 0.55F)));
            data.setWindBaseSpeed(stage.baseWind * RainCommonConfig.WIND_STRENGTH_MULTIPLIER.get().floatValue());
            data.setManualStage(true, 6000);
            data.setStageHoldTicks(2400);
            if (stage.isSunshower()) {
                data.setRainbowTimer(2400.0F);
            }
        }
        double lx = level.players().isEmpty() ? 0 : level.players().get(0).getX() + 45.0;
        double lz = level.players().isEmpty() ? 0 : level.players().get(0).getZ() - 35.0;
        syncToDimension(level, data, stage.isStormy() ? 0.72F : 0.0F, lx, lz);
    }

    public static float computeRainbowStrength(float timerTicks) {
        if (timerTicks <= 0.0F) return 0.0F;
        return Mth.clamp(timerTicks / 420.0F, 0.0F, 1.0F);
    }

    public static void syncToPlayer(ServerPlayer player, WeatherSavedData data) {
        RainNetwork.sendToPlayer(player, new WeatherSyncPacket(
            data.getStage().ordinal(),
            data.getIntensity(),
            data.getWetness(),
            data.getWindBaseSpeed(),
            data.getWindAngle(),
            computeRainbowStrength(data.getRainbowTimer()),
            data.getFloodIntensity(),
            data.getFloodAngle(),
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
            data.getFloodIntensity(),
            data.getFloodAngle(),
            lightningFlash, lx, lz
        ));
    }
}
