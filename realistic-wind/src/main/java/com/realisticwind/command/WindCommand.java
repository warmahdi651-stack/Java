package com.realisticwind.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.realisticwind.weather.ServerWindManager;
import com.realisticwind.weather.WindSavedData;
import com.realisticwind.weather.WindStage;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;

import java.util.Arrays;

public final class WindCommand {
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = dispatcher.register(buildTree("realisticwind"));
        dispatcher.register(Commands.literal("rwind")
            .executes(ctx -> status(ctx.getSource()))
            .redirect(root));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildTree(String name) {
        return Commands.literal(name)
            .executes(ctx -> status(ctx.getSource()))
            .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
            .then(Commands.literal("set")
                .requires(src -> src.hasPermission(2))
                .then(Commands.argument("stage", StringArgumentType.word())
                    .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                        Arrays.stream(WindStage.values()).map(s -> s.id), b))
                    .executes(ctx -> setStage(ctx.getSource(), StringArgumentType.getString(ctx, "stage")))))
            .then(Commands.literal("dir")
                .requires(src -> src.hasPermission(2))
                .then(Commands.argument("degrees", FloatArgumentType.floatArg(0.0F, 360.0F))
                    .executes(ctx -> setDir(ctx.getSource(), FloatArgumentType.getFloat(ctx, "degrees")))))
            .then(Commands.literal("gust")
                .requires(src -> src.hasPermission(2))
                .executes(ctx -> gust(ctx.getSource())))
            .then(Commands.literal("auto")
                .requires(src -> src.hasPermission(2))
                .executes(ctx -> auto(ctx.getSource())));
    }

    private static boolean checkSky(CommandSourceStack src) {
        if (!ServerWindManager.supportsWind(src.getLevel())) {
            src.sendFailure(Component.translatable("realisticwind.command.no_sky"));
            return false;
        }
        return true;
    }

    private static int status(CommandSourceStack src) {
        if (!checkSky(src)) return 0;
        ServerLevel level = src.getLevel();
        WindSavedData d = WindSavedData.get(level);
        int deg = (Math.round(d.getAngle() * Mth.RAD_TO_DEG) % 360 + 360) % 360;
        int gustPct = Math.round(d.getGustPulse() * 100.0F);
        Component mode = Component.translatable(
            (d.isManualStage() || d.isManualAngle()) ? "realisticwind.command.mode_locked" : "realisticwind.command.mode_auto");
        src.sendSuccess(() -> Component.translatable(
            "realisticwind.command.status",
            Component.translatable(d.getStage().translationKey()),
            WindStage.toKmh(d.getSpeed()),
            WindStage.compassLabel(d.getAngle()),
            deg,
            gustPct,
            mode
        ), false);
        return 1;
    }

    private static int setStage(CommandSourceStack src, String id) {
        if (!checkSky(src)) return 0;
        WindStage stage = WindStage.byId(id);
        if (stage == null) {
            src.sendFailure(Component.translatable("realisticwind.command.unknown_stage"));
            return 0;
        }
        ServerWindManager.forceStage(src.getLevel(), stage);
        src.sendSuccess(() -> Component.translatable("realisticwind.command.set",
            Component.translatable(stage.translationKey())), true);
        return 1;
    }

    private static int setDir(CommandSourceStack src, float degrees) {
        if (!checkSky(src)) return 0;
        float norm = ((degrees % 360.0F) + 360.0F) % 360.0F;
        float rad = norm * Mth.DEG_TO_RAD;
        ServerWindManager.forceDirection(src.getLevel(), rad);
        src.sendSuccess(() -> Component.translatable("realisticwind.command.dir",
            Math.round(norm), WindStage.compassLabel(rad)), true);
        return 1;
    }

    private static int gust(CommandSourceStack src) {
        if (!checkSky(src)) return 0;
        ServerWindManager.triggerManualGust(src.getLevel());
        src.sendSuccess(() -> Component.translatable("realisticwind.command.gust"), true);
        return 1;
    }

    private static int auto(CommandSourceStack src) {
        if (!checkSky(src)) return 0;
        ServerWindManager.resetAuto(src.getLevel());
        src.sendSuccess(() -> Component.translatable("realisticwind.command.auto"), true);
        return 1;
    }

    private WindCommand() {}
}
