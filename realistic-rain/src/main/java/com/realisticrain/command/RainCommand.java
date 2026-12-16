package com.realisticrain.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.realisticrain.config.RainCommonConfig;
import com.realisticrain.weather.FloodManager;
import com.realisticrain.weather.PuddleManager;
import com.realisticrain.weather.RainStage;
import com.realisticrain.weather.ServerWeatherManager;
import com.realisticrain.weather.WeatherSavedData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Locale;

public final class RainCommand {
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("realisticrain")
            .then(Commands.literal("status")
                .executes(ctx -> showStatus(ctx.getSource())))
            .then(Commands.literal("set")
                .requires(src -> src.hasPermission(2))
                .then(Commands.argument("stage", StringArgumentType.word())
                    .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        Arrays.stream(RainStage.values()).map(s -> s.id), builder))
                    .executes(ctx -> setStage(ctx.getSource(), StringArgumentType.getString(ctx, "stage")))))
            .then(Commands.literal("wetness")
                .requires(src -> src.hasPermission(2))
                .then(Commands.argument("value", FloatArgumentType.floatArg(0.0F, 1.0F))
                    .executes(ctx -> setWetness(ctx.getSource(), FloatArgumentType.getFloat(ctx, "value")))))
            .then(Commands.literal("wind")
                .requires(src -> src.hasPermission(2))
                .then(Commands.argument("speed", FloatArgumentType.floatArg(0.0F, 2.5F))
                    .executes(ctx -> setWind(ctx.getSource(), FloatArgumentType.getFloat(ctx, "speed"), Float.NaN))
                    .then(Commands.argument("angleDegrees", FloatArgumentType.floatArg(-180.0F, 360.0F))
                        .executes(ctx -> setWind(ctx.getSource(),
                            FloatArgumentType.getFloat(ctx, "speed"),
                            FloatArgumentType.getFloat(ctx, "angleDegrees"))))))
            .then(Commands.literal("rainbow")
                .requires(src -> src.hasPermission(2))
                .executes(ctx -> triggerRainbow(ctx.getSource(), false))
                .then(Commands.literal("now")
                    .executes(ctx -> triggerRainbow(ctx.getSource(), true))))
            .then(Commands.literal("lightning")
                .requires(src -> src.hasPermission(2))
                .executes(ctx -> summonLightning(ctx.getSource())))
            .then(Commands.literal("clearpuddles")
                .requires(src -> src.hasPermission(2))
                .executes(ctx -> clearPuddles(ctx.getSource(), 40))
                .then(Commands.argument("radius", IntegerArgumentType.integer(4, 128))
                    .executes(ctx -> clearPuddles(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "radius")))))
            .then(Commands.literal("flood")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("start")
                    .executes(ctx -> startFlood(ctx.getSource())))
                .then(Commands.literal("stop")
                    .executes(ctx -> stopFlood(ctx.getSource())))
                .then(Commands.literal("clear")
                    .executes(ctx -> clearFlood(ctx.getSource(), 48))
                    .then(Commands.argument("radius", IntegerArgumentType.integer(4, 128))
                        .executes(ctx -> clearFlood(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "radius"))))));

        var node = dispatcher.register(root);
        dispatcher.register(Commands.literal("rrain").redirect(node));
    }

    private static boolean checkSky(CommandSourceStack src) {
        if (!ServerWeatherManager.supportsSkyWeather(src.getLevel())) {
            src.sendFailure(Component.translatable("realisticrain.command.no_sky"));
            return false;
        }
        return true;
    }

    private static int showStatus(CommandSourceStack src) {
        if (!checkSky(src)) return 0;
        ServerLevel level = src.getLevel();
        WeatherSavedData data = WeatherSavedData.get(level);
        BlockPos pos = BlockPos.containing(src.getPosition());
        int nearby = PuddleManager.countPuddlesNear(level, pos, 24);
        int deg = Math.round(((float) Math.toDegrees(data.getWindAngle()) % 360.0F + 360.0F) % 360.0F);
        int floodPct = Math.round(data.getFloodIntensity() * 100.0F);
        int rainbowPct = Math.round(ServerWeatherManager.computeRainbowStrength(data.getRainbowTimer()) * 100.0F);
        src.sendSuccess(() -> Component.translatable(
            "realisticrain.command.status",
            Component.translatable(data.getStage().translationKey()),
            Math.round(data.getIntensity() * 100.0F),
            Math.round(data.getWetness() * 100.0F),
            String.format(Locale.ROOT, "%.2f", data.getWindBaseSpeed()),
            deg,
            floodPct,
            rainbowPct,
            nearby
        ), false);
        return 1;
    }

    private static int setStage(CommandSourceStack src, String stageName) {
        if (!checkSky(src)) return 0;
        RainStage stage = RainStage.byId(stageName);
        if (stage == null) {
            src.sendFailure(Component.translatable("realisticrain.command.invalid_stage", stageName));
            return 0;
        }
        ServerWeatherManager.forceStage(src.getLevel(), stage);
        src.sendSuccess(() -> Component.translatable(
            "realisticrain.command.set",
            Component.translatable(stage.translationKey())
        ), true);
        return 1;
    }

    private static int setWetness(CommandSourceStack src, float value) {
        if (!checkSky(src)) return 0;
        ServerLevel level = src.getLevel();
        WeatherSavedData data = WeatherSavedData.get(level);
        data.setWetness(value);
        ServerWeatherManager.syncToDimension(level, data, 0.0F, 0.0, 0.0);
        src.sendSuccess(() -> Component.translatable("realisticrain.command.wetness", Math.round(value * 100.0F)), true);
        return 1;
    }

    private static int setWind(CommandSourceStack src, float speed, float angleDeg) {
        if (!checkSky(src)) return 0;
        ServerLevel level = src.getLevel();
        WeatherSavedData data = WeatherSavedData.get(level);
        data.setWindBaseSpeed(speed);
        float finalDeg;
        if (Float.isNaN(angleDeg)) {
            finalDeg = ((float) Math.toDegrees(data.getWindAngle()) % 360.0F + 360.0F) % 360.0F;
        } else {
            finalDeg = (angleDeg % 360.0F + 360.0F) % 360.0F;
            data.setWindAngle(finalDeg * Mth.DEG_TO_RAD);
        }
        data.setManualWind(true, 6000);
        ServerWeatherManager.syncToDimension(level, data, 0.0F, 0.0, 0.0);
        src.sendSuccess(() -> Component.translatable(
            "realisticrain.command.wind",
            String.format(Locale.ROOT, "%.2f", speed),
            Math.round(finalDeg)
        ), true);
        return 1;
    }

    private static int triggerRainbow(CommandSourceStack src, boolean setGoldenHour) {
        if (!checkSky(src)) return 0;
        ServerLevel level = src.getLevel();
        WeatherSavedData data = WeatherSavedData.get(level);
        data.setWetness(Math.max(data.getWetness(), 0.78F));
        data.setRainbowTimer(2800.0F);
        if (data.getIntensity() > 0.35F) {
            level.setWeatherParameters(12000, 0, false, false);
            data.setStage(RainStage.CLEAR);
            data.setTargetIntensity(0.0F);
        }
        if (setGoldenHour) {
            long dayBase = (level.getDayTime() / 24000L) * 24000L;
            level.setDayTime(dayBase + 10600L);
            ServerWeatherManager.syncToDimension(level, data, 0.0F, 0.0, 0.0);
            src.sendSuccess(() -> Component.translatable("realisticrain.command.rainbow_now"), true);
            return 1;
        }
        ServerWeatherManager.syncToDimension(level, data, 0.0F, 0.0, 0.0);
        src.sendSuccess(() -> Component.translatable("realisticrain.command.rainbow"), true);

        float sunY = Mth.cos(level.getSunAngle(1.0F));
        float sunElevDeg = (float) Math.toDegrees(Math.asin(Mth.clamp(sunY, -1.0F, 1.0F)));
        boolean brightMoon = sunElevDeg < -5.0F && level.getMoonBrightness() >= 0.70F;
        if (!brightMoon && (sunElevDeg < 4.0F || sunElevDeg > 42.0F)) {
            src.sendSuccess(() -> Component.translatable("realisticrain.command.rainbow_hint"), false);
        }
        return 1;
    }

    private static int summonLightning(CommandSourceStack src) {
        if (!checkSky(src)) return 0;
        ServerLevel level = src.getLevel();
        Vec3 pos = src.getPosition();
        float yaw = src.getRotation().y * Mth.DEG_TO_RAD;
        double tx = pos.x - Mth.sin(yaw) * 26.0;
        double tz = pos.z + Mth.cos(yaw) * 26.0;
        int ty = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(tx), Mth.floor(tz));
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(tx, ty, tz);
            bolt.setVisualOnly(true); // Dramatic visual strike without burning down player's builds
            level.addFreshEntity(bolt);
        }
        src.sendSuccess(() -> Component.translatable("realisticrain.command.lightning"), true);
        return 1;
    }

    private static int clearPuddles(CommandSourceStack src, int radius) {
        int removed = PuddleManager.clearPuddles(src.getLevel(), BlockPos.containing(src.getPosition()), radius);
        src.sendSuccess(() -> Component.translatable("realisticrain.command.clearpuddles", removed, radius), true);
        return removed;
    }

    private static int startFlood(CommandSourceStack src) {
        if (!checkSky(src)) return 0;
        ServerLevel level = src.getLevel();
        ServerWeatherManager.forceStage(level, RainStage.STORM);
        WeatherSavedData data = WeatherSavedData.get(level);
        data.setWetness(1.0F);
        FloodManager.startFlood(level, data, RainCommonConfig.FLOOD_DURATION_SECONDS.get() * 20);
        ServerWeatherManager.syncToDimension(level, data, 0.0F, 0.0, 0.0);
        src.sendSuccess(() -> Component.translatable("realisticrain.command.flood_started"), true);
        return 1;
    }

    private static int stopFlood(CommandSourceStack src) {
        if (!checkSky(src)) return 0;
        ServerLevel level = src.getLevel();
        WeatherSavedData data = WeatherSavedData.get(level);
        FloodManager.stopFlood(data);
        ServerWeatherManager.syncToDimension(level, data, 0.0F, 0.0, 0.0);
        src.sendSuccess(() -> Component.translatable("realisticrain.command.flood_stopped"), true);
        return 1;
    }

    private static int clearFlood(CommandSourceStack src, int radius) {
        ServerLevel level = src.getLevel();
        int removed = FloodManager.clearFlood(level, BlockPos.containing(src.getPosition()), radius);
        if (ServerWeatherManager.supportsSkyWeather(level)) {
            FloodManager.stopFlood(WeatherSavedData.get(level));
        }
        src.sendSuccess(() -> Component.translatable("realisticrain.command.flood_cleared", removed, radius), true);
        return removed;
    }

    private RainCommand() {}
}
