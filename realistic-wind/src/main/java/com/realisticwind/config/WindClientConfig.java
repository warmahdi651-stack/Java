package com.realisticwind.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class WindClientConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLE_WIND_STREAKS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_PARTICLES;
    public static final ForgeConfigSpec.DoubleValue PARTICLE_DENSITY;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CAMPFIRE_SMOKE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_SAND_AND_BLIZZARD;
    public static final ForgeConfigSpec.BooleanValue ENABLE_VIGNETTE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CAMERA_SWAY;
    public static final ForgeConfigSpec.BooleanValue ENABLE_HUD;

    public static final ForgeConfigSpec.BooleanValue ENABLE_AUDIO;
    public static final ForgeConfigSpec.DoubleValue AUDIO_VOLUME;
    public static final ForgeConfigSpec.BooleanValue ENABLE_DOOR_WHISTLE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WOOD_CREAKS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Visuals & Atmosphere").push("visuals");
        ENABLE_WIND_STREAKS = b
            .comment("Render silky translucent 3D wind ribbons sweeping through the air during breezes and gusts.")
            .define("enableWindStreaks", true);
        ENABLE_PARTICLES = b
            .comment("Spawn blowing leaves, cherry petals, pollen motes, sand grains, snowdrifts, and sea spray.")
            .define("enableParticles", true);
        PARTICLE_DENSITY = b
            .comment("Multiplier for wind particle density.")
            .defineInRange("particleDensity", 1.0, 0.2, 2.5);
        ENABLE_CAMPFIRE_SMOKE = b
            .comment("Spawn extra angled smoke puffs from outdoor campfires and subtle flicker sparks from exposed torches.")
            .define("enableCampfireSmoke", true);
        ENABLE_SAND_AND_BLIZZARD = b
            .comment("Add atmospheric golden dust haze in windy deserts/badlands and crisp snow haze in snowy biomes.")
            .define("enableSandAndBlizzard", true);
        ENABLE_VIGNETTE = b
            .comment("Render a delicate soft edge vignette during fierce outdoor gusts.")
            .define("enableVignette", true);
        ENABLE_CAMERA_SWAY = b
            .comment("Add subtle gentle camera roll/sway when standing exposed in strong gusts.")
            .define("enableCameraSway", true);
        ENABLE_HUD = b
            .comment("Show a minimal corner wind compass arrow, stage name, and speed (toggleable with /windhud).")
            .define("enableHud", false);
        b.pop();

        b.comment("Audio Engine").push("audio");
        ENABLE_AUDIO = b
            .comment("Enable the layered biome- and shelter-reactive wind audio engine.")
            .define("enableAudio", true);
        AUDIO_VOLUME = b
            .comment("Master volume multiplier for Realistic Wind sounds.")
            .defineInRange("audioVolume", 1.0, 0.0, 2.0);
        ENABLE_DOOR_WHISTLE = b
            .comment("Play haunting realistic whistling when strong wind blows past open doorways, windows, and narrow gaps.")
            .define("enableDoorWhistle", true);
        ENABLE_WOOD_CREAKS = b
            .comment("Play occasional organic creaking near wooden structures and tall trees during strong wind.")
            .define("enableWoodCreaks", true);
        b.pop();

        SPEC = b.build();
    }

    private WindClientConfig() {}
}
