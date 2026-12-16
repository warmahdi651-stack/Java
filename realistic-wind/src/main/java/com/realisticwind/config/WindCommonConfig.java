package com.realisticwind.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class WindCommonConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLE_DYNAMIC_WIND;
    public static final ForgeConfigSpec.DoubleValue WIND_STRENGTH_MULTIPLIER;
    public static final ForgeConfigSpec.IntValue MIN_STAGE_SECONDS;
    public static final ForgeConfigSpec.IntValue MAX_STAGE_SECONDS;
    public static final ForgeConfigSpec.BooleanValue ESCALATE_IN_RAIN;

    public static final ForgeConfigSpec.BooleanValue BLOW_DROPPED_ITEMS;
    public static final ForgeConfigSpec.BooleanValue PUSH_ENTITIES;
    public static final ForgeConfigSpec.BooleanValue AFFECT_BOATS_AND_ELYTRA;
    public static final ForgeConfigSpec.BooleanValue ARROW_CROSSWIND;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Wind Simulation (by Warmahdi)").push("simulation");
        ENABLE_DYNAMIC_WIND = b
            .comment("Enable natural shifting wind stages, drifting directions, and spontaneous gusts.")
            .define("enableDynamicWind", true);
        WIND_STRENGTH_MULTIPLIER = b
            .comment("Global multiplier applied to wind speed across simulation and physics.")
            .defineInRange("windStrengthMultiplier", 1.0, 0.25, 2.5);
        MIN_STAGE_SECONDS = b
            .comment("Minimum duration (seconds) before natural wind transitions to another stage.")
            .defineInRange("minStageSeconds", 150, 20, 1200);
        MAX_STAGE_SECONDS = b
            .comment("Maximum duration (seconds) before natural wind transitions to another stage.")
            .defineInRange("maxStageSeconds", 420, 40, 2400);
        ESCALATE_IN_RAIN = b
            .comment("Naturally strengthen wind during rain and thunderstorms.")
            .define("escalateInRain", true);
        b.pop();

        b.comment("Wind Physics (Non-destructive & Sheltered Behind Walls)").push("physics");
        BLOW_DROPPED_ITEMS = b
            .comment("Allow moderate-to-strong wind to tumble exposed dropped items along the ground.")
            .define("blowDroppedItems", true);
        PUSH_ENTITIES = b
            .comment("Gently nudge exposed walking players and mobs during STRONG, GALE, and TEMPEST stages (sneaking resists it).")
            .define("pushEntities", true);
        AFFECT_BOATS_AND_ELYTRA = b
            .comment("Give boats sailing downwind a realistic boost and affect gliding elytra with tailwinds/headwinds.")
            .define("affectBoatsAndElytra", true);
        ARROW_CROSSWIND = b
            .comment("Apply subtle realistic crosswind drift to airborne arrows during strong gusts.")
            .define("arrowCrosswind", true);
        b.pop();

        SPEC = b.build();
    }

    private WindCommonConfig() {}
}
